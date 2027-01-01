package com.jinhuan.forhappy

import com.jinhuan.forhappy.core.model.FolderItem
import com.jinhuan.forhappy.core.model.MeItemsResponse
import com.jinhuan.forhappy.core.model.MemeItem
import com.jinhuan.forhappy.ui.me.MeItemsRequest
import com.jinhuan.forhappy.ui.me.MeStreamDataSource
import com.jinhuan.forhappy.ui.me.MeStreamQuery
import com.jinhuan.forhappy.ui.me.MeStreamStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MeStreamStoreTest {
    private class FakeMeStreamDataSource(
        var fetchItemsHandler: suspend (MeItemsRequest) -> Result<MeItemsResponse> = {
            Result.success(MeItemsResponse())
        },
        var fetchFoldersHandler: suspend () -> List<FolderItem> = { emptyList() },
        var createFolderHandler: suspend (String) -> Result<Pair<Long?, List<FolderItem>>> = {
            Result.success(1L to listOf(FolderItem(id = 1L, name = it)))
        },
        var renameFolderHandler: suspend (Long, String) -> Result<List<FolderItem>?> = { id, name ->
            Result.success(listOf(FolderItem(id = id, name = name)))
        },
        var deleteFolderHandler: suspend (Long) -> Result<Unit> = { Result.success(Unit) },
    ) : MeStreamDataSource {
        val requests = mutableListOf<MeItemsRequest>()

        override suspend fun fetchMeItems(request: MeItemsRequest): Result<MeItemsResponse> {
            requests += request
            return fetchItemsHandler(request)
        }

        override suspend fun fetchFolders(): List<FolderItem> = fetchFoldersHandler()

        override suspend fun createFolder(name: String): Result<Pair<Long?, List<FolderItem>>> = createFolderHandler(name)

        override suspend fun renameFolder(
            folderId: Long,
            newName: String,
        ): Result<List<FolderItem>?> = renameFolderHandler(folderId, newName)

        override suspend fun deleteFolder(folderId: Long): Result<Unit> = deleteFolderHandler(folderId)
    }

    @Test
    fun switchingTabCancelsInFlightLoadMoreAndDropsLatePaginationResponse() =
        runTest {
            val favPage2Gate = CompletableDeferred<Result<MeItemsResponse>>()
            val likePage1Gate = CompletableDeferred<Result<MeItemsResponse>>()

            val ds =
                FakeMeStreamDataSource(
                    fetchItemsHandler = { req ->
                        when {
                            req.tab == "fav" && req.page == 1 ->
                                Result.success(
                                    MeItemsResponse(
                                        items = listOf(MemeItem(id = 1L, title = "fav-1")),
                                        more = true,
                                    ),
                                )
                            req.tab == "fav" && req.page == 2 -> favPage2Gate.await()
                            req.tab == "like" && req.page == 1 -> likePage1Gate.await()
                            else -> Result.success(MeItemsResponse())
                        }
                    },
                )
            val store = MeStreamStore(scope = this, dataSource = ds)

            // Load page 1 of "fav"
            store.updateQuery(MeStreamQuery(userId = 10L, tab = "fav"))
            advanceUntilIdle()
            assertEquals(
                listOf(1L),
                store.state.value.items
                    .map { it.id },
            )
            assertTrue(store.state.value.hasMore)

            // Trigger loadMore on "fav" (page 2 stays in-flight)
            store.loadMore()
            runCurrent()
            assertTrue(store.state.value.loadingMore)

            // Immediately switch to "like" tab before fav page 2 returns
            store.updateQuery(MeStreamQuery(userId = 10L, tab = "like"))
            runCurrent()

            // "like" page 1 returns first
            likePage1Gate.complete(
                Result.success(
                    MeItemsResponse(
                        items = listOf(MemeItem(id = 200L, title = "like-1")),
                        more = false,
                    ),
                ),
            )
            advanceUntilIdle()

            // Late "fav" page 2 arrives afterwards -> must be ignored
            favPage2Gate.complete(
                Result.success(
                    MeItemsResponse(
                        items = listOf(MemeItem(id = 99L, title = "stale-fav-2")),
                        more = true,
                    ),
                ),
            )
            advanceUntilIdle()

            assertEquals(
                listOf(200L),
                store.state.value.items
                    .map { it.id },
            )
            assertEquals(1, store.state.value.page)
            assertFalse(store.state.value.hasMore)
            assertFalse(store.state.value.loadingMore)
        }

    @Test
    fun searchDebounceCoalescesRapidTypingAndClearsImmediately() =
        runTest {
            val ds =
                FakeMeStreamDataSource(
                    fetchItemsHandler = { req ->
                        Result.success(
                            MeItemsResponse(
                                items = listOf(MemeItem(id = req.query.length.toLong() + 1L, title = req.query)),
                                more = false,
                            ),
                        )
                    },
                )
            val store = MeStreamStore(scope = this, dataSource = ds, searchDebounceMs = 250L)

            store.updateQuery(MeStreamQuery(userId = 10L, tab = "fav", searchQuery = "c"), debounceSearch = true)
            advanceTimeBy(100L)
            store.updateQuery(MeStreamQuery(userId = 10L, tab = "fav", searchQuery = "ca"), debounceSearch = true)
            advanceTimeBy(100L)
            store.updateQuery(MeStreamQuery(userId = 10L, tab = "fav", searchQuery = "cat"), debounceSearch = true)
            advanceTimeBy(249L)
            runCurrent()
            assertTrue(ds.requests.isEmpty())

            advanceTimeBy(1L)
            advanceUntilIdle()
            assertEquals(listOf("cat"), ds.requests.map { it.query })
            assertEquals(
                listOf(4L),
                store.state.value.items
                    .map { it.id },
            )

            // Clearing search query refreshes immediately without waiting for debounce
            store.updateQuery(MeStreamQuery(userId = 10L, tab = "fav", searchQuery = ""), debounceSearch = true)
            runCurrent()
            assertEquals(listOf("cat", ""), ds.requests.map { it.query })
            assertFalse(store.state.value.loading)
        }

    @Test
    fun initialAndPaginationFailuresRecoverOnRetry() =
        runTest {
            var p1Attempt = 0
            var p2Attempt = 0
            val ds =
                FakeMeStreamDataSource(
                    fetchItemsHandler = { req ->
                        when (req.page) {
                            1 -> {
                                p1Attempt += 1
                                if (p1Attempt == 1) {
                                    Result.failure(IllegalStateException("网络异常，请检查连接后重试"))
                                } else {
                                    Result.success(
                                        MeItemsResponse(
                                            items = listOf(MemeItem(id = 1L), MemeItem(id = 2L)),
                                            more = true,
                                        ),
                                    )
                                }
                            }
                            2 -> {
                                p2Attempt += 1
                                if (p2Attempt == 1) {
                                    Result.failure(IllegalStateException("加载失败 (HTTP 502)"))
                                } else {
                                    Result.success(
                                        MeItemsResponse(
                                            items = listOf(MemeItem(id = 3L)),
                                            more = false,
                                        ),
                                    )
                                }
                            }
                            else -> Result.failure(IllegalStateException("Unexpected page"))
                        }
                    },
                )
            val store = MeStreamStore(scope = this, dataSource = ds)

            // Initial load fails
            store.updateQuery(MeStreamQuery(userId = 10L, tab = "fav"))
            advanceUntilIdle()
            assertEquals("网络异常，请检查连接后重试", store.state.value.error)
            assertTrue(
                store.state.value.items
                    .isEmpty(),
            )

            // Retry recovers page 1
            store.retry()
            advanceUntilIdle()
            assertNull(store.state.value.error)
            assertEquals(
                listOf(1L, 2L),
                store.state.value.items
                    .map { it.id },
            )
            assertTrue(store.state.value.hasMore)

            // loadMore fails -> preserves existing items and page=1
            store.loadMore()
            advanceUntilIdle()
            assertEquals("加载失败 (HTTP 502)", store.state.value.loadMoreError)
            assertEquals(
                listOf(1L, 2L),
                store.state.value.items
                    .map { it.id },
            )
            assertEquals(1, store.state.value.page)
            assertTrue(store.state.value.hasMore)

            // Retry loadMore succeeds
            store.loadMore()
            advanceUntilIdle()
            assertNull(store.state.value.loadMoreError)
            assertEquals(
                listOf(1L, 2L, 3L),
                store.state.value.items
                    .map { it.id },
            )
            assertEquals(2, store.state.value.page)
            assertFalse(store.state.value.hasMore)
        }

    @Test
    fun folderMutationsSurfaceErrorsAndUpdateFoldersOnSuccess() =
        runTest {
            var createFail = true
            var renameFail = true
            var deleteFail = true
            val ds =
                FakeMeStreamDataSource(
                    createFolderHandler = { name ->
                        if (createFail) {
                            Result.failure(IllegalStateException("收藏夹数量已达上限"))
                        } else {
                            Result.success(7L to listOf(FolderItem(id = 7L, name = name)))
                        }
                    },
                    renameFolderHandler = { id, name ->
                        if (renameFail) {
                            Result.failure(IllegalStateException("名称重复"))
                        } else {
                            Result.success(listOf(FolderItem(id = id, name = name)))
                        }
                    },
                    deleteFolderHandler = {
                        if (deleteFail) {
                            Result.failure(IllegalStateException("删除收藏夹失败 (HTTP 500)"))
                        } else {
                            Result.success(Unit)
                        }
                    },
                    fetchFoldersHandler = { emptyList() },
                )
            val store = MeStreamStore(scope = this, dataSource = ds)

            // Create fails -> exposes error, not stuck in progress
            assertTrue(store.createFolder("常用").isFailure)
            assertFalse(store.state.value.folderActionInProgress)
            assertEquals("收藏夹数量已达上限", store.state.value.folderActionError)

            // Create succeeds -> updates folders and clears error
            createFail = false
            assertTrue(store.createFolder("常用").isSuccess)
            assertNull(store.state.value.folderActionError)
            assertEquals(
                listOf("常用"),
                store.state.value.folders
                    .map { it.name },
            )

            // Rename fails -> exposes error
            assertTrue(store.renameFolder(7L, "新名字").isFailure)
            assertEquals("名称重复", store.state.value.folderActionError)

            // Rename succeeds
            renameFail = false
            assertTrue(store.renameFolder(7L, "新名字").isSuccess)
            assertNull(store.state.value.folderActionError)
            assertEquals(
                listOf("新名字"),
                store.state.value.folders
                    .map { it.name },
            )

            // Delete fails -> exposes error
            assertTrue(store.deleteFolder(7L).isFailure)
            assertEquals("删除收藏夹失败 (HTTP 500)", store.state.value.folderActionError)

            // Delete succeeds
            deleteFail = false
            assertTrue(store.deleteFolder(7L).isSuccess)
            assertNull(store.state.value.folderActionError)
            assertTrue(
                store.state.value.folders
                    .isEmpty(),
            )
        }
}
