package com.jinhuan.forhappy.ui.navigation

import com.jinhuan.forhappy.core.chat.ChatSessionController
import com.jinhuan.forhappy.core.model.ChatOpenSessionRequest
import com.jinhuan.forhappy.core.model.DynamicModule
import com.jinhuan.forhappy.core.model.MeUser
import com.jinhuan.forhappy.core.model.RustNetStatus
import com.jinhuan.forhappy.core.model.SiteNotice
import com.jinhuan.forhappy.core.model.TodayStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

internal data class ShellNetworkBannerState(
    val running: Boolean = false,
    val hasError: Boolean = false,
) {
    fun shouldShow(startupGraceElapsed: Boolean): Boolean = (!running && startupGraceElapsed) || hasError

    val isFailure: Boolean
        get() = !running && hasError
}

internal fun RustNetStatus.toShellNetworkBannerState(): ShellNetworkBannerState =
    ShellNetworkBannerState(
        running = running,
        hasError = !lastError.isNullOrBlank(),
    )

internal fun Flow<RustNetStatus>.toShellNetworkBannerState(): Flow<ShellNetworkBannerState> = map { it.toShellNetworkBannerState() }.distinctUntilChanged()

internal data class ShellChatUnreadBadgeState(
    val totalUnreadCount: Int = 0,
    val hasUnreadMention: Boolean = false,
)

internal fun ChatSessionController.ChatUiState.toUnreadBadgeState(): ShellChatUnreadBadgeState =
    ShellChatUnreadBadgeState(
        totalUnreadCount = totalUnreadCount,
        hasUnreadMention = hasUnreadMention,
    )

internal fun Flow<ChatSessionController.ChatUiState>.toUnreadBadgeState(): Flow<ShellChatUnreadBadgeState> = map { it.toUnreadBadgeState() }.distinctUntilChanged()

internal data class MessagesTabClickResolution(
    val request: ChatOpenSessionRequest,
    val nextUnreadCycleCursor: Int,
)

internal fun resolveMessagesTabClickRequest(
    chatState: ChatSessionController.ChatUiState,
    unreadCycleCursor: Int,
    requestIdProvider: () -> Long = { System.nanoTime() },
): MessagesTabClickResolution {
    val unreadTargets =
        buildList {
            chatState.groups
                .filter { g ->
                    (if (g.muted) g.atMe else g.unread) > 0
                }.forEach { g ->
                    add(ChatOpenSessionRequest(mode = "group", groupId = g.id))
                }
            if (chatState.dmEnabled) {
                chatState.dmThreads
                    .filter { t ->
                        !t.muted && t.id !in chatState.mutedDmIds && t.unread > 0
                    }.forEach { t ->
                        add(ChatOpenSessionRequest(mode = "dm", dmThreadId = t.id))
                    }
            }
        }
    return if (unreadTargets.isNotEmpty()) {
        val idx = unreadCycleCursor % unreadTargets.size
        MessagesTabClickResolution(
            request = unreadTargets[idx].copy(requestId = requestIdProvider()),
            nextUnreadCycleCursor = unreadCycleCursor + 1,
        )
    } else if (chatState.shouldBypassSessionList()) {
        val joined = chatState.groups.filter { it.joined }
        val targetGroupId =
            if (joined.size >= 2) {
                val curIdx = joined.indexOfFirst { it.id == chatState.activeGroupId }
                val nextIdx = if (curIdx >= 0) (curIdx + 1) % joined.size else 0
                joined[nextIdx].id
            } else {
                joined.firstOrNull()?.id ?: chatState.activeGroupId
            }
        MessagesTabClickResolution(
            request =
                ChatOpenSessionRequest(
                    mode = "group",
                    groupId = targetGroupId,
                    requestId = requestIdProvider(),
                ),
            nextUnreadCycleCursor = unreadCycleCursor,
        )
    } else {
        MessagesTabClickResolution(
            request = ChatOpenSessionRequest(mode = "list"),
            nextUnreadCycleCursor = unreadCycleCursor,
        )
    }
}

/**
 * Coordinates single-flight session bootstrap and two-stage parallel fan-out:
 * 1. Public stage: `fetchMe`, `scanDynamicTopbarModules` (+ pinned hub resolution), and `fetchNotices`
 *    execute concurrently alongside fire-and-forget `fetchCommunitySkinsCatalog`.
 * 2. Authenticated stage: as soon as `fetchMe` resolves non-null (without waiting for slower public
 *    calls), `recordSiteVisit`, `refreshGroups`, `refreshNotifs`, and `fetchTodayStats` execute
 *    concurrently under a `supervisorScope` so one failure never cancels peers.
 */
internal class SessionBootstrapCoordinator(
    private val scope: CoroutineScope,
    private val hasSessionCookie: () -> Boolean,
    private val fetchCommunitySkinsCatalog: suspend () -> Unit,
    private val fetchMe: suspend () -> MeUser?,
    private val scanDynamicTopbarModules: suspend () -> List<DynamicModule>,
    private val loadPinnedHubIds: suspend (List<DynamicModule>) -> List<String>,
    private val fetchNotices: suspend () -> List<SiteNotice>,
    private val recordSiteVisit: suspend () -> Unit,
    private val refreshGroups: suspend () -> Unit,
    private val refreshNotifs: suspend (Long) -> Unit,
    private val fetchTodayStats: suspend () -> TodayStats?,
    private val onUserLoaded: (MeUser?) -> Unit,
    private val onModulesLoaded: (List<DynamicModule>) -> Unit,
    private val onPinnedHubIdsLoaded: (List<String>) -> Unit,
    private val onNoticesLoaded: (List<SiteNotice>) -> Unit,
    private val onTodayStatsLoaded: (TodayStats?) -> Unit,
    private val onLoggedOutStateReset: () -> Unit,
) {
    private var activeJob: Job? = null
    private var hasCompleted: Boolean = false
    private var resolvedAuthenticatedUser: Boolean = false
    private var networkReadyRetryPending: Boolean = false
    private var networkReadyRetried: Boolean = false

    fun bootstrap(force: Boolean = false): Job? {
        if (force) {
            activeJob?.cancel()
            activeJob = null
            networkReadyRetryPending = false
            networkReadyRetried = false
            return launchBootstrapJob()
        }
        val running = activeJob
        if (running != null && running.isActive) {
            return running
        }
        if (hasCompleted) {
            return null
        }
        return launchBootstrapJob()
    }

    fun onNetworkReady(): Job? {
        if (resolvedAuthenticatedUser || !hasSessionCookie()) {
            return null
        }
        val running = activeJob
        if (running != null && running.isActive) {
            if (!networkReadyRetried) {
                networkReadyRetryPending = true
            }
            return running
        }
        if (hasCompleted && !networkReadyRetried) {
            networkReadyRetried = true
            return launchBootstrapJob()
        }
        if (!hasCompleted) {
            return launchBootstrapJob()
        }
        return null
    }

    private fun launchBootstrapJob(): Job {
        lateinit var launched: Job
        launched =
            scope.launch {
                // Keep community skins catalog asynchronous without blocking bootstrap completion.
                scope.launch { runCatching { fetchCommunitySkinsCatalog() } }

                var resolvedUser: MeUser? = null
                supervisorScope {
                    launch {
                        runCatching { scanDynamicTopbarModules() }.onSuccess { scanned ->
                            onModulesLoaded(scanned)
                            runCatching { loadPinnedHubIds(scanned) }.onSuccess { pinned ->
                                onPinnedHubIdsLoaded(pinned)
                            }
                        }
                    }
                    launch {
                        runCatching { fetchNotices() }.onSuccess { notices ->
                            onNoticesLoaded(notices)
                        }
                    }

                    resolvedUser = runCatching { fetchMe() }.getOrNull()
                    onUserLoaded(resolvedUser)

                    val user = resolvedUser
                    if (user != null) {
                        supervisorScope {
                            launch { runCatching { recordSiteVisit() } }
                            launch { runCatching { refreshGroups() } }
                            launch { runCatching { refreshNotifs(user.id) } }
                            launch {
                                runCatching { fetchTodayStats() }.onSuccess { stats ->
                                    onTodayStatsLoaded(stats)
                                }
                            }
                        }
                    } else {
                        onLoggedOutStateReset()
                    }
                }

                if (activeJob === launched) {
                    hasCompleted = true
                    resolvedAuthenticatedUser = resolvedUser != null
                    activeJob = null
                    val shouldRetryOnNetworkReady =
                        networkReadyRetryPending &&
                            !resolvedAuthenticatedUser &&
                            !networkReadyRetried &&
                            hasSessionCookie()
                    networkReadyRetryPending = false
                    if (shouldRetryOnNetworkReady) {
                        networkReadyRetried = true
                        launchBootstrapJob()
                    }
                }
            }
        launched.invokeOnCompletion { cause ->
            if (cause is CancellationException && activeJob === launched) {
                activeJob = null
            }
        }
        activeJob = launched
        return launched
    }
}
