package com.jinhuan.forhappy

import com.jinhuan.forhappy.core.chat.ChatSessionController
import com.jinhuan.forhappy.core.model.ChatGroup
import com.jinhuan.forhappy.core.model.ChatMessage
import com.jinhuan.forhappy.core.model.ChatMessagesResponse
import com.jinhuan.forhappy.core.model.DmThread
import com.jinhuan.forhappy.core.model.DynamicModule
import com.jinhuan.forhappy.core.model.MeUser
import com.jinhuan.forhappy.core.model.RustNetStatus
import com.jinhuan.forhappy.core.model.SiteNotice
import com.jinhuan.forhappy.core.model.TodayStats
import com.jinhuan.forhappy.ui.navigation.SessionBootstrapCoordinator
import com.jinhuan.forhappy.ui.navigation.ShellChatUnreadBadgeState
import com.jinhuan.forhappy.ui.navigation.ShellNetworkBannerState
import com.jinhuan.forhappy.ui.navigation.resolveMessagesTabClickRequest
import com.jinhuan.forhappy.ui.navigation.toShellNetworkBannerState
import com.jinhuan.forhappy.ui.navigation.toUnreadBadgeState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ShellBootstrapAndIdleRecompositionTest {
    @Test
    fun authenticatedColdStartRunsSingleFlightAndTwoStageParallelFanOut() =
        runTest {
            val requestDelayMs = 100L
            var skinsCalls = 0
            var fetchMeCalls = 0
            var scanModulesCalls = 0
            var fetchNoticesCalls = 0
            var recordVisitCalls = 0
            var fetchGroupsCalls = 0
            var fetchDmCalls = 0
            var refreshNotifsCalls = 0
            var fetchTodayStatsCalls = 0

            var loadedUser: MeUser? = null
            var loadedModules: List<DynamicModule> = emptyList()
            var loadedPinned: List<String> = emptyList()
            var loadedNotices: List<SiteNotice> = emptyList()
            var loadedStats: TodayStats? = null

            val chatController =
                ChatSessionController(
                    fetchGroupsFn = {
                        fetchGroupsCalls++
                        delay(requestDelayMs)
                        listOf(ChatGroup(id = 1L, name = "大厅", joined = true))
                    },
                    fetchMessagesFn = { _, _, _, _ -> ChatMessagesResponse() },
                    sendMessageFn = { _, _, _, _ -> Result.success(null) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> true },
                    editMessageFn = { _, _ -> true },
                    deleteMessageFn = { _ -> true },
                    fetchDmThreadsFn = {
                        fetchDmCalls++
                        delay(requestDelayMs)
                        listOf(DmThread(id = 10L, unread = 2))
                    },
                )

            val coordinator =
                SessionBootstrapCoordinator(
                    scope = this,
                    hasSessionCookie = { true },
                    fetchCommunitySkinsCatalog = {
                        skinsCalls++
                        delay(requestDelayMs)
                    },
                    fetchMe = {
                        fetchMeCalls++
                        delay(requestDelayMs)
                        MeUser(id = 42L, username = "alice")
                    },
                    scanDynamicTopbarModules = {
                        scanModulesCalls++
                        delay(requestDelayMs)
                        listOf(DynamicModule(id = "moyu", label = "摸鱼", route = "/moyu"))
                    },
                    loadPinnedHubIds = { listOf("moyu") },
                    fetchNotices = {
                        fetchNoticesCalls++
                        delay(requestDelayMs)
                        listOf(SiteNotice(id = 1L, body = "欢迎"))
                    },
                    recordSiteVisit = {
                        recordVisitCalls++
                        delay(requestDelayMs)
                    },
                    refreshGroups = { chatController.refreshGroups() },
                    refreshNotifs = {
                        refreshNotifsCalls++
                        delay(requestDelayMs)
                    },
                    fetchTodayStats = {
                        fetchTodayStatsCalls++
                        delay(requestDelayMs)
                        TodayStats(seen = 12, newSeen = 5)
                    },
                    onUserLoaded = { loadedUser = it },
                    onModulesLoaded = { loadedModules = it },
                    onPinnedHubIdsLoaded = { loadedPinned = it },
                    onNoticesLoaded = { loadedNotices = it },
                    onTodayStatsLoaded = { loadedStats = it },
                    onLoggedOutStateReset = {},
                )

            val startTime = currentTime
            val firstJob = coordinator.bootstrap(force = false)
            assertNotNull(firstJob)

            // Simulate duplicate cold-start trigger and Rust network readiness arriving while in-flight.
            coordinator.bootstrap(force = false)
            coordinator.onNetworkReady()

            advanceTimeBy(requestDelayMs)
            runCurrent()
            // Public stage finishes in 1 * D (not 3 * D).
            assertEquals(42L, loadedUser?.id)
            assertEquals(1, loadedModules.size)
            assertEquals(listOf("moyu"), loadedPinned)
            assertEquals(1, loadedNotices.size)

            firstJob!!.join()
            val elapsedMs = currentTime - startTime

            // Network-ready firing again after completion must not start a second run.
            coordinator.onNetworkReady()
            advanceUntilIdle()

            // Total wall time is 2 * D (1 * D public + 1 * D auth fan-out including groups+DMs), not 8 * D.
            assertEquals(2 * requestDelayMs, elapsedMs)
            assertEquals(1, skinsCalls)
            assertEquals(1, fetchMeCalls)
            assertEquals(1, scanModulesCalls)
            assertEquals(1, fetchNoticesCalls)
            assertEquals(1, recordVisitCalls)
            assertEquals(1, fetchGroupsCalls)
            assertEquals(1, fetchDmCalls)
            assertEquals(1, refreshNotifsCalls)
            assertEquals(1, fetchTodayStatsCalls)
            assertEquals(12, loadedStats?.seen)
            assertEquals(1, chatController.uiState.value.groups.size)
            assertEquals(1, chatController.uiState.value.dmThreads.size)
        }

    @Test
    fun preNetworkFailureTriggersSingleCleanRetryOnNetworkReady() =
        runTest {
            var networkReady = false
            var fetchMeCalls = 0
            var recordVisitCalls = 0
            var resetCalls = 0
            var loadedUser: MeUser? = null

            val coordinator =
                SessionBootstrapCoordinator(
                    scope = this,
                    hasSessionCookie = { true },
                    fetchCommunitySkinsCatalog = {},
                    fetchMe = {
                        fetchMeCalls++
                        if (networkReady) MeUser(id = 7L, username = "bob") else null
                    },
                    scanDynamicTopbarModules = { emptyList() },
                    loadPinnedHubIds = { emptyList() },
                    fetchNotices = { emptyList() },
                    recordSiteVisit = { recordVisitCalls++ },
                    refreshGroups = {},
                    refreshNotifs = {},
                    fetchTodayStats = { TodayStats(seen = 3) },
                    onUserLoaded = { loadedUser = it },
                    onModulesLoaded = {},
                    onPinnedHubIdsLoaded = {},
                    onNoticesLoaded = {},
                    onTodayStatsLoaded = {},
                    onLoggedOutStateReset = { resetCalls++ },
                )

            // First attempt runs before network is ready and fails to resolve user.
            coordinator.bootstrap(force = false)?.join()
            assertNull(loadedUser)
            assertEquals(1, fetchMeCalls)
            assertEquals(0, recordVisitCalls)
            assertEquals(1, resetCalls)

            // Network becomes ready: triggers exactly one clean retry.
            networkReady = true
            coordinator.onNetworkReady()?.join()
            assertEquals(7L, loadedUser?.id)
            assertEquals(2, fetchMeCalls)
            assertEquals(1, recordVisitCalls)

            // Subsequent network-ready notifications are ignored.
            coordinator.onNetworkReady()
            advanceUntilIdle()
            assertEquals(2, fetchMeCalls)
            assertEquals(1, recordVisitCalls)
        }

    @Test
    fun forceBootstrapBypassesGuardAndUnauthenticatedSkipsAuthEndpoints() =
        runTest {
            var loggedIn = false
            var fetchMeCalls = 0
            var recordVisitCalls = 0
            var refreshGroupsCalls = 0
            var refreshNotifsCalls = 0
            var fetchTodayStatsCalls = 0
            var resetCalls = 0

            val coordinator =
                SessionBootstrapCoordinator(
                    scope = this,
                    hasSessionCookie = { loggedIn },
                    fetchCommunitySkinsCatalog = {},
                    fetchMe = {
                        fetchMeCalls++
                        if (loggedIn) MeUser(id = 99L, username = "charlie") else null
                    },
                    scanDynamicTopbarModules = { emptyList() },
                    loadPinnedHubIds = { emptyList() },
                    fetchNotices = { emptyList() },
                    recordSiteVisit = { recordVisitCalls++ },
                    refreshGroups = { refreshGroupsCalls++ },
                    refreshNotifs = { refreshNotifsCalls++ },
                    fetchTodayStats = {
                        fetchTodayStatsCalls++
                        TodayStats(seen = 8)
                    },
                    onUserLoaded = {},
                    onModulesLoaded = {},
                    onPinnedHubIdsLoaded = {},
                    onNoticesLoaded = {},
                    onTodayStatsLoaded = {},
                    onLoggedOutStateReset = { resetCalls++ },
                )

            // Unauthenticated cold start skips all auth endpoints and resets state.
            coordinator.bootstrap(force = false)?.join()
            assertEquals(1, fetchMeCalls)
            assertEquals(0, recordVisitCalls)
            assertEquals(0, refreshGroupsCalls)
            assertEquals(0, refreshNotifsCalls)
            assertEquals(0, fetchTodayStatsCalls)
            assertEquals(1, resetCalls)

            // Explicit login/manual refresh bypasses guard with force = true.
            loggedIn = true
            coordinator.bootstrap(force = true)?.join()
            assertEquals(2, fetchMeCalls)
            assertEquals(1, recordVisitCalls)
            assertEquals(1, refreshGroupsCalls)
            assertEquals(1, refreshNotifsCalls)
            assertEquals(1, fetchTodayStatsCalls)
        }

    @Test
    fun failedPeerRequestDoesNotCancelSiblingBootstrapCoroutines() =
        runTest {
            var loadedUser: MeUser? = null
            var loadedModules: List<DynamicModule> = emptyList()
            var recordVisitCalls = 0

            val coordinator =
                SessionBootstrapCoordinator(
                    scope = this,
                    hasSessionCookie = { true },
                    fetchCommunitySkinsCatalog = { error("skins failed") },
                    fetchMe = { MeUser(id = 5L, username = "dana") },
                    scanDynamicTopbarModules = { listOf(DynamicModule(id = "road", label = "路线", route = "/road")) },
                    loadPinnedHubIds = { listOf("road") },
                    fetchNotices = { error("notices failed") },
                    recordSiteVisit = { recordVisitCalls++ },
                    refreshGroups = {},
                    refreshNotifs = {},
                    fetchTodayStats = { error("stats failed") },
                    onUserLoaded = { loadedUser = it },
                    onModulesLoaded = { loadedModules = it },
                    onPinnedHubIdsLoaded = {},
                    onNoticesLoaded = {},
                    onTodayStatsLoaded = {},
                    onLoggedOutStateReset = {},
                )

            coordinator.bootstrap(force = false)?.join()
            assertEquals(5L, loadedUser?.id)
            assertEquals(1, loadedModules.size)
            assertEquals(1, recordVisitCalls)
        }

    @Test
    fun slowPublicEndpointsDoNotBlockAuthenticatedFanOut() =
        runTest {
            var authStartedAt = -1L
            var noticesFinishedAt = -1L
            val coordinator =
                SessionBootstrapCoordinator(
                    scope = this,
                    hasSessionCookie = { true },
                    fetchCommunitySkinsCatalog = {},
                    fetchMe = {
                        delay(50L)
                        MeUser(id = 11L, username = "eve")
                    },
                    scanDynamicTopbarModules = {
                        delay(300L)
                        listOf(DynamicModule(id = "moyu", label = "摸鱼", route = "/moyu"))
                    },
                    loadPinnedHubIds = { listOf("moyu") },
                    fetchNotices = {
                        delay(300L)
                        noticesFinishedAt = currentTime
                        listOf(SiteNotice(id = 2L, body = "公告"))
                    },
                    recordSiteVisit = {
                        if (authStartedAt < 0L) authStartedAt = currentTime
                        delay(50L)
                    },
                    refreshGroups = {},
                    refreshNotifs = {},
                    fetchTodayStats = { TodayStats(seen = 1) },
                    onUserLoaded = {},
                    onModulesLoaded = {},
                    onPinnedHubIdsLoaded = {},
                    onNoticesLoaded = {},
                    onTodayStatsLoaded = {},
                    onLoggedOutStateReset = {},
                )

            coordinator.bootstrap(force = false)?.join()
            assertEquals(50L, authStartedAt)
            assertEquals(300L, noticesFinishedAt)
        }

    @Test
    fun chatRefreshGroupsFetchesGroupsAndDmThreadsConcurrently() =
        runTest {
            val delayMs = 150L
            var dmCalls = 0
            val controller =
                ChatSessionController(
                    fetchGroupsFn = {
                        delay(delayMs)
                        listOf(ChatGroup(id = 1L, name = "广场", joined = true))
                    },
                    fetchMessagesFn = { _, _, _, _ -> ChatMessagesResponse() },
                    sendMessageFn = { _, _, _, _ -> Result.success(null) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> true },
                    editMessageFn = { _, _ -> true },
                    deleteMessageFn = { _ -> true },
                    fetchDmThreadsFn = {
                        dmCalls++
                        delay(delayMs)
                        listOf(DmThread(id = 2L, unread = 1))
                    },
                )

            val start = currentTime
            controller.refreshGroups()
            val elapsed = currentTime - start

            assertEquals(delayMs, elapsed)
            assertEquals(1, dmCalls)
            assertEquals(1, controller.uiState.value.groups.size)
            assertEquals(1, controller.uiState.value.dmThreads.size)

            // When dmEnabled is false, refreshGroups skips DM thread fetch.
            controller.setDmEnabled(false)
            controller.refreshGroups()
            assertEquals(1, dmCalls)
        }

    @Test
    fun emptyIncrementalChatPollsEmitNoNewChatUiState() =
        runTest {
            var pollCount = 0
            val controller =
                ChatSessionController(
                    fetchGroupsFn = { listOf(ChatGroup(id = 1L, name = "大厅", joined = true)) },
                    fetchMessagesFn = { _, afterId, _, _ ->
                        pollCount++
                        if (afterId == 0L) {
                            ChatMessagesResponse(
                                items = listOf(ChatMessage(id = 100L, body = "hello", createdAt = 1000L)),
                                more = false,
                            )
                        } else {
                            ChatMessagesResponse(items = emptyList(), changed = emptyList(), more = false)
                        }
                    },
                    sendMessageFn = { _, _, _, _ -> Result.success(null) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> true },
                    editMessageFn = { _, _ -> true },
                    deleteMessageFn = { _ -> true },
                )

            // Initial bootstrap + load populates groups and active group messages (after = 0 -> lastId = 100).
            controller.refreshGroups()
            controller.pollOnce(1L)
            // First incremental poll transitions isPollingActive = true.
            controller.pollOnce(1L)

            val baselineState = controller.uiState.value
            assertTrue(baselineState.isPollingActive)
            assertNull(baselineState.lastError)

            val observed = mutableListOf<ChatSessionController.ChatUiState>()
            val collectJob =
                launch(UnconfinedTestDispatcher(testScheduler)) {
                    controller.uiState.collect { observed.add(it) }
                }
            assertEquals(1, observed.size) // Initial StateFlow replay

            // Run 5 idle incremental polls with no new or changed items.
            repeat(5) {
                controller.pollOnce(1L)
            }

            assertEquals(7, pollCount)
            assertEquals(1, observed.size)
            assertSame(baselineState, controller.uiState.value)
            collectJob.cancel()
        }

    @Test
    fun networkBannerProjectionIgnoresLatencyAndLogsAndReactsToRunningOrError() =
        runTest {
            val statusFlow = MutableStateFlow(RustNetStatus(running = true, latencyMs = 20, logs = listOf("a")))
            val emitted = mutableListOf<ShellNetworkBannerState>()
            val job =
                launch(UnconfinedTestDispatcher(testScheduler)) {
                    statusFlow.toShellNetworkBannerState().collect { emitted.add(it) }
                }

            assertEquals(listOf(ShellNetworkBannerState(running = true, hasError = false)), emitted)

            // High-frequency diagnostic changes must not emit to the shell banner leaf.
            statusFlow.value = statusFlow.value.copy(latencyMs = 45, winnerIp = "1.2.3.4", logs = listOf("a", "b"))
            statusFlow.value = statusFlow.value.copy(latencyMs = 90, logs = listOf("a", "b", "c"))
            assertEquals(1, emitted.size)

            // Running drop or error toggle emits immediately.
            statusFlow.value = statusFlow.value.copy(running = false, lastError = "timeout")
            assertEquals(2, emitted.size)
            assertTrue(emitted.last().isFailure)
            assertTrue(emitted.last().shouldShow(startupGraceElapsed = false))

            statusFlow.value = statusFlow.value.copy(running = true, lastError = null)
            assertEquals(3, emitted.size)
            assertFalse(emitted.last().shouldShow(startupGraceElapsed = true))
            job.cancel()
        }

    @Test
    fun unreadBadgeProjectionIgnoresMessageChangesAndReactsToUnreadOrMention() =
        runTest {
            val uiFlow =
                MutableStateFlow(
                    ChatSessionController.ChatUiState(
                        groups = listOf(ChatGroup(id = 1L, name = "大厅", joined = true, unread = 0, atMe = 0)),
                    ),
                )
            val emitted = mutableListOf<ShellChatUnreadBadgeState>()
            val job =
                launch(UnconfinedTestDispatcher(testScheduler)) {
                    uiFlow.toUnreadBadgeState().collect { emitted.add(it) }
                }

            assertEquals(listOf(ShellChatUnreadBadgeState(totalUnreadCount = 0, hasUnreadMention = false)), emitted)

            // Unrelated fields changing must not emit to the dock badge leaf.
            uiFlow.value =
                uiFlow.value.copy(
                    messages = listOf(ChatMessage(id = 1L, body = "hi")),
                    isPollingActive = true,
                )
            assertEquals(1, emitted.size)

            // Unread count change emits.
            uiFlow.value =
                uiFlow.value.copy(
                    groups = listOf(ChatGroup(id = 1L, name = "大厅", joined = true, unread = 3, atMe = 0)),
                )
            assertEquals(ShellChatUnreadBadgeState(totalUnreadCount = 3, hasUnreadMention = false), emitted.last())
            assertEquals(2, emitted.size)

            // Mention flag change emits.
            uiFlow.value =
                uiFlow.value.copy(
                    groups = listOf(ChatGroup(id = 1L, name = "大厅", joined = true, unread = 3, atMe = 1)),
                )
            assertEquals(ShellChatUnreadBadgeState(totalUnreadCount = 3, hasUnreadMention = true), emitted.last())
            assertEquals(3, emitted.size)
            job.cancel()
        }

    @Test
    fun messagesTabClickCyclesUnreadTargetsAndJoinedGroups() {
        val stateWithUnread =
            ChatSessionController.ChatUiState(
                groups =
                    listOf(
                        ChatGroup(id = 1L, name = "G1", joined = true, unread = 2),
                        ChatGroup(id = 2L, name = "G2", joined = true, muted = true, unread = 5, atMe = 1),
                    ),
                dmEnabled = true,
                dmThreads = listOf(DmThread(id = 9L, unread = 1)),
            )

        val r0 = resolveMessagesTabClickRequest(stateWithUnread, 0) { 100L }
        assertEquals("group", r0.request.mode)
        assertEquals(1L, r0.request.groupId)
        assertEquals(1, r0.nextUnreadCycleCursor)

        val r1 = resolveMessagesTabClickRequest(stateWithUnread, r0.nextUnreadCycleCursor) { 101L }
        assertEquals("group", r1.request.mode)
        assertEquals(2L, r1.request.groupId)

        val r2 = resolveMessagesTabClickRequest(stateWithUnread, r1.nextUnreadCycleCursor) { 102L }
        assertEquals("dm", r2.request.mode)
        assertEquals(9L, r2.request.dmThreadId)

        val bypassState =
            ChatSessionController.ChatUiState(
                groups =
                    listOf(
                        ChatGroup(id = 1L, name = "G1", joined = true, unread = 0),
                        ChatGroup(id = 2L, name = "G2", joined = true, unread = 0),
                    ),
                activeGroupId = 1L,
                dmEnabled = false,
                swipeSwitchGroups = true,
            )
        val rBypass = resolveMessagesTabClickRequest(bypassState, 0) { 103L }
        assertEquals("group", rBypass.request.mode)
        assertEquals(2L, rBypass.request.groupId)
    }

    @Test
    fun forHappyShellSourceDoesNotCollectHighFrequencyStateAtRootScope() {
        val shellFile =
            listOf(
                File("src/main/kotlin/com/jinhuan/forhappy/ui/navigation/ForHappyShell.kt"),
                File("app/src/main/kotlin/com/jinhuan/forhappy/ui/navigation/ForHappyShell.kt"),
            ).firstOrNull { it.exists() }
        assertNotNull("ForHappyShell.kt must exist", shellFile)
        val content = shellFile!!.readText()

        assertFalse(
            "Root scope must not collect full RustNetStatus via collectAsState()",
            content.contains("api.rustNetManager.status.collectAsState()"),
        )
        assertFalse(
            "Root scope must not collect full ChatUiState via collectAsState()",
            content.contains("chatController.uiState.collectAsState()"),
        )
        assertFalse(
            "Root scope must not maintain nowTickSec",
            content.contains("nowTickSec"),
        )
        assertFalse(
            "Root scope must not compute wallMoyuPill",
            content.contains("wallMoyuPill"),
        )
    }
}
