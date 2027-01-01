package com.jinhuan.forhappy.core.seen

import com.jinhuan.forhappy.core.clock.ForHappyTimeFormatters
import com.jinhuan.forhappy.core.clock.ServerClock
import com.jinhuan.forhappy.core.db.ForHappyDatabase
import com.jinhuan.forhappy.core.model.ForHappyJson
import com.jinhuan.forhappy.core.model.MemeItem
import com.jinhuan.forhappy.core.model.SeenVisitEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

@Serializable
private data class DailySeenSnapshot(
    val day: String = "",
    val ids: List<Long> = emptyList(),
)

/**
 * Tracks viewed memes after 1s viewport dwell or detail open, matching `52dmeme.com/app.js` `SEEN`.
 * - Persists per-user pending visit queue (`seen-pending:{uid}`) and UTC+8 daily set (`seen-day:{uid}`).
 * - Debounces batch synchronization to `POST /api/views` (up to 100 visits per batch).
 * - Flushes immediately when the app moves to background or unseen filter is enabled.
 */
class SeenTracker(
    private val kvGet: (String) -> String?,
    private val kvPut: (String, String) -> Unit,
    private val sendVisitsFn: suspend (List<SeenVisitEntry>, Long) -> Boolean,
    private val nowSecFn: () -> Long = { ServerClock.serverNowSec() },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val kvPutBatch: ((Map<String, String>) -> Unit)? = null,
    private val persistDebounceMs: Long = PERSIST_DEBOUNCE_MS,
) {
    private data class DailyPersistPayload(
        val uid: Long,
        val day: String,
        val ids: List<Long>,
    )

    private data class PersistSnapshot(
        val known: Pair<Long, List<Long>>? = null,
        val daily: DailyPersistPayload? = null,
        val pending: Pair<Long, List<SeenVisitEntry>>? = null,
        val guest: List<Long>? = null,
    ) {
        val isEmpty: Boolean
            get() = known == null && daily == null && pending == null && guest == null
    }

    private val stateMutex = Mutex()
    private val flushMutex = Mutex()
    private val persistMutex = Mutex()
    private var guestLoaded = false
    private var ownerUid: Long = 0L
    private var currentDay: String = dayOfUtc8(nowSecFn())

    private val pendingQueue = LinkedHashMap<String, SeenVisitEntry>()
    private val knownIds = LinkedHashSet<Long>()
    private val dailyIds = LinkedHashSet<Long>()
    private val localGuestIds = LinkedHashSet<Long>()
    private val sessionFirstSeenIds = HashSet<Long>()
    private val dayDeltaCreditedIds = HashSet<Long>()

    private var dirtyKnown = false
    private var dirtyDaily = false
    private var dirtyPending = false
    private var dirtyGuest = false

    private var flushJob: Job? = null
    private var retryJob: Job? = null
    private var persistJob: Job? = null

    private val _seenIds = MutableStateFlow<Set<Long>>(emptySet())
    val seenIds: StateFlow<Set<Long>> = _seenIds.asStateFlow()

    private val _dailySeenCount = MutableStateFlow(0)
    val dailySeenCount: StateFlow<Int> = _dailySeenCount.asStateFlow()

    private val _newlySeenByDay = MutableStateFlow<Map<String, Int>>(emptyMap())
    val newlySeenByDay: StateFlow<Map<String, Int>> = _newlySeenByDay.asStateFlow()

    private val _flushRevision = MutableStateFlow(0)
    val flushRevision: StateFlow<Int> = _flushRevision.asStateFlow()

    fun bindUser(userId: Long?) {
        val targetUid = userId?.takeIf { it > 0L } ?: 0L
        scope.launch {
            bindUserAndSync(targetUid)
        }
    }

    fun bindUserBlocking(userId: Long?) {
        val targetUid = userId?.takeIf { it > 0L } ?: 0L
        val shouldFlush =
            kotlinx.coroutines.runBlocking {
                val (prevSnapshot, hasDirtyAfterSwitch, flushNeeded) =
                    stateMutex.withLock {
                        ensureGuestLoadedLocked()
                        val prev = restoreOrSwitchUserLocked(targetUid)
                        Triple(prev, hasDirtyLocked(), ownerUid > 0L && pendingQueue.isNotEmpty())
                    }
                if (prevSnapshot != null) {
                    writeSnapshot(prevSnapshot)
                }
                if (hasDirtyAfterSwitch) {
                    scheduleDebouncedPersist()
                }
                flushNeeded
            }
        if (shouldFlush) {
            scope.launch { flushNow() }
        }
    }

    internal suspend fun bindUserAndSync(targetUid: Long) {
        val (prevSnapshot, hasDirtyAfterSwitch, shouldFlush) =
            stateMutex.withLock {
                ensureGuestLoadedLocked()
                val prev = restoreOrSwitchUserLocked(targetUid)
                Triple(prev, hasDirtyLocked(), ownerUid > 0L && pendingQueue.isNotEmpty())
            }
        if (prevSnapshot != null) {
            writeSnapshot(prevSnapshot)
        }
        if (hasDirtyAfterSwitch) {
            scheduleDebouncedPersist()
        }
        if (shouldFlush) {
            flushNow()
        }
    }

    fun ingestFetchedMemes(items: List<MemeItem>) {
        if (items.isEmpty()) return
        scope.launch {
            ingestFetchedMemesSuspend(items)
        }
    }

    internal suspend fun ingestFetchedMemesSuspend(items: List<MemeItem>) {
        val shouldPersist =
            stateMutex.withLock {
                ensureGuestLoadedLocked()
                val today = dayOfUtc8(nowSecFn())
                if (currentDay != today) {
                    currentDay = today
                    dailyIds.clear()
                    if (ownerUid > 0L) {
                        dirtyDaily = true
                    }
                }
                var knownChanged = false
                var dailyChanged = false
                var guestChanged = false
                for (m in items) {
                    val seenAt = m.seenAt ?: continue
                    if (seenAt > 0L && m.id > 0L) {
                        if (ownerUid > 0L) {
                            if (knownIds.add(m.id)) knownChanged = true
                            if (dayOfUtc8(seenAt) == today && dailyIds.add(m.id)) {
                                dailyChanged = true
                            }
                        } else {
                            if (localGuestIds.add(m.id)) guestChanged = true
                        }
                    }
                }
                val changed = knownChanged || dailyChanged || guestChanged
                if (changed) {
                    if (ownerUid > 0L) {
                        while (knownIds.size > LOCAL_SEEN_LIMIT) {
                            knownIds.remove(knownIds.iterator().next())
                        }
                        if (knownChanged) dirtyKnown = true
                        if (dailyChanged) dirtyDaily = true
                    } else {
                        while (localGuestIds.size > LOCAL_SEEN_LIMIT) {
                            localGuestIds.remove(localGuestIds.iterator().next())
                        }
                        if (guestChanged) dirtyGuest = true
                    }
                    publishSnapshotsLocked()
                }
                hasDirtyLocked()
            }
        if (shouldPersist) {
            scheduleDebouncedPersist()
        }
    }

    fun isSeen(
        memeId: Long,
        itemSeenAt: Long? = null,
    ): Boolean {
        if (itemSeenAt != null && itemSeenAt > 0L) return true
        return _seenIds.value.contains(memeId)
    }

    fun guestSeenSnapshot(): List<Long> = if (ownerUid <= 0L) _seenIds.value.toList() else emptyList()

    fun markSeen(
        memeId: Long,
        existingSeenAt: Long? = null,
        memeDay: String? = null,
    ) {
        if (memeId <= 0L) return
        scope.launch {
            if (markSeenSuspend(memeId, existingSeenAt, memeDay)) {
                val immediate = stateMutex.withLock { pendingQueue.size >= MAX_BATCH_SIZE }
                if (immediate) {
                    flushNow()
                } else {
                    scheduleDebouncedFlush()
                }
            }
        }
    }

    internal suspend fun markSeenSuspend(
        memeId: Long,
        existingSeenAt: Long? = null,
        memeDay: String? = null,
    ): Boolean {
        if (memeId <= 0L) return false
        val (enqueued, shouldPersist) =
            stateMutex.withLock {
                ensureGuestLoadedLocked()
                val nowSec = nowSecFn()
                val today = dayOfUtc8(nowSec)
                if (ownerUid <= 0L) {
                    val already = (existingSeenAt != null && existingSeenAt > 0L) || localGuestIds.contains(memeId)
                    if (already) {
                        if (memeId in sessionFirstSeenIds && !memeDay.isNullOrBlank() && dayDeltaCreditedIds.add(memeId)) {
                            val cur = _newlySeenByDay.value
                            _newlySeenByDay.value = cur + (memeDay to ((cur[memeDay] ?: 0) + 1))
                        }
                        return@withLock (false to hasDirtyLocked())
                    }
                    val wasNew = localGuestIds.add(memeId)
                    while (localGuestIds.size > LOCAL_SEEN_LIMIT) {
                        val first = localGuestIds.iterator().next()
                        localGuestIds.remove(first)
                    }
                    if (wasNew) {
                        sessionFirstSeenIds.add(memeId)
                        dirtyGuest = true
                        if (!memeDay.isNullOrBlank() && dayDeltaCreditedIds.add(memeId)) {
                            val cur = _newlySeenByDay.value
                            _newlySeenByDay.value = cur + (memeDay to ((cur[memeDay] ?: 0) + 1))
                        }
                        publishSnapshotsLocked()
                    }
                    return@withLock (false to hasDirtyLocked())
                }

                restoreOrSwitchUserLocked(ownerUid)
                val alreadySeen = (existingSeenAt != null && existingSeenAt > 0L) || knownIds.contains(memeId)
                val alreadyDaily =
                    (existingSeenAt != null && existingSeenAt > 0L && dayOfUtc8(existingSeenAt) == today) ||
                        dailyIds.contains(memeId)
                if (!alreadySeen) {
                    sessionFirstSeenIds.add(memeId)
                }
                if (memeId in sessionFirstSeenIds && !memeDay.isNullOrBlank() && dayDeltaCreditedIds.add(memeId)) {
                    val cur = _newlySeenByDay.value
                    _newlySeenByDay.value = cur + (memeDay to ((cur[memeDay] ?: 0) + 1))
                }
                if (alreadySeen && alreadyDaily) {
                    return@withLock (false to hasDirtyLocked())
                }

                knownIds.add(memeId)
                while (knownIds.size > LOCAL_SEEN_LIMIT) {
                    knownIds.remove(knownIds.iterator().next())
                }
                dailyIds.add(memeId)
                pendingQueue["$today:$memeId"] = SeenVisitEntry(id = memeId, at = nowSec)
                dirtyKnown = true
                dirtyDaily = true
                dirtyPending = true
                publishSnapshotsLocked()
                true to true
            }
        if (shouldPersist) {
            scheduleDebouncedPersist()
        }
        return enqueued
    }

    fun resetDayDeltaCounter() {
        _newlySeenByDay.value = emptyMap()
        sessionFirstSeenIds.clear()
        dayDeltaCreditedIds.clear()
    }

    private fun scheduleDebouncedFlush() {
        flushJob?.cancel()
        flushJob =
            scope.launch {
                delay(FLUSH_DEBOUNCE_MS)
                flushNow()
            }
    }

    private fun scheduleRetryFlush() {
        if (retryJob?.isActive == true) return
        retryJob =
            scope.launch {
                delay(RETRY_DELAY_MS)
                flushNow()
            }
    }

    private fun scheduleDebouncedPersist() {
        persistJob?.cancel()
        persistJob =
            scope.launch {
                delay(persistDebounceMs)
                persistDirtyNow()
            }
    }

    internal suspend fun persistDirtyNow() {
        persistJob?.cancel()
        persistMutex.withLock {
            val snapshot = stateMutex.withLock { captureDirtySnapshotLocked() } ?: return
            writeSnapshotLocked(snapshot)
        }
    }

    private suspend fun writeSnapshot(snapshot: PersistSnapshot) {
        if (snapshot.isEmpty) return
        persistMutex.withLock {
            writeSnapshotLocked(snapshot)
        }
    }

    private fun writeSnapshotLocked(snapshot: PersistSnapshot) {
        val batch = LinkedHashMap<String, String>()
        snapshot.known?.let { (uid, ids) ->
            batch[seenKnownKey(uid)] = ForHappyJson.encodeToString(ListSerializer(Long.serializer()), ids)
        }
        snapshot.daily?.let { (uid, day, ids) ->
            batch[seenDailyKey(uid)] =
                ForHappyJson.encodeToString(
                    DailySeenSnapshot.serializer(),
                    DailySeenSnapshot(day = day, ids = ids),
                )
        }
        snapshot.pending?.let { (uid, list) ->
            val encoded =
                if (list.isEmpty()) {
                    ""
                } else {
                    ForHappyJson.encodeToString(ListSerializer(SeenVisitEntry.serializer()), list)
                }
            batch[seenPendingKey(uid)] = encoded
        }
        snapshot.guest?.let { ids ->
            batch[KEY_GUEST_SEEN] = ForHappyJson.encodeToString(ListSerializer(Long.serializer()), ids)
        }
        if (batch.isEmpty()) return
        val batchWriter = kvPutBatch
        if (batchWriter != null) {
            batchWriter(batch)
        } else {
            for ((k, v) in batch) {
                kvPut(k, v)
            }
        }
    }

    suspend fun flushNow(): Boolean {
        flushJob?.cancel()
        return flushMutex.withLock {
            var done = false
            while (!done) {
                val (uid, batch) =
                    stateMutex.withLock {
                        if (ownerUid <= 0L || pendingQueue.isEmpty()) {
                            return@withLock (ownerUid to emptyList())
                        }
                        ownerUid to pendingQueue.entries.take(MAX_BATCH_SIZE).map { it.key to it.value }
                    }
                if (uid <= 0L || batch.isEmpty()) {
                    persistDirtyNow()
                    return@withLock true
                }
                val ok =
                    runCatching {
                        sendVisitsFn(batch.map { it.second }, uid)
                    }.getOrDefault(false)
                if (!ok) {
                    persistDirtyNow()
                    scheduleRetryFlush()
                    return@withLock false
                }
                done =
                    stateMutex.withLock {
                        if (ownerUid != uid) return@withLock true
                        for ((key, visit) in batch) {
                            if (pendingQueue[key] == visit) {
                                pendingQueue.remove(key)
                            }
                        }
                        dirtyPending = true
                        pendingQueue.isEmpty()
                    }
                _flushRevision.value += 1
            }
            persistDirtyNow()
            true
        }
    }

    private fun ensureGuestLoadedLocked() {
        if (guestLoaded) return
        guestLoaded = true
        val rawGuest = kvGet(KEY_GUEST_SEEN)
        if (!rawGuest.isNullOrBlank()) {
            runCatching {
                ForHappyJson.decodeFromString(ListSerializer(Long.serializer()), rawGuest)
            }.getOrNull()?.forEach { if (it > 0L) localGuestIds.add(it) }
        }
        publishSnapshotsLocked()
    }

    private fun restoreOrSwitchUserLocked(uid: Long): PersistSnapshot? {
        val today = dayOfUtc8(nowSecFn())
        if (ownerUid == uid) {
            if (currentDay != today) {
                currentDay = today
                dailyIds.clear()
                if (ownerUid > 0L) {
                    dirtyDaily = true
                }
                publishSnapshotsLocked()
            }
            return null
        }
        val prevSnapshot = captureDirtySnapshotLocked()
        pendingQueue.clear()
        knownIds.clear()
        dailyIds.clear()
        sessionFirstSeenIds.clear()
        dayDeltaCreditedIds.clear()
        ownerUid = uid
        currentDay = today
        _newlySeenByDay.value = emptyMap()
        if (uid <= 0L) {
            publishSnapshotsLocked()
            return prevSnapshot
        }

        val rawKnown = kvGet(seenKnownKey(uid))
        if (!rawKnown.isNullOrBlank()) {
            runCatching {
                ForHappyJson.decodeFromString(ListSerializer(Long.serializer()), rawKnown)
            }.getOrNull()?.forEach { id ->
                if (id > 0L) knownIds.add(id)
            }
        }

        val rawDaily = kvGet(seenDailyKey(uid))
        if (!rawDaily.isNullOrBlank()) {
            runCatching {
                ForHappyJson.decodeFromString(DailySeenSnapshot.serializer(), rawDaily)
            }.getOrNull()?.let { snap ->
                snap.ids.forEach { id ->
                    if (id > 0L) {
                        knownIds.add(id)
                        if (snap.day == today) {
                            dailyIds.add(id)
                        }
                    }
                }
            }
        }

        val rawPending = kvGet(seenPendingKey(uid))
        if (!rawPending.isNullOrBlank()) {
            runCatching {
                ForHappyJson.decodeFromString(ListSerializer(SeenVisitEntry.serializer()), rawPending)
            }.getOrNull()?.forEach { visit ->
                if (visit.id > 0L && visit.at > 0L) {
                    val vDay = dayOfUtc8(visit.at)
                    pendingQueue["$vDay:${visit.id}"] = visit
                    knownIds.add(visit.id)
                    if (vDay == today) {
                        dailyIds.add(visit.id)
                    }
                }
            }
        }
        publishSnapshotsLocked()
        return prevSnapshot
    }

    private fun hasDirtyLocked(): Boolean = dirtyKnown || dirtyDaily || dirtyPending || dirtyGuest

    private fun captureDirtySnapshotLocked(): PersistSnapshot? {
        if (!hasDirtyLocked()) return null
        val uid = ownerUid
        val knownPayload =
            if (dirtyKnown && uid > 0L) {
                uid to knownIds.toList().takeLast(LOCAL_SEEN_LIMIT)
            } else {
                null
            }
        val dailyPayload =
            if (dirtyDaily && uid > 0L) {
                DailyPersistPayload(
                    uid = uid,
                    day = currentDay,
                    ids = dailyIds.toList().takeLast(LOCAL_SEEN_LIMIT),
                )
            } else {
                null
            }
        val pendingPayload =
            if (dirtyPending && uid > 0L) {
                uid to pendingQueue.values.toList()
            } else {
                null
            }
        val guestPayload =
            if (dirtyGuest) {
                localGuestIds.toList().takeLast(LOCAL_SEEN_LIMIT)
            } else {
                null
            }
        dirtyKnown = false
        dirtyDaily = false
        dirtyPending = false
        dirtyGuest = false
        val snap =
            PersistSnapshot(
                known = knownPayload,
                daily = dailyPayload,
                pending = pendingPayload,
                guest = guestPayload,
            )
        return if (snap.isEmpty) null else snap
    }

    private fun publishSnapshotsLocked() {
        if (ownerUid > 0L) {
            _seenIds.value = knownIds.toSet()
            _dailySeenCount.value = dailyIds.size
        } else {
            _seenIds.value = localGuestIds.toSet()
            _dailySeenCount.value = localGuestIds.size
        }
    }

    companion object {
        const val DWELL_THRESHOLD_MS = 800L
        private const val FLUSH_DEBOUNCE_MS = 1500L
        private const val PERSIST_DEBOUNCE_MS = 300L
        private const val RETRY_DELAY_MS = 5000L
        private const val MAX_BATCH_SIZE = 100
        private const val LOCAL_SEEN_LIMIT = 5000
        private const val KEY_GUEST_SEEN = "seen.guest_local"

        fun forDatabase(
            db: ForHappyDatabase,
            sendVisitsFn: suspend (List<SeenVisitEntry>, Long) -> Boolean,
        ): SeenTracker =
            SeenTracker(
                kvGet = db::getKvBlocking,
                kvPut = db::putKvBlocking,
                sendVisitsFn = sendVisitsFn,
                kvPutBatch = db::putKvBatchBlocking,
            )

        private fun seenPendingKey(uid: Long): String = "seen-pending:$uid"

        private fun seenDailyKey(uid: Long): String = "seen-day:$uid"

        private fun seenKnownKey(uid: Long): String = "seen-known:$uid"

        fun dayOfUtc8(epochSec: Long): String =
            ForHappyTimeFormatters.formatEpochSec(
                epochSec = epochSec,
                formatter = ForHappyTimeFormatters.YYYY_MM_DD_US,
                zone = ForHappyTimeFormatters.UTC_PLUS_8,
            )
    }
}
