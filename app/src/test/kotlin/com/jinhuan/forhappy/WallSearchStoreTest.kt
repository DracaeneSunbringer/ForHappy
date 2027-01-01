package com.jinhuan.forhappy

import com.jinhuan.forhappy.core.model.AuthorOption
import com.jinhuan.forhappy.core.model.MemeItem
import com.jinhuan.forhappy.core.model.MemesPageResponse
import com.jinhuan.forhappy.ui.wall.WallSearchDataSource
import com.jinhuan.forhappy.ui.wall.WallSearchStore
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
class WallSearchStoreTest {
    private class FakeWallSearchDataSource(
        var searchPostsHandler: suspend (String, String?) -> Result<MemesPageResponse> = { _, _ ->
            Result.success(MemesPageResponse())
        },
        var searchAuthorsHandler: suspend (String, String?) -> Result<List<AuthorOption>> = { _, _ ->
            Result.success(emptyList())
        },
    ) : WallSearchDataSource {
        val postQueries = mutableListOf<String>()
        val authorQueries = mutableListOf<String>()

        override suspend fun searchPosts(
            query: String,
            nsfwModeParam: String?,
        ): Result<MemesPageResponse> {
            postQueries += query
            return searchPostsHandler(query, nsfwModeParam)
        }

        override suspend fun searchAuthors(
            query: String,
            nsfwModeParam: String?,
        ): Result<List<AuthorOption>> {
            authorQueries += query
            return searchAuthorsHandler(query, nsfwModeParam)
        }
    }

    @Test
    fun postsSearchDebouncesCancelsStaleRequestAndDropsLateResponse() =
        runTest {
            val staleGate = CompletableDeferred<Result<MemesPageResponse>>()
            val freshGate = CompletableDeferred<Result<MemesPageResponse>>()
            val ds =
                FakeWallSearchDataSource(
                    searchPostsHandler = { q, _ ->
                        if (q == "old") staleGate.await() else freshGate.await()
                    },
                )
            val store = WallSearchStore(scope = this, dataSource = ds, postsDebounceMs = 260L)

            // Fire "old" and let debounce elapse so network request is in-flight
            store.onQueryOrSegmentChanged(segment = "posts", query = "old", nsfwModeParam = null)
            advanceTimeBy(260L)
            runCurrent()
            assertEquals(listOf("old"), ds.postQueries)

            // Rapidly type "ne" then "new" -> only "new" should fire after debounce
            store.onQueryOrSegmentChanged(segment = "posts", query = "ne", nsfwModeParam = null)
            advanceTimeBy(100L)
            store.onQueryOrSegmentChanged(segment = "posts", query = "new", nsfwModeParam = null)
            advanceTimeBy(260L)
            runCurrent()
            assertEquals(listOf("old", "new"), ds.postQueries)

            // Fresh response arrives first
            freshGate.complete(
                Result.success(
                    MemesPageResponse(items = listOf(MemeItem(id = 2L, title = "fresh"))),
                ),
            )
            advanceUntilIdle()

            // Stale response arrives later -> must be dropped
            staleGate.complete(
                Result.success(
                    MemesPageResponse(items = listOf(MemeItem(id = 1L, title = "stale"))),
                ),
            )
            advanceUntilIdle()

            assertEquals(
                listOf(2L),
                store.state.value.posts
                    .map { it.id },
            )
            assertNull(store.state.value.postsError)
            assertFalse(store.state.value.loadingPosts)
        }

    @Test
    fun postsAndAuthorsFailuresRecoverOnRetry() =
        runTest {
            var postAttempt = 0
            var authorAttempt = 0
            val ds =
                FakeWallSearchDataSource(
                    searchPostsHandler = { _, _ ->
                        postAttempt += 1
                        if (postAttempt == 1) {
                            Result.failure(IllegalStateException("网络异常，请检查连接后重试"))
                        } else {
                            Result.success(MemesPageResponse(items = listOf(MemeItem(id = 42L, title = "ok"))))
                        }
                    },
                    searchAuthorsHandler = { _, _ ->
                        authorAttempt += 1
                        if (authorAttempt == 1) {
                            Result.failure(IllegalStateException("加载发图人失败 (HTTP 503)"))
                        } else {
                            Result.success(listOf(AuthorOption(username = "alice", name = "Alice", posts = 9)))
                        }
                    },
                )
            val store = WallSearchStore(scope = this, dataSource = ds)

            // Posts search fails -> shows error
            store.onQueryOrSegmentChanged(segment = "posts", query = "meme", nsfwModeParam = null)
            advanceUntilIdle()
            assertEquals("网络异常，请检查连接后重试", store.state.value.postsError)
            assertTrue(
                store.state.value.posts
                    .isEmpty(),
            )

            // Retry posts immediately without debounce -> recovers
            store.retryPosts()
            runCurrent()
            assertNull(store.state.value.postsError)
            assertEquals(
                listOf(42L),
                store.state.value.posts
                    .map { it.id },
            )

            // Authors search fails -> shows error
            store.onQueryOrSegmentChanged(segment = "authors", query = "ali", nsfwModeParam = null)
            advanceUntilIdle()
            assertEquals("加载发图人失败 (HTTP 503)", store.state.value.authorsError)
            assertTrue(
                store.state.value.authors
                    .isEmpty(),
            )

            // Retry authors immediately -> recovers
            store.retryAuthors()
            runCurrent()
            assertNull(store.state.value.authorsError)
            assertEquals(
                listOf("alice"),
                store.state.value.authors
                    .map { it.username },
            )
        }

    @Test
    fun blankPostsQueryClearsResultsAndEmptyAuthorsIsDistinguishedFromError() =
        runTest {
            val ds =
                FakeWallSearchDataSource(
                    searchAuthorsHandler = { _, _ -> Result.success(emptyList()) },
                )
            val store = WallSearchStore(scope = this, dataSource = ds)

            store.onQueryOrSegmentChanged(segment = "posts", query = "   ", nsfwModeParam = null)
            advanceUntilIdle()
            assertTrue(ds.postQueries.isEmpty())
            assertTrue(
                store.state.value.posts
                    .isEmpty(),
            )
            assertNull(store.state.value.postsError)
            assertFalse(store.state.value.loadingPosts)

            store.onQueryOrSegmentChanged(segment = "authors", query = "nobody", nsfwModeParam = null)
            advanceUntilIdle()
            assertTrue(store.state.value.authorsLoadedOnce)
            assertNull(store.state.value.authorsError)
            assertTrue(
                store.state.value.authors
                    .isEmpty(),
            )
            assertFalse(store.state.value.loadingAuthors)
        }
}
