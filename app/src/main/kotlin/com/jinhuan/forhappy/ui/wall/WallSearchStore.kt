package com.jinhuan.forhappy.ui.wall

import com.jinhuan.forhappy.core.model.AuthorOption
import com.jinhuan.forhappy.core.model.MemeItem
import com.jinhuan.forhappy.core.model.MemesPageResponse
import com.jinhuan.forhappy.core.network.api.ForHappyApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WallSearchUiState(
    val posts: List<MemeItem> = emptyList(),
    val loadingPosts: Boolean = false,
    val postsError: String? = null,
    val postsLoadedOnce: Boolean = false,
    val authors: List<AuthorOption> = emptyList(),
    val loadingAuthors: Boolean = false,
    val authorsError: String? = null,
    val authorsLoadedOnce: Boolean = false,
)

interface WallSearchDataSource {
    suspend fun searchPosts(
        query: String,
        nsfwModeParam: String?,
    ): Result<MemesPageResponse>

    suspend fun searchAuthors(
        query: String,
        nsfwModeParam: String?,
    ): Result<List<AuthorOption>>
}

class ApiWallSearchDataSource(
    private val api: ForHappyApiClient,
) : WallSearchDataSource {
    override suspend fun searchPosts(
        query: String,
        nsfwModeParam: String?,
    ): Result<MemesPageResponse> =
        api.fetchMemesPageResult(
            limit = 30,
            query = query,
            nsfwModeParam = nsfwModeParam,
        )

    override suspend fun searchAuthors(
        query: String,
        nsfwModeParam: String?,
    ): Result<List<AuthorOption>> =
        api.fetchAuthorsResult(
            query = query,
            nsfwModeParam = nsfwModeParam,
        )
}

class WallSearchStore(
    private val scope: CoroutineScope,
    private val dataSource: WallSearchDataSource,
    private val postsDebounceMs: Long = 260L,
    private val authorsDebounceMs: Long = 200L,
) {
    private val _state = MutableStateFlow(WallSearchUiState())
    val state: StateFlow<WallSearchUiState> = _state.asStateFlow()

    private var postsJob: Job? = null
    private var authorsJob: Job? = null
    private var postsGeneration: Long = 0L
    private var authorsGeneration: Long = 0L
    private var lastPostsQuery: String = ""
    private var lastPostsNsfw: String? = null
    private var lastAuthorsQuery: String = ""
    private var lastAuthorsNsfw: String? = null

    fun onQueryOrSegmentChanged(
        segment: String,
        query: String,
        nsfwModeParam: String?,
        debounce: Boolean = true,
    ) {
        val clean = query.trim()
        when (segment) {
            "posts" -> {
                postsJob?.cancel()
                val generation = ++postsGeneration
                lastPostsQuery = clean
                lastPostsNsfw = nsfwModeParam

                if (clean.isBlank()) {
                    _state.update {
                        it.copy(
                            posts = emptyList(),
                            loadingPosts = false,
                            postsError = null,
                            postsLoadedOnce = false,
                        )
                    }
                    return
                }

                _state.update { it.copy(loadingPosts = true, postsError = null) }
                postsJob =
                    scope.launch {
                        if (debounce && postsDebounceMs > 0L) {
                            delay(postsDebounceMs)
                        }
                        if (generation != postsGeneration) return@launch

                        val res = dataSource.searchPosts(clean, nsfwModeParam)
                        if (generation != postsGeneration) return@launch

                        res.fold(
                            onSuccess = { page ->
                                _state.update { cur ->
                                    cur.copy(
                                        posts = page.items,
                                        loadingPosts = false,
                                        postsError = null,
                                        postsLoadedOnce = true,
                                    )
                                }
                            },
                            onFailure = { err ->
                                val errMsg = err.message?.takeIf { it.isNotBlank() } ?: "搜索帖子失败，请重试"
                                _state.update { cur ->
                                    cur.copy(
                                        posts = emptyList(),
                                        loadingPosts = false,
                                        postsError = errMsg,
                                        postsLoadedOnce = true,
                                    )
                                }
                            },
                        )
                    }
            }

            "authors" -> {
                authorsJob?.cancel()
                val generation = ++authorsGeneration
                lastAuthorsQuery = clean
                lastAuthorsNsfw = nsfwModeParam

                _state.update { it.copy(loadingAuthors = true, authorsError = null) }
                authorsJob =
                    scope.launch {
                        if (debounce && authorsDebounceMs > 0L) {
                            delay(authorsDebounceMs)
                        }
                        if (generation != authorsGeneration) return@launch

                        val res = dataSource.searchAuthors(clean, nsfwModeParam)
                        if (generation != authorsGeneration) return@launch

                        res.fold(
                            onSuccess = { authors ->
                                _state.update { cur ->
                                    cur.copy(
                                        authors = authors,
                                        loadingAuthors = false,
                                        authorsError = null,
                                        authorsLoadedOnce = true,
                                    )
                                }
                            },
                            onFailure = { err ->
                                val errMsg = err.message?.takeIf { it.isNotBlank() } ?: "加载发图人失败，请重试"
                                _state.update { cur ->
                                    cur.copy(
                                        authors = emptyList(),
                                        loadingAuthors = false,
                                        authorsError = errMsg,
                                        authorsLoadedOnce = true,
                                    )
                                }
                            },
                        )
                    }
            }

            else -> {
                if (postsJob?.isActive == true) {
                    postsJob?.cancel()
                    postsGeneration++
                    _state.update { it.copy(loadingPosts = false) }
                }
                if (authorsJob?.isActive == true) {
                    authorsJob?.cancel()
                    authorsGeneration++
                    _state.update { it.copy(loadingAuthors = false) }
                }
            }
        }
    }

    fun retryPosts() {
        onQueryOrSegmentChanged(
            segment = "posts",
            query = lastPostsQuery,
            nsfwModeParam = lastPostsNsfw,
            debounce = false,
        )
    }

    fun retryAuthors() {
        onQueryOrSegmentChanged(
            segment = "authors",
            query = lastAuthorsQuery,
            nsfwModeParam = lastAuthorsNsfw,
            debounce = false,
        )
    }

    fun cancelAll() {
        postsJob?.cancel()
        authorsJob?.cancel()
    }
}
