package com.jinhuan.forhappy.ui.me

import com.jinhuan.forhappy.core.model.FolderItem
import com.jinhuan.forhappy.core.model.MeItemsResponse
import com.jinhuan.forhappy.core.model.MemeItem
import com.jinhuan.forhappy.core.network.api.ForHappyApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MeStreamQuery(
    val userId: Long?,
    val tab: String = "fav",
    val folderId: Long? = null,
    val sort: String = "new",
    val searchQuery: String = "",
)

data class MeItemsRequest(
    val tab: String,
    val page: Int,
    val query: String,
    val sort: String,
    val folderId: Long?,
)

data class MeStreamUiState(
    val items: List<MemeItem> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val loadMoreError: String? = null,
    val folders: List<FolderItem> = emptyList(),
    val folderActionInProgress: Boolean = false,
    val folderActionError: String? = null,
)

interface MeStreamDataSource {
    suspend fun fetchMeItems(request: MeItemsRequest): Result<MeItemsResponse>

    suspend fun fetchFolders(): List<FolderItem>

    suspend fun createFolder(name: String): Result<Pair<Long?, List<FolderItem>>>

    suspend fun renameFolder(
        folderId: Long,
        newName: String,
    ): Result<List<FolderItem>?>

    suspend fun deleteFolder(folderId: Long): Result<Unit>
}

class ApiMeStreamDataSource(
    private val api: ForHappyApiClient,
) : MeStreamDataSource {
    override suspend fun fetchMeItems(request: MeItemsRequest): Result<MeItemsResponse> =
        api.fetchMeItemsResult(
            tab = request.tab,
            page = request.page,
            query = request.query,
            sort = request.sort,
            folderId = request.folderId,
        )

    override suspend fun fetchFolders(): List<FolderItem> = api.fetchFolders()

    override suspend fun createFolder(name: String): Result<Pair<Long?, List<FolderItem>>> = api.createFolderResult(name)

    override suspend fun renameFolder(
        folderId: Long,
        newName: String,
    ): Result<List<FolderItem>?> = api.renameFolderResult(folderId = folderId, newName = newName)

    override suspend fun deleteFolder(folderId: Long): Result<Unit> = api.deleteFolderResult(folderId)
}

class MeStreamStore(
    private val scope: CoroutineScope,
    private val dataSource: MeStreamDataSource,
    private val searchDebounceMs: Long = 250L,
) {
    private val _state = MutableStateFlow(MeStreamUiState())
    val state: StateFlow<MeStreamUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var requestGeneration: Long = 0L
    private var activeQuery: MeStreamQuery = MeStreamQuery(userId = null)

    fun updateQuery(
        query: MeStreamQuery,
        debounceSearch: Boolean = false,
    ) {
        loadJob?.cancel()
        loadMoreJob?.cancel()
        val generation = ++requestGeneration
        activeQuery = query

        if (query.userId == null) {
            _state.update {
                it.copy(
                    items = emptyList(),
                    page = 1,
                    hasMore = false,
                    loading = false,
                    loadingMore = false,
                    error = null,
                    loadMoreError = null,
                    folders = emptyList(),
                    folderActionInProgress = false,
                    folderActionError = null,
                )
            }
            return
        }

        val effectiveDelay = if (debounceSearch && query.searchQuery.isNotBlank()) searchDebounceMs else 0L
        _state.update { cur ->
            cur.copy(
                loading = true,
                loadingMore = false,
                error = null,
                loadMoreError = null,
            )
        }

        loadJob =
            scope.launch {
                if (effectiveDelay > 0L) {
                    delay(effectiveDelay)
                }
                if (generation != requestGeneration) return@launch

                val res =
                    dataSource.fetchMeItems(
                        MeItemsRequest(
                            tab = query.tab,
                            page = 1,
                            query = query.searchQuery,
                            sort = query.sort,
                            folderId = if (query.tab == "fav") query.folderId else null,
                        ),
                    )
                if (generation != requestGeneration) return@launch

                res.fold(
                    onSuccess = { resp ->
                        _state.update { cur ->
                            cur.copy(
                                items = resp.items,
                                page = 1,
                                hasMore = resp.more,
                                loading = false,
                                loadingMore = false,
                                error = null,
                                loadMoreError = null,
                            )
                        }
                    },
                    onFailure = { err ->
                        val errMsg = err.message?.takeIf { it.isNotBlank() } ?: "加载失败，请重试"
                        _state.update { cur ->
                            cur.copy(
                                items = emptyList(),
                                page = 1,
                                hasMore = false,
                                loading = false,
                                loadingMore = false,
                                error = errMsg,
                                loadMoreError = null,
                            )
                        }
                    },
                )
            }
    }

    fun retry() {
        updateQuery(activeQuery, debounceSearch = false)
    }

    fun loadMore() {
        val snapshot = _state.value
        if (activeQuery.userId == null || snapshot.loading || snapshot.loadingMore || !snapshot.hasMore) return
        if (loadMoreJob?.isActive == true) return

        val generation = requestGeneration
        val query = activeQuery
        val nextPage = snapshot.page + 1

        _state.update { it.copy(loadingMore = true, loadMoreError = null) }

        loadMoreJob =
            scope.launch {
                val res =
                    dataSource.fetchMeItems(
                        MeItemsRequest(
                            tab = query.tab,
                            page = nextPage,
                            query = query.searchQuery,
                            sort = query.sort,
                            folderId = if (query.tab == "fav") query.folderId else null,
                        ),
                    )
                if (generation != requestGeneration) return@launch

                res.fold(
                    onSuccess = { resp ->
                        _state.update { cur ->
                            cur.copy(
                                items = (cur.items + resp.items).distinctBy { it.id },
                                page = nextPage,
                                hasMore = resp.more,
                                loadingMore = false,
                                loadMoreError = null,
                            )
                        }
                    },
                    onFailure = { err ->
                        val errMsg = err.message?.takeIf { it.isNotBlank() } ?: "加载更多失败，请重试"
                        _state.update { cur ->
                            cur.copy(
                                loadingMore = false,
                                loadMoreError = errMsg,
                            )
                        }
                    },
                )
            }
    }

    fun setFolders(folders: List<FolderItem>) {
        _state.update { it.copy(folders = folders) }
    }

    fun clearFolderActionError() {
        _state.update { it.copy(folderActionError = null) }
    }

    suspend fun createFolder(name: String): Result<List<FolderItem>> {
        if (_state.value.folderActionInProgress) {
            return Result.failure(IllegalStateException("操作进行中，请稍候"))
        }
        _state.update { it.copy(folderActionInProgress = true, folderActionError = null) }
        return try {
            dataSource.createFolder(name).fold(
                onSuccess = { (_, list) ->
                    val refreshed = list.ifEmpty { dataSource.fetchFolders() }
                    _state.update { it.copy(folders = refreshed, folderActionError = null) }
                    Result.success(refreshed)
                },
                onFailure = { err ->
                    val errMsg = err.message?.takeIf { it.isNotBlank() } ?: "创建收藏夹失败"
                    _state.update { it.copy(folderActionError = errMsg) }
                    Result.failure(err)
                },
            )
        } finally {
            _state.update { it.copy(folderActionInProgress = false) }
        }
    }

    suspend fun renameFolder(
        folderId: Long,
        newName: String,
    ): Result<List<FolderItem>> {
        if (_state.value.folderActionInProgress) {
            return Result.failure(IllegalStateException("操作进行中，请稍候"))
        }
        _state.update { it.copy(folderActionInProgress = true, folderActionError = null) }
        return try {
            dataSource.renameFolder(folderId, newName).fold(
                onSuccess = { updated ->
                    val refreshed = updated ?: dataSource.fetchFolders()
                    _state.update { it.copy(folders = refreshed, folderActionError = null) }
                    Result.success(refreshed)
                },
                onFailure = { err ->
                    val errMsg = err.message?.takeIf { it.isNotBlank() } ?: "重命名收藏夹失败"
                    _state.update { it.copy(folderActionError = errMsg) }
                    Result.failure(err)
                },
            )
        } finally {
            _state.update { it.copy(folderActionInProgress = false) }
        }
    }

    suspend fun deleteFolder(folderId: Long): Result<List<FolderItem>> {
        if (_state.value.folderActionInProgress) {
            return Result.failure(IllegalStateException("操作进行中，请稍候"))
        }
        _state.update { it.copy(folderActionInProgress = true, folderActionError = null) }
        return try {
            dataSource.deleteFolder(folderId).fold(
                onSuccess = {
                    val refreshed = dataSource.fetchFolders()
                    _state.update { it.copy(folders = refreshed, folderActionError = null) }
                    Result.success(refreshed)
                },
                onFailure = { err ->
                    val errMsg = err.message?.takeIf { it.isNotBlank() } ?: "删除收藏夹失败"
                    _state.update { it.copy(folderActionError = errMsg) }
                    Result.failure(err)
                },
            )
        } finally {
            _state.update { it.copy(folderActionInProgress = false) }
        }
    }

    fun cancelAll() {
        loadJob?.cancel()
        loadMoreJob?.cancel()
    }
}
