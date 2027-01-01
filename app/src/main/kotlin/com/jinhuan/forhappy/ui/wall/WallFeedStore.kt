package com.jinhuan.forhappy.ui.wall

import com.jinhuan.forhappy.core.model.DayEntry
import com.jinhuan.forhappy.core.model.DaysResponse
import com.jinhuan.forhappy.core.model.MemeItem
import com.jinhuan.forhappy.core.model.MemesPageResponse
import com.jinhuan.forhappy.core.model.WallFilterState
import com.jinhuan.forhappy.core.network.api.ForHappyApiClient
import com.jinhuan.forhappy.core.seen.SeenTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

data class WallFeedUiState(
    val memes: List<MemeItem> = emptyList(),
    val daysMeta: List<DayEntry> = emptyList(),
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val fetchOffset: Int = 0,
    val currentPage: Int = 1,
    val unseenAnchor: String? = null,
    val feedError: String? = null,
    val loadMoreError: String? = null,
)

data class WallFeedPageRequest(
    val limit: Int,
    val offset: Int,
    val page: Int?,
    val day: String?,
    val focus: Long?,
    val tag: String?,
    val query: String?,
    val series: String?,
    val sort: String,
    val unseenOnly: Boolean,
    val beforeAnchor: String?,
    val guestSeenIds: List<Long>,
    val textFilter: String,
    val nsfwModeParam: String?,
    val author: String?,
)

data class WallDaysRequest(
    val limitDays: Int,
    val fromDay: String?,
    val tag: String?,
    val search: String?,
    val sort: String,
    val unseenOnly: Boolean,
    val guestSeenIds: List<Long>,
    val textFilter: String,
    val nsfwModeParam: String?,
    val author: String?,
)

interface WallFeedDataSource {
    suspend fun fetchMemesPage(request: WallFeedPageRequest): Result<MemesPageResponse>

    suspend fun fetchDays(request: WallDaysRequest): DaysResponse?

    suspend fun toggleLike(memeId: Long): JsonObject?

    suspend fun flushSeen(): Boolean = true

    fun guestSeenSnapshot(): List<Long> = emptyList()

    fun ingestFetchedMemes(items: List<MemeItem>) {}

    fun isSeen(
        memeId: Long,
        seenAt: Long?,
    ): Boolean = false

    fun resetDayDeltaCounter() {}
}

class ApiWallFeedDataSource(
    private val api: ForHappyApiClient,
    private val seenTracker: SeenTracker?,
) : WallFeedDataSource {
    override suspend fun fetchMemesPage(request: WallFeedPageRequest): Result<MemesPageResponse> =
        api.fetchMemesPageResult(
            limit = request.limit,
            offset = request.offset,
            page = request.page,
            day = request.day,
            focus = request.focus,
            tag = request.tag,
            query = request.query,
            series = request.series,
            sort = request.sort,
            unseenOnly = request.unseenOnly,
            beforeAnchor = request.beforeAnchor,
            guestSeenIds = request.guestSeenIds,
            textFilter = request.textFilter,
            nsfwModeParam = request.nsfwModeParam,
            author = request.author,
        )

    override suspend fun fetchDays(request: WallDaysRequest): DaysResponse =
        api.fetchDays(
            limitDays = request.limitDays,
            fromDay = request.fromDay,
            tag = request.tag,
            search = request.search,
            sort = request.sort,
            unseenOnly = request.unseenOnly,
            guestSeenIds = request.guestSeenIds,
            textFilter = request.textFilter,
            nsfwModeParam = request.nsfwModeParam,
            author = request.author,
        )

    override suspend fun toggleLike(memeId: Long): JsonObject? = api.toggleLike(memeId)

    override suspend fun flushSeen(): Boolean = seenTracker?.flushNow() ?: true

    override fun guestSeenSnapshot(): List<Long> = seenTracker?.guestSeenSnapshot().orEmpty()

    override fun ingestFetchedMemes(items: List<MemeItem>) {
        seenTracker?.ingestFetchedMemes(items)
    }

    override fun isSeen(
        memeId: Long,
        seenAt: Long?,
    ): Boolean = seenTracker?.isSeen(memeId, seenAt) == true

    override fun resetDayDeltaCounter() {
        seenTracker?.resetDayDeltaCounter()
    }
}

class WallFeedStore(
    private val scope: CoroutineScope,
    private val dataSource: WallFeedDataSource,
) {
    private val _state = MutableStateFlow(WallFeedUiState())
    val state: StateFlow<WallFeedUiState> = _state.asStateFlow()

    private val _toastMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessages: SharedFlow<String> = _toastMessages.asSharedFlow()

    private var reloadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var requestGeneration: Long = 0L
    private var activeFilter: WallFilterState = WallFilterState()
    private var activeIsLoggedIn: Boolean = false
    private val inFlightLikeIds = mutableSetOf<Long>()

    fun reload(
        filter: WallFilterState,
        isLoggedIn: Boolean,
        asRefresh: Boolean = false,
        onLoaded: (suspend (List<MemeItem>) -> Unit)? = null,
    ) {
        reloadJob?.cancel()
        loadMoreJob?.cancel()
        val generation = ++requestGeneration
        activeFilter = filter
        activeIsLoggedIn = isLoggedIn

        _state.update { cur ->
            cur.copy(
                loading = if (asRefresh) false else true,
                refreshing = asRefresh,
                loadingMore = false,
                feedError = null,
                loadMoreError = null,
            )
        }

        reloadJob =
            scope.launch {
                val flushOk = dataSource.flushSeen()
                if (generation != requestGeneration) return@launch

                val guestSnap =
                    if (!isLoggedIn && filter.unseenOnly) {
                        dataSource.guestSeenSnapshot()
                    } else {
                        emptyList()
                    }
                val useFlatPage = filter.fromDay == null && filter.focusMemeId == null
                val tagsCsv = filter.tags.takeIf { it.isNotEmpty() }?.joinToString(",")
                val q = filter.searchQuery.trim().ifBlank { null }
                val author = filter.author.trim().ifBlank { null }
                val series = filter.series.trim().ifBlank { null }
                val nsfwParam = filter.nsfwQueryValue()

                val pageDef =
                    async {
                        dataSource.fetchMemesPage(
                            WallFeedPageRequest(
                                limit = 40,
                                offset = 0,
                                page = if (useFlatPage) 1 else null,
                                day = filter.fromDay,
                                focus = filter.focusMemeId,
                                tag = tagsCsv,
                                query = q,
                                series = series,
                                sort = filter.sort,
                                unseenOnly = filter.unseenOnly,
                                beforeAnchor = null,
                                guestSeenIds = guestSnap,
                                textFilter = filter.textFilter,
                                nsfwModeParam = nsfwParam,
                                author = author,
                            ),
                        )
                    }
                val daysDef =
                    async {
                        if (filter.isByDay) {
                            dataSource.fetchDays(
                                WallDaysRequest(
                                    limitDays = 45,
                                    fromDay = filter.fromDay,
                                    tag = tagsCsv,
                                    search = q,
                                    sort = filter.sort,
                                    unseenOnly = filter.unseenOnly,
                                    guestSeenIds = guestSnap,
                                    textFilter = filter.textFilter,
                                    nsfwModeParam = nsfwParam,
                                    author = author,
                                ),
                            )
                        } else {
                            null
                        }
                    }

                val pageResult = pageDef.await()
                val daysResp = daysDef.await()
                if (generation != requestGeneration) return@launch

                val page =
                    pageResult.getOrElse { err ->
                        val errMsg = err.message?.takeIf { it.isNotBlank() } ?: "加载失败，请重试"
                        val hadLoadedPosts = _state.value.memes.isNotEmpty()
                        _state.update { cur ->
                            cur.copy(
                                loading = false,
                                refreshing = false,
                                feedError = errMsg,
                            )
                        }
                        if (hadLoadedPosts) {
                            _toastMessages.tryEmit(errMsg)
                        }
                        return@launch
                    }

                if (daysResp != null && flushOk) {
                    dataSource.resetDayDeltaCounter()
                }
                dataSource.ingestFetchedMemes(page.items)
                val filtered =
                    if (filter.unseenOnly) {
                        page.items.filter { !dataSource.isSeen(it.id, it.seenAt) }
                    } else {
                        page.items
                    }

                _state.update { cur ->
                    cur.copy(
                        memes = filtered,
                        daysMeta = daysResp?.days ?: cur.daysMeta,
                        loading = false,
                        refreshing = false,
                        loadingMore = false,
                        hasMore = page.more,
                        fetchOffset = page.offset + page.items.size,
                        currentPage = 1,
                        unseenAnchor = page.anchor,
                        feedError = null,
                        loadMoreError = null,
                    )
                }
                onLoaded?.invoke(filtered)
            }
    }

    fun loadMore() {
        val snapshot = _state.value
        if (snapshot.loading || snapshot.loadingMore || !snapshot.hasMore) return
        if (loadMoreJob?.isActive == true) return

        val generation = requestGeneration
        val filter = activeFilter
        val isLoggedIn = activeIsLoggedIn

        _state.update { it.copy(loadingMore = true, loadMoreError = null) }

        loadMoreJob =
            scope.launch {
                if (filter.unseenOnly) {
                    dataSource.flushSeen()
                    if (generation != requestGeneration) return@launch
                }
                val guestSnap =
                    if (!isLoggedIn && filter.unseenOnly) {
                        dataSource.guestSeenSnapshot()
                    } else {
                        emptyList()
                    }
                val useFlatPage = filter.fromDay == null && filter.focusMemeId == null
                val tagsCsv = filter.tags.takeIf { it.isNotEmpty() }?.joinToString(",")
                val q = filter.searchQuery.trim().ifBlank { null }
                val author = filter.author.trim().ifBlank { null }
                val series = filter.series.trim().ifBlank { null }
                val nsfwParam = filter.nsfwQueryValue()
                val existingIds =
                    _state.value.memes
                        .asSequence()
                        .map { it.id }
                        .toHashSet()

                var nextOffset = _state.value.fetchOffset
                var nextPageNumber = _state.value.currentPage
                var nextAnchor = _state.value.unseenAnchor
                var nextHasMore = _state.value.hasMore
                var hops = 0
                val accAppended = mutableListOf<MemeItem>()

                while (hops < 3 && accAppended.isEmpty() && nextHasMore) {
                    hops += 1
                    val reqPage = if (useFlatPage) nextPageNumber + 1 else null
                    val res =
                        dataSource.fetchMemesPage(
                            WallFeedPageRequest(
                                limit = 30,
                                offset = nextOffset,
                                page = reqPage,
                                day = filter.fromDay,
                                focus = null,
                                tag = tagsCsv,
                                query = q,
                                series = series,
                                sort = filter.sort,
                                unseenOnly = filter.unseenOnly,
                                beforeAnchor = nextAnchor,
                                guestSeenIds = guestSnap,
                                textFilter = filter.textFilter,
                                nsfwModeParam = nsfwParam,
                                author = author,
                            ),
                        )
                    if (generation != requestGeneration) return@launch

                    val page =
                        res.getOrElse { err ->
                            val errMsg = err.message?.takeIf { it.isNotBlank() } ?: "加载更多失败，请重试"
                            _state.update { cur ->
                                cur.copy(
                                    memes = if (accAppended.isNotEmpty()) cur.memes + accAppended else cur.memes,
                                    fetchOffset = nextOffset,
                                    currentPage = nextPageNumber,
                                    unseenAnchor = nextAnchor,
                                    hasMore = true,
                                    loadingMore = false,
                                    loadMoreError = errMsg,
                                )
                            }
                            return@launch
                        }

                    if (useFlatPage) {
                        nextPageNumber += 1
                    }
                    if (nextAnchor == null && page.anchor != null) {
                        nextAnchor = page.anchor
                    }
                    dataSource.ingestFetchedMemes(page.items)
                    val batch =
                        page.items.filter { existingIds.add(it.id) }.let { list ->
                            if (filter.unseenOnly) list.filter { !dataSource.isSeen(it.id, it.seenAt) } else list
                        }
                    accAppended.addAll(batch)
                    nextOffset = page.offset + page.items.size
                    nextHasMore = page.more && page.items.isNotEmpty()
                }

                if (generation != requestGeneration) return@launch

                _state.update { cur ->
                    cur.copy(
                        memes = if (accAppended.isNotEmpty()) cur.memes + accAppended else cur.memes,
                        fetchOffset = nextOffset,
                        currentPage = nextPageNumber,
                        unseenAnchor = nextAnchor,
                        hasMore = nextHasMore,
                        loadingMore = false,
                        loadMoreError = null,
                    )
                }
            }
    }

    fun toggleLike(memeId: Long) {
        if (!inFlightLikeIds.add(memeId)) return
        val previous = _state.value.memes.firstOrNull { it.id == memeId }
        if (previous == null) {
            inFlightLikeIds.remove(memeId)
            return
        }

        val optimisticLiked = !previous.liked
        val optimisticLikes = if (previous.liked) maxOf(0, previous.likes - 1) else previous.likes + 1
        val optimisticLikeCount = if (previous.liked) maxOf(0, previous.likeCount - 1) else previous.likeCount + 1

        _state.update { cur ->
            cur.copy(
                memes =
                    cur.memes.map { item ->
                        if (item.id == memeId) {
                            item.copy(
                                liked = optimisticLiked,
                                likes = optimisticLikes,
                                likeCount = optimisticLikeCount,
                            )
                        } else {
                            item
                        }
                    },
            )
        }

        scope.launch {
            try {
                val res = dataSource.toggleLike(memeId)
                if (res == null) {
                    _state.update { cur ->
                        cur.copy(
                            memes =
                                cur.memes.map { item ->
                                    if (item.id == memeId) {
                                        item.copy(
                                            liked = previous.liked,
                                            likes = previous.likes,
                                            likeCount = previous.likeCount,
                                        )
                                    } else {
                                        item
                                    }
                                },
                        )
                    }
                    _toastMessages.tryEmit("点赞失败，请重试")
                } else {
                    val serverLiked = res["liked"]?.jsonPrimitive?.booleanOrNull
                    val serverLikes =
                        res["likes"]?.jsonPrimitive?.intOrNull
                            ?: res["like_count"]?.jsonPrimitive?.intOrNull
                    if (serverLiked != null || serverLikes != null) {
                        _state.update { cur ->
                            cur.copy(
                                memes =
                                    cur.memes.map { item ->
                                        if (item.id == memeId) {
                                            item.copy(
                                                liked = serverLiked ?: item.liked,
                                                likes = serverLikes ?: item.likes,
                                                likeCount = serverLikes ?: item.likeCount,
                                            )
                                        } else {
                                            item
                                        }
                                    },
                            )
                        }
                    }
                }
            } finally {
                inFlightLikeIds.remove(memeId)
            }
        }
    }

    fun updateMeme(updated: MemeItem) {
        _state.update { cur ->
            cur.copy(memes = cur.memes.map { if (it.id == updated.id) updated else it })
        }
    }

    fun removeMeme(memeId: Long) {
        _state.update { cur ->
            cur.copy(memes = cur.memes.filterNot { it.id == memeId })
        }
    }

    fun cancelAll() {
        reloadJob?.cancel()
        loadMoreJob?.cancel()
    }
}
