package com.jinhuan.forhappy.core.chat

import com.jinhuan.forhappy.core.clock.ServerClock
import com.jinhuan.forhappy.core.db.ForHappyDatabase
import com.jinhuan.forhappy.core.model.ChatGoneGroup
import com.jinhuan.forhappy.core.model.ChatGroup
import com.jinhuan.forhappy.core.model.ChatGroupsResponse
import com.jinhuan.forhappy.core.model.ChatInputMode
import com.jinhuan.forhappy.core.model.ChatMessage
import com.jinhuan.forhappy.core.model.ChatMessagesResponse
import com.jinhuan.forhappy.core.model.ChatReplyPreview
import com.jinhuan.forhappy.core.model.ChatScrollPolicy
import com.jinhuan.forhappy.core.model.DmThread
import com.jinhuan.forhappy.core.model.ForHappyJson
import com.jinhuan.forhappy.core.model.GroupInputDrafts
import com.jinhuan.forhappy.core.model.GuessRound
import com.jinhuan.forhappy.core.model.UnifiedSessionItem
import com.jinhuan.forhappy.core.network.scheduler.BackgroundGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * HTTP cursor-based chat engine (no WebSocket):
 * - Polls `/api/chat/groups/{gid}/messages?after={lastId}&since={sinceServerSec}&include_total=0`
 * - Enforces contiguous message windows per group: only updates `changed` items already present
 *   in the loaded window (never splicing out-of-window historical edits/reactions/boosts into the
 *   list), replaces stale non-overlapping offline cache on initial `after=0`, and runs up to 5-page
 *   sequential catch-up when `more == true`.
 * - Tracks local optimistic `inflight` messages: attaches `retry: true` on resend, avoids jumping
 *   the `after` poll cursor ahead of unpolled peer messages on `POST`, and settles matching items.
 */
class ChatSessionController(
    private val db: ForHappyDatabase? = null,
    private val fetchGroupsFn: suspend () -> List<ChatGroup>,
    private val fetchMessagesFn: suspend (groupId: Long, afterId: Long, sinceSec: Long, beforeId: Long?) -> ChatMessagesResponse?,
    private val sendMessageFn: suspend (groupId: Long, body: String, replyToId: Long?, retry: Boolean) -> Result<ChatMessage?>,
    private val markReadFn: suspend (groupId: Long, lastId: Long) -> Boolean,
    private val toggleReactionFn: suspend (msgId: Long, emoji: String) -> Boolean,
    private val editMessageFn: suspend (msgId: Long, body: String) -> Boolean,
    private val deleteMessageFn: suspend (msgId: Long) -> Boolean,
    private val postBoostFn: suspend (msgId: Long, text: String) -> Result<ChatMessage?> = { _, _ -> Result.success(null) },
    private val postReactionMsgFn: suspend (msgId: Long, emoji: String) -> ChatMessage? = { _, _ -> null },
    private val fetchDmThreadsFn: (suspend () -> List<DmThread>)? = null,
    private val fetchGroupsEnvelopeFn: (suspend () -> ChatGroupsResponse?)? = null,
    private val saveChatMessagesFn: (suspend (Long, List<ChatMessage>) -> Unit)? =
        db?.let { database ->
            { gid, msgs -> database.saveChatMessages(gid, msgs) }
        },
    private val replaceGroupServerMessagesFn: (suspend (Long, List<ChatMessage>) -> Unit)? =
        db?.let { database ->
            { gid, msgs -> database.replaceGroupServerMessages(gid, msgs) }
        },
    private val loadChatMessagesFn: (suspend (Long) -> List<ChatMessage>)? =
        db?.let { database ->
            { gid -> database.loadChatMessages(gid) }
        },
    private val deleteLocalChatMessageFn: (suspend (Long, String) -> Unit)? =
        db?.let { database ->
            { gid, lid -> database.deleteLocalChatMessage(gid, lid) }
        },
    private val pollDelayFn: suspend (Long) -> Unit = { delay(it) },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    internal data class MergeDeltaResult(
        val messages: List<ChatMessage>,
        val dirtyMessages: List<ChatMessage>,
    )

    data class ChatUiState(
        val groups: List<ChatGroup> = emptyList(),
        val dmThreads: List<DmThread> = emptyList(),
        val activeGroupId: Long = 1L,
        val messages: List<ChatMessage> = emptyList(),
        val hasMoreOlder: Boolean = false,
        val isLoadingHistory: Boolean = false,
        val olderLoadFailedByGroup: Map<Long, Boolean> = emptyMap(),
        val isPollingActive: Boolean = false,
        val lastError: String? = null,
        val replyTarget: ChatMessage? = null,
        val editTarget: ChatMessage? = null,
        val goneGroups: List<ChatGoneGroup> = emptyList(),
        val serverDmUnread: Int = 0,
        val hasLoadedDmThreads: Boolean = false,
        val pinnedSessionKeys: Set<String> = setOf("g:1"),
        val mutedDmIds: Set<Long> = emptySet(),
        val scrollPolicy: ChatScrollPolicy = ChatScrollPolicy.SMART,
        val cleanDecoMode: Boolean = false,
        val dmEnabled: Boolean = true,
        val swipeSwitchGroups: Boolean = false,
        val activeGuessRoundByGroup: Map<Long, GuessRound> = emptyMap(),
        val draftsByGroup: Map<Long, GroupInputDrafts> = emptyMap(),
        val unreadEntryBoundaryByGroup: Map<Long, Long> = emptyMap(),
        val aroundJumpActiveByGroup: Map<Long, Boolean> = emptyMap(),
        val aroundTargetMsgIdByGroup: Map<Long, Long> = emptyMap(),
        val newMessagesSinceLeaveByGroup: Map<Long, Int> = emptyMap(),
    ) {
        val groupUnreadCount: Int
            get() =
                groups.sumOf { g ->
                    (if (g.muted) g.atMe else g.unread).coerceAtLeast(0)
                }

        val dmUnreadCount: Int
            get() =
                if (!dmEnabled) {
                    0
                } else if (hasLoadedDmThreads) {
                    dmThreads.sumOf { t ->
                        val muted = t.muted || (t.id in mutedDmIds)
                        if (muted) 0 else t.unread.coerceAtLeast(0)
                    }
                } else {
                    serverDmUnread.coerceAtLeast(0)
                }

        val totalUnreadCount: Int
            get() = groupUnreadCount + dmUnreadCount

        val totalAtMeCount: Int
            get() = groups.sumOf { it.atMe.coerceAtLeast(0) }

        val hasUnreadMention: Boolean
            get() = totalAtMeCount > 0

        fun shouldBypassSessionList(isDirectEmbedded: Boolean = false): Boolean {
            if (isDirectEmbedded || dmEnabled) return false
            val joinedCount = groups.count { it.joined }
            if (joinedCount <= 0) return false
            return joinedCount == 1 || swipeSwitchGroups
        }
    }

    private val stateMutex = Mutex()
    private val groupPollLocks = ConcurrentHashMap<Long, Mutex>()
    private val loadingOlderGroupIds = ConcurrentHashMap.newKeySet<Long>()

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val messagesByGroup = ConcurrentHashMap<Long, List<ChatMessage>>()
    private val hasMoreOlderByGroup = ConcurrentHashMap<Long, Boolean>()
    private val savedLiveTailByGroup = ConcurrentHashMap<Long, List<ChatMessage>>()
    private val savedLiveLastIdByGroup = ConcurrentHashMap<Long, Long>()

    private val lastIdByGroup = ConcurrentHashMap<Long, Long>()
    private val sinceSecByGroup = ConcurrentHashMap<Long, Long>()
    private val sentReadByGroup = ConcurrentHashMap<Long, Long>()
    private val groupSwitchToken = AtomicLong(0L)
    private var groupSwitchJob: Job? = null
    private var pollJob: Job? = null

    init {
        if (db != null) {
            val savedPinned =
                db.getKvBlocking(KV_PINNED_SESSIONS)?.let { raw ->
                    runCatching {
                        ForHappyJson.decodeFromString(ListSerializer(String.serializer()), raw).toSet()
                    }.getOrNull()
                }
            val savedMutedDms =
                db.getKvBlocking(KV_MUTED_DMS)?.let { raw ->
                    runCatching {
                        ForHappyJson.decodeFromString(ListSerializer(Long.serializer()), raw).toSet()
                    }.getOrNull()
                }
            val savedPolicy =
                ChatScrollPolicy.fromKey(
                    db.getKvBlocking(KV_SCROLL_POLICY) ?: db.getKvBlocking("ui.chat.scroll_policy"),
                )
            val savedClean =
                db.getKvBlocking(KV_CLEAN_DECO)?.let { it == "1" || it == "true" }
                    ?: (db.getKvBlocking("ui.chat.clean_mode") == "true")
            val savedDmEnabled = db.getKvBlocking(KV_DM_ENABLED)?.let { it != "0" && it != "false" } ?: true
            val savedSwipeSwitch = db.getKvBlocking(KV_SWIPE_SWITCH_GROUPS)?.let { it == "1" || it == "true" } ?: false
            _uiState.update { cur ->
                cur.copy(
                    pinnedSessionKeys = savedPinned ?: cur.pinnedSessionKeys,
                    mutedDmIds = savedMutedDms ?: emptySet(),
                    scrollPolicy = savedPolicy,
                    cleanDecoMode = savedClean,
                    dmEnabled = savedDmEnabled,
                    swipeSwitchGroups = savedSwipeSwitch,
                )
            }
        }
    }

    @Volatile
    var isChatForegroundAtBottom: Boolean = false

    @Volatile
    var onGroupReadAcknowledged: ((groupId: Long, upToId: Long) -> Unit)? = null

    private fun pollLockFor(groupId: Long): Mutex = groupPollLocks.getOrPut(groupId) { Mutex() }

    internal suspend fun seedCachedWindow(
        groupId: Long,
        cached: List<ChatMessage>,
        hasMore: Boolean = true,
    ) {
        stateMutex.withLock {
            messagesByGroup[groupId] = cached
            hasMoreOlderByGroup[groupId] = hasMore
            if (_uiState.value.activeGroupId == groupId) {
                _uiState.value = _uiState.value.copy(messages = cached, hasMoreOlder = hasMore)
            }
        }
    }

    fun setActiveGroup(groupId: Long) {
        val token = groupSwitchToken.incrementAndGet()
        groupSwitchJob?.cancel()
        groupSwitchJob =
            scope.launch {
                switchToGroupInternal(groupId, token)
            }
    }

    private suspend fun switchToGroupInternal(
        groupId: Long,
        token: Long,
    ) {
        val loadedFromDb =
            stateMutex.withLock {
                if (groupSwitchToken.get() != token) return
                if (messagesByGroup.containsKey(groupId)) {
                    val existing = messagesByGroup[groupId].orEmpty()
                    val changedGroup = _uiState.value.activeGroupId != groupId
                    _uiState.value =
                        _uiState.value.copy(
                            activeGroupId = groupId,
                            messages = existing,
                            hasMoreOlder = hasMoreOlderByGroup[groupId] ?: false,
                            isLoadingHistory = loadingOlderGroupIds.contains(groupId),
                            replyTarget = if (changedGroup) null else _uiState.value.replyTarget,
                            editTarget = if (changedGroup) null else _uiState.value.editTarget,
                            lastError = null,
                        )
                    false
                } else {
                    true
                }
            }

        if (loadedFromDb) {
            val cached = loadChatMessagesFn?.invoke(groupId).orEmpty()
            val loadedDraft =
                db?.getKv("$KV_DRAFT_PREFIX$groupId")?.let { raw ->
                    runCatching { ForHappyJson.decodeFromString<GroupInputDrafts>(raw) }.getOrNull()
                }
            val stillCurrent =
                stateMutex.withLock {
                    if (!messagesByGroup.containsKey(groupId) && cached.isNotEmpty()) {
                        messagesByGroup[groupId] = cached
                        hasMoreOlderByGroup.putIfAbsent(groupId, true)
                    }
                    if (groupSwitchToken.get() != token) {
                        return@withLock false
                    }
                    val seed = messagesByGroup[groupId] ?: cached
                    val changedGroup = _uiState.value.activeGroupId != groupId
                    val draftsMap =
                        if (loadedDraft != null) {
                            _uiState.value.draftsByGroup + (groupId to loadedDraft)
                        } else {
                            _uiState.value.draftsByGroup
                        }
                    _uiState.value =
                        _uiState.value.copy(
                            activeGroupId = groupId,
                            messages = seed,
                            hasMoreOlder = hasMoreOlderByGroup[groupId] ?: (seed.isNotEmpty()),
                            isLoadingHistory = loadingOlderGroupIds.contains(groupId),
                            replyTarget = if (changedGroup) null else _uiState.value.replyTarget,
                            editTarget = if (changedGroup) null else _uiState.value.editTarget,
                            draftsByGroup = draftsMap,
                            lastError = null,
                        )
                    true
                }
            if (!stillCurrent) return
        }

        if (groupSwitchToken.get() != token) return
        enterGroupUnreadBoundary(groupId)
        if (groupSwitchToken.get() != token) return
        pollOnce(groupId)
    }

    fun clearError() {
        _uiState.update { cur ->
            if (cur.lastError == null) cur else cur.copy(lastError = null)
        }
    }

    fun draftForGroup(
        groupId: Long,
        mode: ChatInputMode,
    ): String {
        val current = _uiState.value.draftsByGroup[groupId]
        if (current != null) return current.textFor(mode)
        val raw = db?.getKvBlocking("$KV_DRAFT_PREFIX$groupId") ?: return ""
        val decoded = runCatching { ForHappyJson.decodeFromString<GroupInputDrafts>(raw) }.getOrNull() ?: return ""
        _uiState.update { it.copy(draftsByGroup = it.draftsByGroup + (groupId to decoded)) }
        return decoded.textFor(mode)
    }

    fun updateGroupDraft(
        groupId: Long,
        mode: ChatInputMode,
        text: String,
    ) {
        val prev = _uiState.value.draftsByGroup[groupId] ?: GroupInputDrafts()
        val next = prev.withText(mode, text)
        _uiState.update { cur ->
            cur.copy(draftsByGroup = cur.draftsByGroup + (groupId to next))
        }
        db?.let { database ->
            scope.launch {
                database.putKv("$KV_DRAFT_PREFIX$groupId", ForHappyJson.encodeToString(GroupInputDrafts.serializer(), next))
            }
        }
    }

    fun toggleSessionPinned(sessionKey: String) {
        val next =
            _uiState.value.pinnedSessionKeys.let { cur ->
                if (sessionKey in cur) cur - sessionKey else cur + sessionKey
            }
        _uiState.update { it.copy(pinnedSessionKeys = next) }
        db?.let { database ->
            scope.launch {
                database.putKv(
                    KV_PINNED_SESSIONS,
                    ForHappyJson.encodeToString(ListSerializer(String.serializer()), next.toList()),
                )
            }
        }
    }

    fun setGroupMutedLocal(
        groupId: Long,
        muted: Boolean,
    ) {
        _uiState.update { cur ->
            cur.copy(
                groups = cur.groups.map { g -> if (g.id == groupId) g.copy(muted = muted) else g },
            )
        }
    }

    fun setDmMutedLocal(
        threadId: Long,
        muted: Boolean,
    ) {
        val nextMuted =
            _uiState.value.mutedDmIds.let { cur ->
                if (muted) cur + threadId else cur - threadId
            }
        _uiState.update { cur ->
            cur.copy(
                mutedDmIds = nextMuted,
                dmThreads = cur.dmThreads.map { t -> if (t.id == threadId) t.copy(muted = muted) else t },
            )
        }
        db?.let { database ->
            scope.launch {
                database.putKv(
                    KV_MUTED_DMS,
                    ForHappyJson.encodeToString(ListSerializer(Long.serializer()), nextMuted.toList()),
                )
            }
        }
    }

    fun setScrollPolicy(policy: ChatScrollPolicy) {
        _uiState.update { it.copy(scrollPolicy = policy) }
        db?.let { database ->
            scope.launch { database.putKv(KV_SCROLL_POLICY, policy.key) }
        }
    }

    fun setCleanDecoMode(enabled: Boolean) {
        _uiState.update { it.copy(cleanDecoMode = enabled) }
        db?.let { database ->
            scope.launch { database.putKv(KV_CLEAN_DECO, if (enabled) "1" else "0") }
        }
    }

    fun setDmEnabled(enabled: Boolean) {
        _uiState.update { it.copy(dmEnabled = enabled) }
        db?.let { database ->
            scope.launch { database.putKv(KV_DM_ENABLED, if (enabled) "1" else "0") }
        }
        if (enabled && !_uiState.value.hasLoadedDmThreads) {
            scope.launch { refreshDmThreads() }
        }
    }

    fun setSwipeSwitchGroups(enabled: Boolean) {
        _uiState.update { it.copy(swipeSwitchGroups = enabled) }
        db?.let { database ->
            scope.launch { database.putKv(KV_SWIPE_SWITCH_GROUPS, if (enabled) "1" else "0") }
        }
    }

    fun updateActiveGuessRound(
        groupId: Long,
        round: GuessRound?,
    ) {
        _uiState.update { cur ->
            val next =
                if (round != null && round.messageId > 0L && round.state == "open") {
                    cur.activeGuessRoundByGroup + (groupId to round)
                } else {
                    cur.activeGuessRoundByGroup - groupId
                }
            cur.copy(activeGuessRoundByGroup = next)
        }
    }

    fun enterGroupUnreadBoundary(groupId: Long) {
        _uiState.update { cur ->
            if (cur.unreadEntryBoundaryByGroup.containsKey(groupId)) return@update cur
            val grp = cur.groups.firstOrNull { it.id == groupId } ?: return@update cur
            val boundary = grp.effectiveLastRead
            if (grp.unread >= 5 && boundary > 0L) {
                cur.copy(unreadEntryBoundaryByGroup = cur.unreadEntryBoundaryByGroup + (groupId to boundary))
            } else {
                cur
            }
        }
    }

    fun clearUnreadBoundary(groupId: Long) {
        _uiState.update { cur ->
            cur.copy(unreadEntryBoundaryByGroup = cur.unreadEntryBoundaryByGroup - groupId)
        }
    }

    suspend fun jumpToMessageAround(
        groupId: Long,
        targetMsgId: Long,
        fetchAroundFn: suspend (Long, Long) -> ChatMessagesResponse?,
    ): Boolean {
        val resp = fetchAroundFn(groupId, targetMsgId) ?: return false
        resp.now?.let { ServerClock.calibrateFromServerSec(it) }
        stateMutex.withLock {
            val currentLive =
                messagesByGroup[groupId]
                    ?: if (_uiState.value.activeGroupId == groupId) _uiState.value.messages else emptyList()
            if (_uiState.value.aroundJumpActiveByGroup[groupId] != true && currentLive.isNotEmpty()) {
                savedLiveTailByGroup[groupId] = currentLive
                savedLiveLastIdByGroup[groupId] = lastIdByGroup[groupId] ?: 0L
            }
            val sorted = resp.items.sortedWith(messageComparator)
            messagesByGroup[groupId] = sorted
            hasMoreOlderByGroup[groupId] = resp.more
            _uiState.update { cur ->
                cur.copy(
                    activeGroupId = groupId,
                    messages = sorted,
                    hasMoreOlder = resp.more,
                    aroundJumpActiveByGroup = cur.aroundJumpActiveByGroup + (groupId to true),
                    aroundTargetMsgIdByGroup = cur.aroundTargetMsgIdByGroup + (groupId to targetMsgId),
                    newMessagesSinceLeaveByGroup = cur.newMessagesSinceLeaveByGroup + (groupId to 0),
                )
            }
        }
        return true
    }

    suspend fun returnToLiveBottom(groupId: Long) {
        stateMutex.withLock {
            val windowLocals = messagesByGroup[groupId].orEmpty().filter { it.id <= 0L }
            val savedTail = savedLiveTailByGroup.remove(groupId)
            val savedLastId = savedLiveLastIdByGroup.remove(groupId)
            val restored = mergeTailWithWindowLocals(savedTail.orEmpty(), windowLocals)
            if (restored.isNotEmpty()) {
                messagesByGroup[groupId] = restored
                if (savedLastId != null && savedLastId > 0L) {
                    lastIdByGroup[groupId] = savedLastId
                } else {
                    lastIdByGroup.remove(groupId)
                }
            } else {
                messagesByGroup.remove(groupId)
                lastIdByGroup.remove(groupId)
            }
            _uiState.update { cur ->
                cur.copy(
                    messages = if (cur.activeGroupId == groupId) restored else cur.messages,
                    aroundJumpActiveByGroup = cur.aroundJumpActiveByGroup - groupId,
                    aroundTargetMsgIdByGroup = cur.aroundTargetMsgIdByGroup - groupId,
                    newMessagesSinceLeaveByGroup = cur.newMessagesSinceLeaveByGroup - groupId,
                )
            }
        }
        pollOnce(groupId)
    }

    private fun mergeTailWithWindowLocals(
        savedTail: List<ChatMessage>,
        windowLocals: List<ChatMessage>,
    ): List<ChatMessage> {
        if (windowLocals.isEmpty()) return savedTail
        if (savedTail.isEmpty()) return windowLocals.sortedWith(messageComparator)
        val merged = ArrayList<ChatMessage>(savedTail.size + windowLocals.size)
        val existingLocalIds = HashSet<String>()
        for (m in savedTail) {
            merged += m
            if (m.id <= 0L) {
                m.localId?.let { existingLocalIds.add(it) }
            }
        }
        var addedAny = false
        for (loc in windowLocals) {
            val lid = loc.localId
            if (lid == null || lid !in existingLocalIds) {
                merged += loc
                if (lid != null) existingLocalIds.add(lid)
                addedAny = true
            }
        }
        if (!addedAny) return savedTail
        merged.sortWith(messageComparator)
        return merged
    }

    fun buildUnifiedConversationItems(
        filter: String = "all",
        query: String = "",
    ): List<UnifiedSessionItem> {
        val snap = _uiState.value
        val q = query.trim().lowercase()
        val items = mutableListOf<UnifiedSessionItem>()

        if (filter != "dm") {
            snap.groups.forEach { grp ->
                val item =
                    UnifiedSessionItem.Group(
                        group = grp,
                        isPinned = "g:${grp.id}" in snap.pinnedSessionKeys,
                        hasActiveGuess =
                            (snap.activeGuessRoundByGroup[grp.id]?.state == "open") ||
                                grp.activeGuessMid > 0L ||
                                grp.activeGuessSummary.isNotBlank(),
                    )
                items += item
            }
        }
        if (snap.dmEnabled && filter != "groups" && filter != "at") {
            snap.dmThreads.forEach { thread ->
                items +=
                    UnifiedSessionItem.Dm(
                        thread = thread,
                        isPinned = "d:${thread.id}" in snap.pinnedSessionKeys,
                        isMuted = thread.muted || (thread.id in snap.mutedDmIds),
                    )
            }
        }

        val filtered =
            items.filter { item ->
                val filterOk =
                    when (filter) {
                        "at" -> item.hasMention
                        "unread" ->
                            item.unreadCount > 0 ||
                                (
                                    item.isMuted &&
                                        when (item) {
                                            is UnifiedSessionItem.Group -> item.group.unread > 0 || item.group.atMe > 0
                                            is UnifiedSessionItem.Dm -> item.thread.unread > 0
                                        }
                                )
                        else -> true
                    }
                if (!filterOk) return@filter false
                if (q.isEmpty()) return@filter true
                when (item) {
                    is UnifiedSessionItem.Group -> {
                        item.group.name
                            .lowercase()
                            .contains(q) ||
                            item.group.desc
                                .orEmpty()
                                .lowercase()
                                .contains(q) ||
                            item.group.latest
                                ?.text
                                .orEmpty()
                                .lowercase()
                                .contains(q)
                    }
                    is UnifiedSessionItem.Dm -> {
                        item.thread.peerName
                            .orEmpty()
                            .lowercase()
                            .contains(q) ||
                            item.thread.peerUsername
                                .orEmpty()
                                .lowercase()
                                .contains(q) ||
                            item.thread.lastBody
                                .orEmpty()
                                .lowercase()
                                .contains(q)
                    }
                }
            }

        return filtered.sortedWith(
            compareByDescending<UnifiedSessionItem> { it.isPinned }
                .thenByDescending { it.sortTimestamp }
                .thenBy { it.sessionKey },
        )
    }

    fun setReplyTarget(message: ChatMessage?) {
        _uiState.value = _uiState.value.copy(replyTarget = message, editTarget = null)
    }

    fun setEditTarget(message: ChatMessage?) {
        _uiState.value = _uiState.value.copy(editTarget = message, replyTarget = null)
    }

    fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob =
            scope.launch {
                refreshGroups()
                val initialGid = _uiState.value.activeGroupId
                val needsSeed = stateMutex.withLock { !messagesByGroup.containsKey(initialGid) }
                if (needsSeed && loadChatMessagesFn != null) {
                    val cached = loadChatMessagesFn.invoke(initialGid)
                    if (cached.isNotEmpty()) {
                        stateMutex.withLock {
                            if (!messagesByGroup.containsKey(initialGid)) {
                                messagesByGroup[initialGid] = cached
                                hasMoreOlderByGroup.putIfAbsent(initialGid, true)
                                if (_uiState.value.activeGroupId == initialGid && _uiState.value.messages.isEmpty()) {
                                    _uiState.value =
                                        _uiState.value.copy(
                                            messages = cached,
                                            hasMoreOlder = hasMoreOlderByGroup[initialGid] ?: true,
                                        )
                                }
                            }
                        }
                    }
                }
                var pollCycle = 0
                while (isActive) {
                    val gid = _uiState.value.activeGroupId
                    val needsFastCatchup = pollOnce(gid)
                    pollCycle += 1
                    if (pollCycle % 6 == 0) {
                        refreshGroups()
                    }
                    pollDelayFn(if (needsFastCatchup) 250L else BackgroundGate.pollingIntervalMs(3_000L))
                }
            }
    }

    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
        _uiState.update { it.copy(isPollingActive = false) }
    }

    /**
     * Tears down all user-scoped chat caches and polling state on logout or session expiry,
     * while preserving device-local preferences (`scrollPolicy`, `cleanDecoMode`, `dmEnabled`,
     * `swipeSwitchGroups`, `pinnedSessionKeys`, `mutedDmIds`).
     */
    fun resetSession() {
        stopPolling()
        messagesByGroup.clear()
        hasMoreOlderByGroup.clear()
        savedLiveTailByGroup.clear()
        savedLiveLastIdByGroup.clear()
        lastIdByGroup.clear()
        sinceSecByGroup.clear()
        sentReadByGroup.clear()
        loadingOlderGroupIds.clear()
        _uiState.update { cur ->
            ChatUiState(
                pinnedSessionKeys = cur.pinnedSessionKeys,
                mutedDmIds = cur.mutedDmIds,
                scrollPolicy = cur.scrollPolicy,
                cleanDecoMode = cur.cleanDecoMode,
                dmEnabled = cur.dmEnabled,
                swipeSwitchGroups = cur.swipeSwitchGroups,
            )
        }
    }

    suspend fun refreshGroups() {
        val shouldRefreshDm = _uiState.value.dmEnabled
        var switchedToGroupId: Long? = null
        supervisorScope {
            val dmJob =
                if (shouldRefreshDm) {
                    launch { refreshDmThreads() }
                } else {
                    null
                }
            val envelope = fetchGroupsEnvelopeFn?.let { runCatching { it() }.getOrNull() }
            val fetched = envelope?.groups ?: runCatching { fetchGroupsFn() }.getOrNull()
            if (fetched != null) {
                stateMutex.withLock {
                    val currentId = _uiState.value.activeGroupId
                    val resolvedId =
                        if (fetched.any { it.id == currentId && it.joined }) {
                            currentId
                        } else {
                            fetched.firstOrNull { it.joined }?.id ?: fetched.firstOrNull()?.id ?: currentId
                        }
                    val reconciled =
                        fetched.map { g ->
                            val sent = sentReadByGroup[g.id] ?: 0L
                            val headId = maxOf(g.effectiveLatestId, g.effectiveLastRead)
                            if (sent > 0L && sent >= headId) {
                                g.copy(unread = 0, atMe = 0, lastReadId = maxOf(g.lastReadId, sent), lastRead = maxOf(g.lastRead, sent))
                            } else {
                                g
                            }
                        }
                    if (resolvedId != currentId) {
                        switchedToGroupId = resolvedId
                        _uiState.update { cur ->
                            val nextGone = envelope?.gone ?: cur.goneGroups
                            val nextDmUnread = envelope?.dmUnread ?: cur.serverDmUnread
                            if (cur.groups == reconciled &&
                                cur.goneGroups == nextGone &&
                                cur.serverDmUnread == nextDmUnread
                            ) {
                                cur
                            } else {
                                cur.copy(
                                    groups = reconciled,
                                    goneGroups = nextGone,
                                    serverDmUnread = nextDmUnread,
                                )
                            }
                        }
                    } else {
                        _uiState.update { cur ->
                            val nextGone = envelope?.gone ?: cur.goneGroups
                            val nextDmUnread = envelope?.dmUnread ?: cur.serverDmUnread
                            if (cur.groups == reconciled &&
                                cur.activeGroupId == resolvedId &&
                                cur.goneGroups == nextGone &&
                                cur.serverDmUnread == nextDmUnread
                            ) {
                                cur
                            } else {
                                cur.copy(
                                    groups = reconciled,
                                    activeGroupId = resolvedId,
                                    goneGroups = nextGone,
                                    serverDmUnread = nextDmUnread,
                                )
                            }
                        }
                    }
                }
            }
            switchedToGroupId?.let { targetId ->
                val token = groupSwitchToken.incrementAndGet()
                groupSwitchJob?.cancel()
                switchToGroupInternal(targetId, token)
            }
            dmJob?.join()
        }
    }

    suspend fun refreshDmThreads() {
        val fetcher = fetchDmThreadsFn ?: return
        val fetched = runCatching { fetcher() }.getOrNull() ?: return
        stateMutex.withLock {
            _uiState.update { cur ->
                if (cur.dmThreads == fetched && cur.hasLoadedDmThreads) {
                    cur
                } else {
                    cur.copy(dmThreads = fetched, hasLoadedDmThreads = true)
                }
            }
        }
    }

    fun updateDmThreadsLocal(threads: List<DmThread>) {
        _uiState.update { it.copy(dmThreads = threads, hasLoadedDmThreads = true) }
    }

    suspend fun acknowledgeGroupRead(
        groupId: Long = _uiState.value.activeGroupId,
        explicitUpToId: Long = 0L,
    ) {
        val snap = _uiState.value
        val storedMsgs = stateMutex.withLock { messagesByGroup[groupId] }
        val maxMsgId =
            storedMsgs?.lastOrNull { it.id > 0L }?.id
                ?: if (snap.activeGroupId == groupId) snap.messages.lastOrNull { it.id > 0L }?.id ?: 0L else 0L
        val group = snap.groups.firstOrNull { it.id == groupId }
        val upTo = maxOf(explicitUpToId, maxMsgId, group?.effectiveLatestId ?: 0L)
        if (upTo <= 0L) return

        val prevSent = sentReadByGroup[groupId] ?: 0L
        if (upTo <= prevSent && (group?.unread ?: 0) == 0) return

        val ok = runCatching { markReadFn(groupId, upTo) }.getOrDefault(false)
        if (!ok) return

        sentReadByGroup[groupId] = maxOf(prevSent, upTo)
        onGroupReadAcknowledged?.invoke(groupId, upTo)
        stateMutex.withLock {
            val cur = _uiState.value
            val groupMsgs = messagesByGroup[groupId] ?: if (cur.activeGroupId == groupId) cur.messages else emptyList()
            val leftUnread = groupMsgs.count { it.id > upTo && !it.mine && !it.deleted }
            val updatedGroups =
                cur.groups.map { g ->
                    if (g.id == groupId) {
                        g.copy(
                            unread = leftUnread,
                            atMe = if (leftUnread == 0) 0 else g.atMe,
                            lastReadId = maxOf(g.lastReadId, upTo),
                            lastRead = maxOf(g.lastRead, upTo),
                        )
                    } else {
                        g
                    }
                }
            _uiState.value = cur.copy(groups = updatedGroups)
        }
    }

    suspend fun pollOnce(groupId: Long): Boolean {
        val moreRemaining =
            pollLockFor(groupId).withLock {
                if (_uiState.value.aroundJumpActiveByGroup[groupId] == true && (lastIdByGroup[groupId] ?: 0L) == 0L) {
                    return@withLock false
                }
                var after = lastIdByGroup[groupId] ?: 0L
                if (after == 0L) {
                    val resp = fetchMessagesFn(groupId, 0L, 0L, null) ?: return@withLock false
                    resp.now?.let { nowSec ->
                        ServerClock.calibrateFromServerSec(nowSec)
                        sinceSecByGroup[groupId] = nowSec.toLong()
                    }

                    val (mergedList, overlaps) =
                        stateMutex.withLock {
                            val current =
                                messagesByGroup[groupId]
                                    ?: if (_uiState.value.activeGroupId == groupId) _uiState.value.messages else emptyList()
                            val cachedSrv = current.filter { it.id > 0L }.sortedBy { it.id }
                            val freshSrv = resp.items.filter { it.id > 0L }.sortedBy { it.id }
                            val hasOverlap =
                                cachedSrv.isNotEmpty() &&
                                    freshSrv.isNotEmpty() &&
                                    freshSrv.first().id <= cachedSrv.last().id
                            val base = if (hasOverlap) current else current.filter { it.id <= 0L }
                            val merged =
                                mergeServerDelta(
                                    current = base,
                                    newItems = resp.items,
                                    changedItems = resp.changed,
                                    isLiveIncremental = false,
                                )
                            val hasMore =
                                if (hasOverlap && cachedSrv.first().id < freshSrv.first().id) {
                                    (hasMoreOlderByGroup[groupId] ?: true) || resp.more
                                } else {
                                    resp.more
                                }
                            messagesByGroup[groupId] = merged
                            hasMoreOlderByGroup[groupId] = hasMore
                            merged.filter { it.id > 0L }.maxOfOrNull { it.id }?.let { lastIdByGroup[groupId] = it }

                            if (_uiState.value.activeGroupId == groupId) {
                                _uiState.value =
                                    _uiState.value.copy(
                                        messages = merged,
                                        hasMoreOlder = hasMore,
                                        isPollingActive = true,
                                        lastError = null,
                                    )
                            }
                            merged to hasOverlap
                        }

                    if (overlaps) {
                        saveChatMessagesFn?.invoke(groupId, mergedList)
                    } else {
                        replaceGroupServerMessagesFn?.invoke(groupId, mergedList)
                    }
                    false
                } else {
                    var batch = 0
                    var moreCatchup = false
                    val dirtyById = LinkedHashMap<Long, ChatMessage>()
                    while (batch < 5) {
                        val since = sinceSecByGroup[groupId] ?: 0L
                        val resp = fetchMessagesFn(groupId, after, since, null) ?: break
                        resp.now?.let { nowSec ->
                            ServerClock.calibrateFromServerSec(nowSec)
                            sinceSecByGroup[groupId] = nowSec.toLong()
                        }
                        if (resp.items.isEmpty() && resp.changed.isEmpty()) {
                            stateMutex.withLock {
                                val cur = _uiState.value
                                if (cur.activeGroupId == groupId && (!cur.isPollingActive || cur.lastError != null)) {
                                    _uiState.value =
                                        cur.copy(
                                            isPollingActive = true,
                                            lastError = null,
                                        )
                                }
                            }
                            moreCatchup = false
                            break
                        }
                        val nextAfter = maxOfId(resp.items, after)
                        val advanced = nextAfter != null && nextAfter > after

                        stateMutex.withLock {
                            val isAroundJumping = _uiState.value.aroundJumpActiveByGroup[groupId] == true
                            if (isAroundJumping) {
                                val tailBase = savedLiveTailByGroup[groupId].orEmpty()
                                val tailDelta =
                                    mergeServerDeltaWithDirty(
                                        current = tailBase,
                                        newItems = resp.items,
                                        changedItems = resp.changed,
                                        isLiveIncremental = true,
                                    )
                                savedLiveTailByGroup[groupId] = tailDelta.messages
                                for (dirty in tailDelta.dirtyMessages) {
                                    if (dirty.id > 0L) dirtyById[dirty.id] = dirty
                                }
                                if (nextAfter != null) {
                                    lastIdByGroup[groupId] = nextAfter
                                    savedLiveLastIdByGroup[groupId] = nextAfter
                                }
                                val added = resp.items.count { it.id > after && !it.deleted }
                                if (added > 0) {
                                    _uiState.update { cur ->
                                        val prevCnt = cur.newMessagesSinceLeaveByGroup[groupId] ?: 0
                                        cur.copy(
                                            newMessagesSinceLeaveByGroup = cur.newMessagesSinceLeaveByGroup + (groupId to (prevCnt + added)),
                                        )
                                    }
                                }
                            } else {
                                val curState = _uiState.value
                                val current =
                                    messagesByGroup[groupId]
                                        ?: if (curState.activeGroupId == groupId) curState.messages else emptyList()
                                val hasDelta = resp.items.isNotEmpty() || resp.changed.isNotEmpty()
                                val delta =
                                    mergeServerDeltaWithDirty(
                                        current = current,
                                        newItems = resp.items,
                                        changedItems = resp.changed,
                                        isLiveIncremental = true,
                                    )
                                var merged = delta.messages
                                for (dirty in delta.dirtyMessages) {
                                    if (dirty.id > 0L) dirtyById[dirty.id] = dirty
                                }
                                var hasMore =
                                    hasMoreOlderByGroup[groupId]
                                        ?: if (curState.activeGroupId == groupId) curState.hasMoreOlder else false

                                val trimmed = isChatForegroundAtBottom && curState.activeGroupId == groupId && merged.size > 400
                                if (trimmed) {
                                    merged = merged.drop(merged.size - 320)
                                    hasMore = true
                                }

                                if (messagesByGroup[groupId] == null || hasDelta || trimmed) {
                                    messagesByGroup[groupId] = merged
                                }
                                hasMoreOlderByGroup[groupId] = hasMore
                                if (nextAfter != null) {
                                    lastIdByGroup[groupId] = nextAfter
                                }

                                val newlyArrivedUnread = resp.items.count { it.id > after && !it.mine && !it.deleted }
                                val shouldIncrementUnread =
                                    newlyArrivedUnread > 0 &&
                                        !(isChatForegroundAtBottom && curState.activeGroupId == groupId)
                                val updatedGroups =
                                    if (shouldIncrementUnread) {
                                        curState.groups.map { g ->
                                            if (g.id == groupId) g.copy(unread = (g.unread + newlyArrivedUnread).coerceAtMost(99)) else g
                                        }
                                    } else {
                                        curState.groups
                                    }

                                if (curState.activeGroupId == groupId) {
                                    val messagesChanged = merged !== curState.messages && merged != curState.messages
                                    val needsUiUpdate =
                                        shouldIncrementUnread ||
                                            messagesChanged ||
                                            curState.hasMoreOlder != hasMore ||
                                            !curState.isPollingActive ||
                                            curState.lastError != null
                                    if (needsUiUpdate) {
                                        _uiState.value =
                                            curState.copy(
                                                groups = updatedGroups,
                                                messages = if (messagesChanged) merged else curState.messages,
                                                hasMoreOlder = hasMore,
                                                isPollingActive = true,
                                                lastError = null,
                                            )
                                    }
                                } else if (shouldIncrementUnread) {
                                    _uiState.value = curState.copy(groups = updatedGroups)
                                }
                            }
                        }

                        if (nextAfter != null) {
                            after = nextAfter
                        }
                        moreCatchup = resp.more && advanced
                        batch++
                        if (!moreCatchup) break
                    }

                    if (dirtyById.isNotEmpty()) {
                        saveChatMessagesFn?.invoke(groupId, dirtyById.values.toList())
                    }
                    moreCatchup
                }
            }

        val newestId =
            stateMutex.withLock {
                messagesByGroup[groupId]?.lastOrNull { it.id > 0L }?.id ?: 0L
            }
        if (isChatForegroundAtBottom &&
            _uiState.value.activeGroupId == groupId &&
            _uiState.value.aroundJumpActiveByGroup[groupId] != true &&
            newestId > 0L
        ) {
            acknowledgeGroupRead(groupId, newestId)
        }
        return moreRemaining
    }

    /**
     * Non-suspending history load entry point executed on controller.scope so Compose
     * LaunchedEffect recompositions cannot cancel an in-flight page fetch.
     */
    fun requestLoadOlderHistory(groupId: Long = _uiState.value.activeGroupId) {
        if (groupId <= 0L || loadingOlderGroupIds.contains(groupId)) return
        scope.launch {
            loadOlderHistory(groupId)
        }
    }

    suspend fun loadOlderHistory(groupId: Long = _uiState.value.activeGroupId): Int {
        val gid = groupId
        if (gid <= 0L || !loadingOlderGroupIds.add(gid)) return 0
        _uiState.update { cur ->
            cur.copy(
                isLoadingHistory = if (cur.activeGroupId == gid) true else cur.isLoadingHistory,
                olderLoadFailedByGroup = cur.olderLoadFailedByGroup - gid,
            )
        }
        try {
            return pollLockFor(gid).withLock {
                val oldestId =
                    stateMutex.withLock {
                        val curList =
                            messagesByGroup[gid]
                                ?: if (_uiState.value.activeGroupId == gid) _uiState.value.messages else emptyList()
                        curList.firstOrNull { it.id > 0L }?.id
                    } ?: return@withLock 0

                val resp =
                    try {
                        fetchMessagesFn(gid, 0L, 0L, oldestId)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        null
                    }
                if (resp == null) {
                    _uiState.update { cur ->
                        cur.copy(olderLoadFailedByGroup = cur.olderLoadFailedByGroup + (gid to true))
                    }
                    return@withLock 0
                }

                val (prependedCount, merged) =
                    stateMutex.withLock {
                        val base =
                            messagesByGroup[gid]
                                ?: if (_uiState.value.activeGroupId == gid) _uiState.value.messages else emptyList()
                        val existingIds =
                            base
                                .asSequence()
                                .filter { it.id > 0L }
                                .map { it.id }
                                .toHashSet()
                        val mergedList =
                            mergeServerDelta(
                                current = base,
                                newItems = resp.items,
                                changedItems = resp.changed,
                                isLiveIncremental = false,
                            )
                        val hasOlderReturned = resp.items.any { it.id in 1L until oldestId }
                        val count = mergedList.count { it.id > 0L && it.id < oldestId && !existingIds.contains(it.id) }
                        val effectiveMore = resp.more && hasOlderReturned
                        messagesByGroup[gid] = mergedList
                        hasMoreOlderByGroup[gid] = effectiveMore
                        _uiState.update { cur ->
                            val clearFail = cur.olderLoadFailedByGroup - gid
                            if (cur.activeGroupId == gid) {
                                cur.copy(
                                    messages = mergedList,
                                    hasMoreOlder = effectiveMore,
                                    olderLoadFailedByGroup = clearFail,
                                )
                            } else {
                                cur.copy(olderLoadFailedByGroup = clearFail)
                            }
                        }
                        count to mergedList
                    }

                saveChatMessagesFn?.invoke(gid, merged)
                prependedCount
            }
        } finally {
            loadingOlderGroupIds.remove(gid)
            _uiState.update { cur ->
                cur.copy(isLoadingHistory = loadingOlderGroupIds.contains(cur.activeGroupId))
            }
        }
    }

    suspend fun sendOrEditMessage(rawBody: String): ChatMessage? {
        val body = rawBody.trim()
        if (body.isEmpty()) return null
        val editing = _uiState.value.editTarget
        if (editing != null) {
            val res = runCatching { editMessageFn(editing.id, body) }
            if (res.getOrDefault(false)) {
                setEditTarget(null)
                pollOnce(_uiState.value.activeGroupId)
            } else {
                _uiState.update { it.copy(lastError = res.exceptionOrNull()?.message ?: "编辑失败") }
            }
            return null
        }

        val gid = _uiState.value.activeGroupId
        val reply = _uiState.value.replyTarget
        val localId = UUID.randomUUID().toString()
        val optimistic =
            ChatMessage(
                id = 0L,
                groupId = gid,
                body = body,
                mine = true,
                replyTo =
                    reply?.let {
                        ChatReplyPreview(
                            id = it.id,
                            body = it.body,
                            text = it.body,
                            userId = it.userId,
                            name = it.displayAuthor,
                            username = it.resolvedUsername,
                            avatar = it.resolvedAvatar,
                        )
                    },
                createdAt = ServerClock.serverNowSec(),
                localId = localId,
                deliveryState = "sending",
            )

        stateMutex.withLock {
            val current = messagesByGroup[gid] ?: if (_uiState.value.activeGroupId == gid) _uiState.value.messages else emptyList()
            val updated = current + optimistic
            messagesByGroup[gid] = updated
            if (_uiState.value.aroundJumpActiveByGroup[gid] == true) {
                val tail = savedLiveTailByGroup[gid].orEmpty()
                savedLiveTailByGroup[gid] = tail + optimistic
            }
            if (_uiState.value.activeGroupId == gid) {
                _uiState.value =
                    _uiState.value.copy(
                        messages = updated,
                        replyTarget = null,
                    )
            }
        }
        return sendInternal(gid, optimistic, retry = false)
    }

    suspend fun retryFailedMessage(localId: String) {
        val gid = _uiState.value.activeGroupId
        val target =
            stateMutex.withLock {
                val list = messagesByGroup[gid] ?: _uiState.value.messages
                val found = list.firstOrNull { it.localId == localId } ?: return@withLock null
                val updated = list.map { if (it.localId == localId) it.copy(deliveryState = "sending") else it }
                messagesByGroup[gid] = updated
                savedLiveTailByGroup[gid]?.let { tail ->
                    savedLiveTailByGroup[gid] = tail.map { if (it.localId == localId) it.copy(deliveryState = "sending") else it }
                }
                if (_uiState.value.activeGroupId == gid) {
                    _uiState.value = _uiState.value.copy(messages = updated)
                }
                found
            } ?: return
        sendInternal(gid, target, retry = true)
    }

    private suspend fun sendInternal(
        gid: Long,
        inflight: ChatMessage,
        retry: Boolean,
    ): ChatMessage? {
        val result = sendMessageFn(gid, inflight.body, inflight.replyTo?.id, retry)
        var confirmedMessage: ChatMessage? = null
        result.fold(
            onSuccess = { confirmed ->
                confirmedMessage = confirmed
                if (confirmed != null) {
                    stateMutex.withLock {
                        val base =
                            messagesByGroup[gid]
                                ?: if (_uiState.value.activeGroupId == gid) _uiState.value.messages else emptyList()
                        val updated =
                            base
                                .mapNotNull { m ->
                                    when {
                                        m.localId == inflight.localId -> confirmed.copy(deliveryState = "sent")
                                        m.id == confirmed.id && m.id > 0L -> null
                                        else -> m
                                    }
                                }.sortedWith(messageComparator)
                        messagesByGroup[gid] = updated
                        savedLiveTailByGroup[gid]?.let { tail ->
                            savedLiveTailByGroup[gid] =
                                tail
                                    .mapNotNull { m ->
                                        when {
                                            m.localId == inflight.localId -> confirmed.copy(deliveryState = "sent")
                                            m.id == confirmed.id && m.id > 0L -> null
                                            else -> m
                                        }
                                    }.sortedWith(messageComparator)
                        }
                        if (_uiState.value.activeGroupId == gid) {
                            _uiState.value = _uiState.value.copy(messages = updated)
                        }
                    }
                    inflight.localId?.let { lid -> deleteLocalChatMessageFn?.invoke(gid, lid) }
                    saveChatMessagesFn?.invoke(gid, listOf(confirmed))
                }
                // Poll without jumping lastIdByGroup past confirmed.id so intervening peer messages are never skipped.
                pollOnce(gid)
            },
            onFailure = { err ->
                stateMutex.withLock {
                    val base =
                        messagesByGroup[gid]
                            ?: if (_uiState.value.activeGroupId == gid) _uiState.value.messages else emptyList()
                    val updated =
                        base.map {
                            if (it.localId == inflight.localId) it.copy(deliveryState = "failed") else it
                        }
                    messagesByGroup[gid] = updated
                    savedLiveTailByGroup[gid]?.let { tail ->
                        savedLiveTailByGroup[gid] =
                            tail.map {
                                if (it.localId == inflight.localId) it.copy(deliveryState = "failed") else it
                            }
                    }
                    if (_uiState.value.activeGroupId == gid) {
                        _uiState.value =
                            _uiState.value.copy(
                                messages = updated,
                                lastError = err.message ?: "发送失败",
                            )
                    }
                }
            },
        )
        return confirmedMessage
    }

    suspend fun applyUpdatedServerMessage(updated: ChatMessage) {
        val settled = updated.copy(deliveryState = "sent")
        if (settled.id <= 0L) return
        val targetGid = if (settled.groupId > 0L) settled.groupId else _uiState.value.activeGroupId
        val updatedInWindow =
            stateMutex.withLock {
                val base =
                    messagesByGroup[targetGid]
                        ?: if (_uiState.value.activeGroupId == targetGid) _uiState.value.messages else emptyList()
                val existing = base.firstOrNull { it.id == settled.id } ?: return@withLock false
                val preserved = settled.copy(floor = settled.floor ?: existing.floor)
                val next =
                    refreshReferences(
                        messages = base.map { if (it.id == preserved.id) preserved else it },
                        source = preserved,
                    )
                messagesByGroup[targetGid] = next
                if (_uiState.value.activeGroupId == targetGid) {
                    _uiState.value = _uiState.value.copy(messages = next)
                }
                true
            }
        if (updatedInWindow) {
            saveChatMessagesFn?.invoke(targetGid, listOf(settled))
        }
    }

    suspend fun toggleReaction(
        msgId: Long,
        emoji: String,
    ) {
        val directResult = runCatching { postReactionMsgFn(msgId, emoji) }
        val directMsg = directResult.getOrNull()
        if (directMsg != null) {
            applyUpdatedServerMessage(directMsg)
            return
        }
        val fallbackResult = runCatching { toggleReactionFn(msgId, emoji) }
        if (fallbackResult.getOrDefault(false)) {
            pollOnce(_uiState.value.activeGroupId)
        } else {
            val errMsg =
                fallbackResult.exceptionOrNull()?.message
                    ?: directResult.exceptionOrNull()?.message
                    ?: "回应失败"
            _uiState.update { it.copy(lastError = errMsg) }
        }
    }

    suspend fun sendBoost(
        msgId: Long,
        text: String,
    ): Result<Unit> {
        val res = postBoostFn(msgId, text)
        return res.fold(
            onSuccess = { msg ->
                if (msg != null) {
                    applyUpdatedServerMessage(msg)
                } else {
                    pollOnce(_uiState.value.activeGroupId)
                }
                Result.success(Unit)
            },
            onFailure = { err ->
                _uiState.update { it.copy(lastError = err.message ?: "回应失败") }
                Result.failure(err)
            },
        )
    }

    suspend fun recallMessage(msgId: Long) {
        val res = runCatching { deleteMessageFn(msgId) }
        if (res.getOrDefault(false)) {
            pollOnce(_uiState.value.activeGroupId)
        } else {
            val errMsg = res.exceptionOrNull()?.message ?: "撤回失败"
            _uiState.update { it.copy(lastError = errMsg) }
        }
    }

    /**
     * Pure merge function suitable for direct unit testing:
     * - Applies `changed` ONLY for messages already loaded in [current] (never splicing older out-of-window
     *   messages into the timeline and creating gaps), and refreshes matching `replyTo` summaries.
     * - Converges/settles local inflight optimistic items when an incoming `m.mine == true` server
     *   item matches normalized `body` and `replyTo?.id`.
     */
    fun mergeServerDelta(
        current: List<ChatMessage>,
        newItems: List<ChatMessage>,
        changedItems: List<ChatMessage>,
        isLiveIncremental: Boolean = false,
    ): List<ChatMessage> =
        mergeServerDeltaWithDirty(
            current = current,
            newItems = newItems,
            changedItems = changedItems,
            isLiveIncremental = isLiveIncremental,
        ).messages

    internal fun mergeServerDeltaWithDirty(
        current: List<ChatMessage>,
        newItems: List<ChatMessage>,
        changedItems: List<ChatMessage>,
        isLiveIncremental: Boolean = false,
    ): MergeDeltaResult {
        if (newItems.isEmpty() && changedItems.isEmpty()) {
            return MergeDeltaResult(messages = current, dirtyMessages = emptyList())
        }

        val byServerId = LinkedHashMap<Long, ChatMessage>()
        val remainingInflight = mutableListOf<ChatMessage>()
        val dirtyIds = LinkedHashSet<Long>()

        for (m in current) {
            if (m.id > 0L) {
                byServerId[m.id] = m
            } else {
                remainingInflight += m
            }
        }
        val existingIds = byServerId.keys.toHashSet()

        for (inc in newItems) {
            if (inc.id > 0L) {
                val prev = byServerId[inc.id]
                byServerId[inc.id] =
                    inc.copy(
                        floor = inc.floor ?: prev?.floor,
                        deliveryState = "sent",
                    )
                dirtyIds.add(inc.id)
                if (inc.mine) {
                    val incNorm = ChatRichTextParser.normalizeForMatch(inc.body)
                    val incReplyId = inc.replyTo?.id
                    val matchIdx =
                        remainingInflight.indexOfFirst { inf ->
                            ChatRichTextParser.normalizeForMatch(inf.body) == incNorm &&
                                inf.replyTo?.id == incReplyId
                        }
                    if (matchIdx >= 0) {
                        remainingInflight.removeAt(matchIdx)
                    }
                }
            }
        }

        if (isLiveIncremental) {
            for (inc in newItems) {
                if (inc.id > 0L && !existingIds.contains(inc.id) && !inc.deleted) {
                    val parentId = inc.replyTo?.id ?: continue
                    val parent = byServerId[parentId] ?: continue
                    byServerId[parentId] = parent.copy(replyCount = parent.replyCount + 1)
                    dirtyIds.add(parentId)
                }
            }
        }

        for (chg in changedItems) {
            if (chg.id > 0L) {
                val existing = byServerId[chg.id]
                if (existing != null) {
                    val updated =
                        chg.copy(
                            floor = chg.floor ?: existing.floor,
                            deliveryState = "sent",
                        )
                    byServerId[chg.id] = updated
                    dirtyIds.add(chg.id)
                    for ((keyId, item) in byServerId) {
                        val ref = item.replyTo
                        if (ref != null && ref.id == updated.id) {
                            val newPreview = updatedReplyPreview(ref, updated)
                            if (newPreview != ref) {
                                byServerId[keyId] = item.copy(replyTo = newPreview)
                                dirtyIds.add(keyId)
                            }
                        }
                    }
                }
            }
        }

        val combined = ArrayList<ChatMessage>(byServerId.size + remainingInflight.size)
        combined.addAll(byServerId.values)
        combined.addAll(remainingInflight)
        combined.sortWith(messageComparator)
        val dirtyMessages = dirtyIds.mapNotNull { byServerId[it] }
        return MergeDeltaResult(messages = combined, dirtyMessages = dirtyMessages)
    }

    private fun refreshReferences(
        messages: List<ChatMessage>,
        source: ChatMessage,
    ): List<ChatMessage> =
        messages.map { m ->
            val ref = m.replyTo
            if (ref != null && ref.id == source.id) {
                m.copy(replyTo = updatedReplyPreview(ref, source))
            } else {
                m
            }
        }

    private fun updatedReplyPreview(
        ref: ChatReplyPreview,
        source: ChatMessage,
    ): ChatReplyPreview =
        if (source.deleted) {
            ref.copy(deleted = true, body = "", text = null)
        } else {
            val summary = ChatRichTextParser.previewSummary(source.body).take(200)
            ref.copy(
                deleted = false,
                body = source.body,
                text = summary.ifBlank { ref.text },
            )
        }

    private val messageComparator =
        Comparator<ChatMessage> { a, b ->
            when {
                a.id > 0L && b.id > 0L -> a.id.compareTo(b.id)
                a.id > 0L -> -1
                b.id > 0L -> 1
                else -> a.createdAt.compareTo(b.createdAt)
            }
        }

    private fun maxOfId(
        items: List<ChatMessage>,
        fallback: Long,
    ): Long? {
        val mx = items.maxOfOrNull { it.id } ?: return null
        return maxOf(mx, fallback)
    }

    companion object {
        private const val KV_PINNED_SESSIONS = "chat.pinned.v1"
        private const val KV_MUTED_DMS = "chat.dm_muted.v1"
        private const val KV_SCROLL_POLICY = "chat.scroll_policy.v1"
        private const val KV_CLEAN_DECO = "chat.clean_deco.v1"
        const val KV_DM_ENABLED = "chat.dm_enabled.v1"
        const val KV_SWIPE_SWITCH_GROUPS = "chat.swipe_switch_groups.v1"
        private const val KV_DRAFT_PREFIX = "chat.drafts.v2:"
    }
}
