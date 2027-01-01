package com.jinhuan.forhappy

import com.jinhuan.forhappy.core.model.DaysResponse
import com.jinhuan.forhappy.core.model.MemeItem
import com.jinhuan.forhappy.core.model.MemesPageResponse
import com.jinhuan.forhappy.core.model.WallFilterState
import com.jinhuan.forhappy.ui.wall.WallDaysRequest
import com.jinhuan.forhappy.ui.wall.WallFeedDataSource
import com.jinhuan.forhappy.ui.wall.WallFeedPageRequest
import com.jinhuan.forhappy.ui.wall.WallFeedStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WallFeedStoreTest {
    private class FakeWallFeedDataSource(
        var fetchPageHandler: suspend (WallFeedPageRequest) -> Result<MemesPageResponse> = {
            Result.success(MemesPageResponse())
        },
        var fetchDaysHandler: suspend (WallDaysRequest) -> DaysResponse? = { DaysResponse() },
        var toggleLikeHandler: suspend (Long) -> JsonObject? = { buildJsonObject { put("ok", JsonPrimitive(true)) } },
    ) : WallFeedDataSource {
        val pageRequests = mutableListOf<WallFeedPageRequest>()
        val likeCalls = mutableListOf<Long>()

        override suspend fun fetchMemesPage(request: WallFeedPageRequest): Result<MemesPageResponse> {
            pageRequests += request
            return fetchPageHandler(request)
        }

        override suspend fun fetchDays(request: WallDaysRequest): DaysResponse? = fetchDaysHandler(request)

        override suspend fun toggleLike(memeId: Long): JsonObject? {
            likeCalls += memeId
            return toggleLikeHandler(memeId)
        }
    }

    @Test
    fun initialLoadErrorShowsErrorAndRecoversOnRetry() =
        runTest {
            var attempt = 0
            val ds =
                FakeWallFeedDataSource(
                    fetchPageHandler = {
                        attempt += 1
                        if (attempt == 1) {
                            Result.failure(IllegalStateException("网络异常，请检查连接后重试"))
                        } else {
                            Result.success(
                                MemesPageResponse(
                                    items = listOf(MemeItem(id = 101L, title = "recovered")),
                                    offset = 0,
                                    more = true,
                                ),
                            )
                        }
                    },
                )
            val store = WallFeedStore(scope = this, dataSource = ds)

            store.reload(WallFilterState(), isLoggedIn = true)
            advanceUntilIdle()

            assertFalse(store.state.value.loading)
            assertTrue(
                store.state.value.memes
                    .isEmpty(),
            )
            assertEquals("网络异常，请检查连接后重试", store.state.value.feedError)

            store.reload(WallFilterState(), isLoggedIn = true)
            advanceUntilIdle()

            assertFalse(store.state.value.loading)
            assertNull(store.state.value.feedError)
            assertEquals(
                listOf(101L),
                store.state.value.memes
                    .map { it.id },
            )
            assertTrue(store.state.value.hasMore)
        }

    @Test
    fun refreshFailurePreservesLoadedPostsAndEmitsToast() =
        runTest {
            var failNext = false
            val ds =
                FakeWallFeedDataSource(
                    fetchPageHandler = {
                        if (failNext) {
                            Result.failure(IllegalStateException("加载失败 (HTTP 503)"))
                        } else {
                            Result.success(
                                MemesPageResponse(
                                    items =
                                        listOf(
                                            MemeItem(id = 1L, title = "post-1"),
                                            MemeItem(id = 2L, title = "post-2"),
                                        ),
                                    offset = 0,
                                    more = true,
                                ),
                            )
                        }
                    },
                )
            val store = WallFeedStore(scope = this, dataSource = ds)
            val toasts = mutableListOf<String>()
            val collectJob = launch { store.toastMessages.toList(toasts) }

            store.reload(WallFilterState(), isLoggedIn = true)
            advanceUntilIdle()
            assertEquals(
                listOf(1L, 2L),
                store.state.value.memes
                    .map { it.id },
            )

            failNext = true
            store.reload(WallFilterState(), isLoggedIn = true, asRefresh = true)
            advanceUntilIdle()

            assertFalse(store.state.value.refreshing)
            assertEquals(
                listOf(1L, 2L),
                store.state.value.memes
                    .map { it.id },
            )
            assertEquals("加载失败 (HTTP 503)", store.state.value.feedError)
            assertEquals(listOf("加载失败 (HTTP 503)"), toasts)

            collectJob.cancel()
        }

    @Test
    fun rapidFilterSwitchCancelsStaleReloadAndIgnoresLateResponse() =
        runTest {
            val firstResponse = CompletableDeferred<Result<MemesPageResponse>>()
            val secondResponse = CompletableDeferred<Result<MemesPageResponse>>()

            val ds =
                FakeWallFeedDataSource(
                    fetchPageHandler = { req ->
                        if (req.sort == "hot") firstResponse.await() else secondResponse.await()
                    },
                )
            val store = WallFeedStore(scope = this, dataSource = ds)

            // Trigger filter 1 ("hot"), then rapidly switch to filter 2 ("new")
            store.reload(WallFilterState(sort = "hot"), isLoggedIn = true)
            store.reload(WallFilterState(sort = "new"), isLoggedIn = true)

            // Second filter responds first
            secondResponse.complete(
                Result.success(
                    MemesPageResponse(
                        items = listOf(MemeItem(id = 200L, title = "latest-filter")),
                        offset = 0,
                        more = false,
                    ),
                ),
            )
            advanceUntilIdle()

            // Stale first filter response completes later
            firstResponse.complete(
                Result.success(
                    MemesPageResponse(
                        items = listOf(MemeItem(id = 100L, title = "stale-filter")),
                        offset = 0,
                        more = true,
                    ),
                ),
            )
            advanceUntilIdle()

            assertEquals(
                listOf(200L),
                store.state.value.memes
                    .map { it.id },
            )
            assertFalse(store.state.value.hasMore)
            assertEquals(1, store.state.value.fetchOffset)
        }

    @Test
    fun loadMoreErrorKeepsHasMoreAndCursorIntactForRetry() =
        runTest {
            var page2Attempts = 0
            val ds =
                FakeWallFeedDataSource(
                    fetchPageHandler = { req ->
                        when (req.page) {
                            1 ->
                                Result.success(
                                    MemesPageResponse(
                                        items = listOf(MemeItem(id = 1L), MemeItem(id = 2L)),
                                        offset = 0,
                                        more = true,
                                    ),
                                )
                            2 -> {
                                page2Attempts += 1
                                if (page2Attempts == 1) {
                                    Result.failure(IllegalStateException("网络超时"))
                                } else {
                                    Result.success(
                                        MemesPageResponse(
                                            items = listOf(MemeItem(id = 3L), MemeItem(id = 4L)),
                                            offset = 2,
                                            more = false,
                                        ),
                                    )
                                }
                            }
                            else -> Result.failure(IllegalStateException("Unexpected page ${req.page}"))
                        }
                    },
                )
            val store = WallFeedStore(scope = this, dataSource = ds)

            store.reload(WallFilterState(), isLoggedIn = true)
            advanceUntilIdle()
            assertEquals(
                listOf(1L, 2L),
                store.state.value.memes
                    .map { it.id },
            )
            assertEquals(1, store.state.value.currentPage)
            assertEquals(2, store.state.value.fetchOffset)
            assertTrue(store.state.value.hasMore)

            // First loadMore fails -> hasMore stays true, cursor does not advance, loadMoreError is set
            store.loadMore()
            advanceUntilIdle()

            assertFalse(store.state.value.loadingMore)
            assertTrue(store.state.value.hasMore)
            assertEquals(1, store.state.value.currentPage)
            assertEquals(2, store.state.value.fetchOffset)
            assertEquals("网络超时", store.state.value.loadMoreError)
            assertEquals(
                listOf(1L, 2L),
                store.state.value.memes
                    .map { it.id },
            )

            // Retry loadMore succeeds from preserved cursor (page 2, offset 2)
            store.loadMore()
            advanceUntilIdle()

            assertFalse(store.state.value.loadingMore)
            assertNull(store.state.value.loadMoreError)
            assertFalse(store.state.value.hasMore)
            assertEquals(2, store.state.value.currentPage)
            assertEquals(4, store.state.value.fetchOffset)
            assertEquals(
                listOf(1L, 2L, 3L, 4L),
                store.state.value.memes
                    .map { it.id },
            )
        }

    @Test
    fun toggleLikeRollsBackOnNullResponseAndGuardsInFlightDuplicateCalls() =
        runTest {
            val firstLikeGate = CompletableDeferred<JsonObject?>()
            var callNum = 0
            val ds =
                FakeWallFeedDataSource(
                    fetchPageHandler = {
                        Result.success(
                            MemesPageResponse(
                                items = listOf(MemeItem(id = 42L, liked = false, likes = 5, likeCount = 5)),
                                offset = 0,
                                more = false,
                            ),
                        )
                    },
                    toggleLikeHandler = {
                        callNum += 1
                        if (callNum == 1) {
                            firstLikeGate.await()
                        } else {
                            buildJsonObject {
                                put("liked", JsonPrimitive(true))
                                put("likes", JsonPrimitive(6))
                            }
                        }
                    },
                )
            val store = WallFeedStore(scope = this, dataSource = ds)
            val toasts = mutableListOf<String>()
            val collectJob = launch { store.toastMessages.toList(toasts) }

            store.reload(WallFilterState(), isLoggedIn = true)
            advanceUntilIdle()

            // Tap like twice while first request is still in flight
            store.toggleLike(42L)
            store.toggleLike(42L)

            // Optimistic update applied immediately (shared by grid, pager, and fullscreen viewer)
            val optimistic =
                store.state.value.memes
                    .first { it.id == 42L }
            assertTrue(optimistic.liked)
            assertEquals(6, optimistic.likes)
            assertEquals(6, optimistic.likeCount)

            // Server fails (returns null) -> rolls back to liked=false, likes=5, emits error toast
            firstLikeGate.complete(null)
            advanceUntilIdle()

            assertEquals(1, ds.likeCalls.size)
            val rolledBack =
                store.state.value.memes
                    .first { it.id == 42L }
            assertFalse(rolledBack.liked)
            assertEquals(5, rolledBack.likes)
            assertEquals(5, rolledBack.likeCount)
            assertEquals(listOf("点赞失败，请重试"), toasts)

            // Subsequent like succeeds and stays synced
            store.toggleLike(42L)
            advanceUntilIdle()

            assertEquals(2, ds.likeCalls.size)
            val confirmed =
                store.state.value.memes
                    .first { it.id == 42L }
            assertTrue(confirmed.liked)
            assertEquals(6, confirmed.likes)
            assertEquals(6, confirmed.likeCount)
            assertNotNull(
                store.state.value.memes
                    .firstOrNull { it.id == 42L },
            )

            collectJob.cancel()
        }
}
