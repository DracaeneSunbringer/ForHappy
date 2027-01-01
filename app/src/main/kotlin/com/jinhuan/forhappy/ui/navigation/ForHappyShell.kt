package com.jinhuan.forhappy.ui.navigation

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jinhuan.forhappy.ForHappyApp
import com.jinhuan.forhappy.core.chat.ChatSessionController
import com.jinhuan.forhappy.core.clock.ForHappyTimeFormatters
import com.jinhuan.forhappy.core.clock.ServerClock
import com.jinhuan.forhappy.core.compose.ComposeGenre
import com.jinhuan.forhappy.core.compose.ComposeLaunchRequest
import com.jinhuan.forhappy.core.dynamic.TopbarModuleScanner
import com.jinhuan.forhappy.core.model.AccentColorConfig
import com.jinhuan.forhappy.core.model.AppDisguiseMode
import com.jinhuan.forhappy.core.model.AppIconAlias
import com.jinhuan.forhappy.core.model.AppThemeMode
import com.jinhuan.forhappy.core.model.AppUiStyle
import com.jinhuan.forhappy.core.model.ChatOpenSessionRequest
import com.jinhuan.forhappy.core.model.ForHappyJson
import com.jinhuan.forhappy.core.model.MoyuConfig
import com.jinhuan.forhappy.core.model.NotifItem
import com.jinhuan.forhappy.core.model.PrivacyStealthConfig
import com.jinhuan.forhappy.core.model.SiteNotice
import com.jinhuan.forhappy.core.model.TodayStats
import com.jinhuan.forhappy.core.navigation.DeepLinkRouter
import com.jinhuan.forhappy.core.navigation.DeepLinkTarget
import com.jinhuan.forhappy.core.navigation.SharedIncomingPayload
import com.jinhuan.forhappy.core.navigation.StealthExemptionGate
import com.jinhuan.forhappy.core.network.api.ForHappyApiClient
import com.jinhuan.forhappy.core.network.api.MeFetchResult
import com.jinhuan.forhappy.core.update.UpdateStatus
import com.jinhuan.forhappy.ui.chat.ChatNotificationJump
import com.jinhuan.forhappy.ui.chat.ChatScreen
import com.jinhuan.forhappy.ui.components.ForHappyCountBadge
import com.jinhuan.forhappy.ui.components.LocalCosmeticHttpClient
import com.jinhuan.forhappy.ui.components.forHappyTabSemantics
import com.jinhuan.forhappy.ui.components.formatMentionOrCountBadge
import com.jinhuan.forhappy.ui.compose.ComposeWorkbench
import com.jinhuan.forhappy.ui.compose.SystemShareTargetSheet
import com.jinhuan.forhappy.ui.disguise.BossDocScreen
import com.jinhuan.forhappy.ui.disguise.DoubleBackBossHandler
import com.jinhuan.forhappy.ui.disguise.FeishuDisguiseScreen
import com.jinhuan.forhappy.ui.disguise.LinuxDoDisguiseScreen
import com.jinhuan.forhappy.ui.hub.HubScreen
import com.jinhuan.forhappy.ui.hub.KV_MOYU_FG_DAY
import com.jinhuan.forhappy.ui.hub.KV_MOYU_FG_SEC
import com.jinhuan.forhappy.ui.hub.loadMoyuConfig
import com.jinhuan.forhappy.ui.hub.loadPinnedHubIds
import com.jinhuan.forhappy.ui.hub.resolveHubCatalog
import com.jinhuan.forhappy.ui.me.MeScreen
import com.jinhuan.forhappy.ui.me.PrivacyStealthSettingsContent
import com.jinhuan.forhappy.ui.me.WealthRankDialog
import com.jinhuan.forhappy.ui.notifications.NotificationsSheet
import com.jinhuan.forhappy.ui.theme.ForHappyDimens
import com.jinhuan.forhappy.ui.theme.ForHappyPalette
import com.jinhuan.forhappy.ui.theme.LocalForHappyPalette
import com.jinhuan.forhappy.ui.wall.ConfigureFullscreenDialogWindow
import com.jinhuan.forhappy.ui.wall.DialogBackOwnerScope
import com.jinhuan.forhappy.ui.wall.FullscreenDialogProperties
import com.jinhuan.forhappy.ui.wall.FullscreenMediaOverlay
import com.jinhuan.forhappy.ui.wall.MemeDetailModal
import com.jinhuan.forhappy.ui.wall.WallScreen
import com.jinhuan.forhappy.ui.web.LoginWebSheet
import com.jinhuan.forhappy.ui.web.ShelllessWebScreen
import com.jinhuan.forhappy.ui.web.WebSecurityPolicies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/**
 * 4-Tab main navigation shell for ForHappy v0.2.0 (`docs/redesign/01-information-architecture.md`):
 * 1. `图廊` ("wall")
 * 2. `消息` ("messages") — unified group chat + 1:1 DMs
 * 3. `发现` ("discover") — Pets, Road, Moyu, Novels & dynamic topbar extensions
 * 4. `我的` ("me") — Profile, Wallet, Disguise & Settings
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ForHappyShell(
    app: ForHappyApp,
    themeMode: AppThemeMode,
    uiStyle: AppUiStyle = AppUiStyle.MODERN,
    accentConfig: AccentColorConfig = AccentColorConfig(),
    privacyConfig: PrivacyStealthConfig,
    bossKeyActive: Boolean,
    privacyShieldEnabled: Boolean,
    pauseCosmeticAnimations: Boolean = false,
    activeIconAlias: AppIconAlias,
    incomingIntents: Flow<Intent> = emptyFlow(),
    onChangeTheme: (AppThemeMode) -> Unit,
    onChangeUiStyle: (AppUiStyle) -> Unit = {},
    onChangeAccentConfig: (AccentColorConfig) -> Unit = {},
    onChangeDisguise: (AppDisguiseMode) -> Unit,
    onUpdatePrivacyConfig: (PrivacyStealthConfig) -> Unit,
    onSetBossKeyActive: (Boolean) -> Unit,
    onTogglePrivacyShield: (Boolean) -> Unit,
    onTogglePauseCosmeticAnimations: (Boolean) -> Unit = {},
    onChangeIconAlias: (AppIconAlias) -> Unit,
) {
    val palette = LocalForHappyPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val api = app.apiClient
    val chatController = app.chatController

    var activeTab by remember { mutableStateOf("wall") } // "wall" | "messages" | "discover" | "me"
    var me by remember { mutableStateOf(api.loadCachedMeBlocking()) }
    var modules by remember { mutableStateOf(TopbarModuleScanner.DEFAULT_BUILT_IN_MODULES) }
    var showLoginModal by remember { mutableStateOf(false) }
    var showPrivacySettingsSheet by remember { mutableStateOf(false) }

    // Cross-tab & deep-link jump parameters
    var wallTagArg by remember { mutableStateOf<String?>(null) }
    var wallAuthorArg by remember { mutableStateOf<String?>(null) }
    var wallSeriesArg by remember { mutableStateOf<String?>(null) }
    var wallMemeArg by remember { mutableStateOf<Long?>(null) }
    var openBrowseSettingsSignal by remember { mutableIntStateOf(0) }
    var openSeriesIndexSignal by remember { mutableIntStateOf(0) }
    var wallScrollToTopSignal by remember { mutableIntStateOf(0) }
    var webLinkModalUrl by remember { mutableStateOf<String?>(null) }
    var webLinkModalTitle by remember { mutableStateOf<String?>(null) }
    var showShellWealthRank by remember { mutableStateOf(false) }
    var shellDetailMemeId by remember { mutableStateOf<Long?>(null) }
    var shellFullscreenImgUrl by remember { mutableStateOf<String?>(null) }
    var pendingChatJump by remember { mutableStateOf<ChatNotificationJump?>(null) }
    var chatJumpSeq by remember { mutableLongStateOf(0L) }
    var chatOpenRequest by remember { mutableStateOf<ChatOpenSessionRequest?>(null) }
    var unreadCycleCursor by remember { mutableIntStateOf(0) }
    var discoverInitialRoute by remember { mutableStateOf<String?>(null) }
    var deferredDeepLink by remember { mutableStateOf<DeepLinkTarget?>(null) }
    var deferredSharePayload by remember { mutableStateOf<SharedIncomingPayload?>(null) }
    var activeSharePayload by remember { mutableStateOf<SharedIncomingPayload?>(null) }
    var activeComposeRequest by remember { mutableStateOf<ComposeLaunchRequest?>(null) }
    var wallRefreshSignal by remember { mutableIntStateOf(0) }

    // Notification center & Phase 5 Moyu / Hub / Settings shared state
    var notifs by remember { mutableStateOf<List<NotifItem>>(emptyList()) }
    var notifUnreadCount by remember { mutableIntStateOf(0) }
    var notifsLoading by remember { mutableStateOf(false) }
    var inFlightNotifWrites by remember { mutableIntStateOf(0) }
    var notifReloadQueued by remember { mutableStateOf(false) }
    var notifRequestSeq by remember { mutableLongStateOf(0L) }
    var showNotifsSheet by remember { mutableStateOf(false) }
    var openNotifPrefsDirectly by remember { mutableStateOf(false) }
    var siteNotices by remember { mutableStateOf<List<SiteNotice>>(emptyList()) }
    var dismissedNoticeIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    var moyuConfig by remember { mutableStateOf(MoyuConfig()) }
    var todayStats by remember { mutableStateOf<TodayStats?>(null) }
    val moyuForegroundSecFlow = remember { MutableStateFlow(0L) }
    var pinnedHubIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var showDiscoverQuickRing by remember { mutableStateOf(false) }
    var forceWallUnseenSignal by remember { mutableIntStateOf(0) }
    var pendingSettingsSubpage by remember { mutableStateOf<String?>(null) }

    val updateState by app.updateController.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var shownUpdateTag by remember { mutableStateOf<String?>(null) }
    var startupGraceElapsed by remember { mutableStateOf(false) }

    val effectiveDisguise =
        when {
            privacyConfig.disguiseMode != AppDisguiseMode.NONE -> privacyConfig.disguiseMode
            themeMode == AppThemeMode.FEISHU_WORK -> AppDisguiseMode.FEISHU
            themeMode == AppThemeMode.LINUX_DO -> AppDisguiseMode.LINUX_DO
            else -> AppDisguiseMode.NONE
        }

    val currentBossActive by rememberUpdatedState(bossKeyActive)
    val currentDisguise by rememberUpdatedState(effectiveDisguise)
    var pendingExpiredLoginPrompt by remember { mutableStateOf(false) }
    var lastPausedAtMs by remember { mutableLongStateOf(0L) }
    var lastResumeSessionCheckAtMs by remember { mutableLongStateOf(0L) }

    suspend fun refreshNotifsSuspend(targetUserId: Long? = me?.id) {
        val uid = targetUserId ?: return
        if (inFlightNotifWrites > 0) {
            notifReloadQueued = true
            return
        }
        val seq = ++notifRequestSeq
        notifsLoading = true
        try {
            val payload = api.fetchNotifsPayload()
            if (seq == notifRequestSeq && me?.id == uid && inFlightNotifWrites == 0) {
                notifs = payload.items
                notifUnreadCount = payload.unread.coerceAtLeast(0)
            }
        } finally {
            if (seq == notifRequestSeq) {
                notifsLoading = false
            }
        }
    }

    fun refreshNotifs(targetUserId: Long? = me?.id) {
        if (targetUserId == null) return
        scope.launch { refreshNotifsSuspend(targetUserId) }
    }

    fun markAllNotificationsRead() {
        notifRequestSeq++
        notifs = notifs.map { it.copy(unread = false) }
        notifUnreadCount = 0
        inFlightNotifWrites++
        scope.launch {
            try {
                val ok = api.markAllNotifsRead()
                if (!ok) notifReloadQueued = true
            } finally {
                inFlightNotifWrites = (inFlightNotifWrites - 1).coerceAtLeast(0)
                if (inFlightNotifWrites == 0 && notifReloadQueued) {
                    notifReloadQueued = false
                    refreshNotifs()
                }
            }
        }
    }

    fun markSingleNotificationRead(target: NotifItem) {
        if (!target.isUnread) return
        notifRequestSeq++
        var decremented = false
        notifs =
            notifs.map { item ->
                if (!decremented && item.matchesSameItem(target) && item.isUnread) {
                    decremented = true
                    item.copy(unread = false)
                } else {
                    item
                }
            }
        if (decremented || notifUnreadCount > 0) {
            notifUnreadCount = (notifUnreadCount - 1).coerceAtLeast(0)
        }
        inFlightNotifWrites++
        scope.launch {
            try {
                val ok = api.markSingleNotifRead(target)
                if (!ok) notifReloadQueued = true
            } finally {
                inFlightNotifWrites = (inFlightNotifWrites - 1).coerceAtLeast(0)
                if (inFlightNotifWrites == 0 && notifReloadQueued) {
                    notifReloadQueued = false
                    refreshNotifs()
                }
            }
        }
    }

    val bootstrapCoordinator =
        remember(api, chatController) {
            SessionBootstrapCoordinator(
                scope = scope,
                hasSessionCookie = { api.cookieJar.hasSessionCookieFor() },
                fetchCommunitySkinsCatalog = { api.fetchCommunitySkinsCatalog() },
                fetchMe = {
                    when (val meResult = api.fetchMeWithStatus()) {
                        is MeFetchResult.Authenticated -> {
                            pendingExpiredLoginPrompt = false
                            meResult.user
                        }
                        is MeFetchResult.Unauthorized -> {
                            api.clearLocalSessionState()
                            me = null
                            notifs = emptyList()
                            notifUnreadCount = 0
                            showNotifsSheet = false
                            todayStats = null
                            chatController.resetSession()
                            null
                        }
                        is MeFetchResult.Error -> {
                            // Keep cached `me` intact when offline, gateway starting, or server 5xx.
                            me
                        }
                    }
                },
                scanDynamicTopbarModules = { api.scanDynamicTopbarModules() },
                loadPinnedHubIds = { scanned -> loadPinnedHubIds(api, resolveHubCatalog(scanned)) },
                fetchNotices = { api.fetchNotices() },
                recordSiteVisit = { api.recordSiteVisit() },
                refreshGroups = { chatController.refreshGroups() },
                refreshNotifs = { uid -> refreshNotifsSuspend(uid) },
                fetchTodayStats = { api.fetchTodayStats() },
                onUserLoaded = { currentUser -> me = currentUser },
                onModulesLoaded = { scanned -> modules = scanned },
                onPinnedHubIdsLoaded = { pinned -> pinnedHubIds = pinned },
                onNoticesLoaded = { notices -> siteNotices = notices },
                onTodayStatsLoaded = { stats -> todayStats = stats },
                onLoggedOutStateReset = {
                    notifs = emptyList()
                    notifUnreadCount = 0
                    todayStats = null
                },
            )
        }

    fun bootstrapSession(force: Boolean = false) {
        bootstrapCoordinator.bootstrap(force = force)
    }

    fun openSmartRoute(
        rawRoute: String,
        title: String = "探索页面",
    ) {
        val resolved = WebSecurityPolicies.resolveSmartRouteTarget(rawRoute)
        val (clean, pathOnly) =
            when (resolved) {
                WebSecurityPolicies.SmartRouteTarget.Blocked -> return
                is WebSecurityPolicies.SmartRouteTarget.ExternalBrowser -> {
                    StealthExemptionGate.markInternalJump()
                    val launched =
                        runCatching {
                            val intent =
                                Intent(Intent.ACTION_VIEW, Uri.parse(resolved.url))
                                    .addCategory(Intent.CATEGORY_BROWSABLE)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        }
                    if (launched.isFailure) {
                        StealthExemptionGate.clear()
                    }
                    return
                }
                is WebSecurityPolicies.SmartRouteTarget.InternalRoute ->
                    resolved.normalizedRoute to resolved.pathOnly
            }

        val normalizedPath =
            when (pathOnly) {
                "/valley", "/pet-isle" -> "/pets"
                "/community-updates.html" -> "/community-updates"
                else -> pathOnly
            }
        val effectiveRoute =
            if (pathOnly == "/valley" || pathOnly == "/pet-isle") {
                if (clean.contains("#battle")) "/pets#battle" else "/pets"
            } else {
                clean
            }

        when {
            normalizedPath == "/leaderboard" || normalizedPath == "/wealth-rank" -> {
                if (me == null) showLoginModal = true else showShellWealthRank = true
            }
            normalizedPath == "/series" -> {
                openSeriesIndexSignal++
                activeTab = "wall"
            }
            normalizedPath.startsWith("/moyu") ||
                normalizedPath.startsWith("/road") ||
                normalizedPath == "/gacha" ||
                normalizedPath == "/cards" ||
                normalizedPath == "/raffle" ||
                normalizedPath.startsWith("/arcade") ||
                normalizedPath == "/slime" ||
                normalizedPath.startsWith("/community-updates") -> {
                discoverInitialRoute = effectiveRoute
                activeTab = "discover"
            }
            effectiveRoute.startsWith("/me#") -> {
                if (me == null) {
                    showLoginModal = true
                } else {
                    webLinkModalTitle = title.takeIf { it != "探索页面" }
                    webLinkModalUrl = effectiveRoute
                }
            }
            else -> {
                webLinkModalTitle = title.takeIf { it != "探索页面" }
                webLinkModalUrl = effectiveRoute
            }
        }
    }

    fun applyDeepLinkTarget(target: DeepLinkTarget) {
        if (currentDisguise != AppDisguiseMode.NONE) {
            when (target) {
                is DeepLinkTarget.DiscoverSubApp,
                is DeepLinkTarget.WebModalRoute,
                DeepLinkTarget.Road,
                DeepLinkTarget.SeriesIndex,
                is DeepLinkTarget.SeriesFeed,
                -> return
                is DeepLinkTarget.MemeDetail -> {
                    shellDetailMemeId = target.memeId
                    return
                }
                is DeepLinkTarget.GroupChat -> {
                    chatController.setActiveGroup(target.groupId)
                    return
                }
                else -> return
            }
        }

        when (target) {
            DeepLinkTarget.WallRoot -> {
                wallTagArg = null
                wallAuthorArg = null
                wallSeriesArg = null
                wallMemeArg = null
                activeTab = "wall"
            }
            is DeepLinkTarget.MemeDetail -> {
                wallMemeArg = target.memeId
                activeTab = "wall"
            }
            is DeepLinkTarget.TagFeed -> {
                wallAuthorArg = null
                wallSeriesArg = null
                wallTagArg = target.tag
                activeTab = "wall"
            }
            is DeepLinkTarget.AuthorFeed -> {
                wallTagArg = null
                wallSeriesArg = null
                wallAuthorArg = target.author
                activeTab = "wall"
            }
            DeepLinkTarget.SeriesIndex -> {
                openSeriesIndexSignal++
                activeTab = "wall"
            }
            is DeepLinkTarget.SeriesFeed -> {
                wallTagArg = null
                wallAuthorArg = null
                wallSeriesArg = target.series
                activeTab = "wall"
            }
            is DeepLinkTarget.MessagesRoot -> {
                val curChatState = chatController.uiState.value
                chatOpenRequest =
                    if (curChatState.shouldBypassSessionList()) {
                        ChatOpenSessionRequest(
                            mode = "group",
                            groupId = curChatState.activeGroupId,
                            requestId = System.nanoTime(),
                        )
                    } else {
                        ChatOpenSessionRequest(
                            mode = "list",
                            filter = target.filter,
                            requestId = System.nanoTime(),
                        )
                    }
                activeTab = "messages"
            }
            is DeepLinkTarget.GroupChat -> {
                if (target.aroundMessageId != null) {
                    pendingChatJump =
                        ChatNotificationJump(
                            groupId = target.groupId,
                            messageId = target.aroundMessageId,
                            triggerSeq = ++chatJumpSeq,
                        )
                } else {
                    chatOpenRequest =
                        ChatOpenSessionRequest(
                            mode = "group",
                            groupId = target.groupId,
                            requestId = System.nanoTime(),
                        )
                }
                activeTab = "messages"
            }
            is DeepLinkTarget.DirectMessage -> {
                if (!chatController.uiState.value.dmEnabled) return
                chatOpenRequest =
                    ChatOpenSessionRequest(
                        mode = "dm",
                        dmThreadId = if (!target.isNewPeer) target.threadOrUserId else null,
                        requestId = System.nanoTime(),
                    )
                activeTab = "messages"
            }
            is DeepLinkTarget.DiscoverSubApp -> {
                discoverInitialRoute = target.route
                activeTab = "discover"
            }
            is DeepLinkTarget.WebModalRoute -> {
                openSmartRoute(target.route, target.title)
            }
            DeepLinkTarget.Road -> {
                discoverInitialRoute = "/road"
                activeTab = "discover"
            }
            DeepLinkTarget.Me -> {
                activeTab = "me"
            }
        }
    }

    LaunchedEffect(Unit) {
        moyuConfig = loadMoyuConfig(api)
        val rawDismissed = api.getPref("ui.dismissed_notice_ids")
        if (!rawDismissed.isNullOrBlank()) {
            dismissedNoticeIds =
                runCatching {
                    ForHappyJson.decodeFromString(ListSerializer(Long.serializer()), rawDismissed).toSet()
                }.getOrDefault(emptySet())
        }
        val todayIso = ForHappyTimeFormatters.shanghaiIsoDate(ServerClock.serverNowMs() / 1000L)
        val savedDay = api.getPref(KV_MOYU_FG_DAY)
        moyuForegroundSecFlow.value =
            if (savedDay == todayIso) {
                api.getPref(KV_MOYU_FG_SEC)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            } else {
                api.putPref(KV_MOYU_FG_DAY, todayIso)
                api.putPref(KV_MOYU_FG_SEC, "0")
                0L
            }
        bootstrapSession(force = false)
        app.updateController.ensureStartupCheck()
        delay(3_000L)
        startupGraceElapsed = true
    }

    val clearLoggedOutState: () -> Unit = {
        me = null
        notifs = emptyList()
        notifUnreadCount = 0
        showNotifsSheet = false
        todayStats = null
        chatController.resetSession()
    }

    fun handleSessionExpired() {
        if (me == null) return
        clearLoggedOutState()
        scope.launch {
            api.clearLocalSessionState()
        }
        if (currentBossActive || currentDisguise != AppDisguiseMode.NONE) {
            pendingExpiredLoginPrompt = true
        } else {
            pendingExpiredLoginPrompt = false
            showLoginModal = true
            scope.launch {
                snackbarHostState.showSnackbar("登录状态已过期，请重新登录")
            }
        }
    }

    LaunchedEffect(api) {
        api.sessionExpiredEvents.collect {
            handleSessionExpired()
        }
    }

    LaunchedEffect(bossKeyActive, effectiveDisguise, pendingExpiredLoginPrompt) {
        if (pendingExpiredLoginPrompt && !bossKeyActive && effectiveDisguise == AppDisguiseMode.NONE) {
            pendingExpiredLoginPrompt = false
            if (me == null) {
                showLoginModal = true
                snackbarHostState.showSnackbar("登录状态已过期，请重新登录")
            }
        }
    }

    val shellLifecycleOwner = LocalLifecycleOwner.current
    var isShellResumed by remember { mutableStateOf(true) }
    DisposableEffect(shellLifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        isShellResumed = true
                        val nowMs = System.currentTimeMillis()
                        val pausedDurationMs = if (lastPausedAtMs > 0L) nowMs - lastPausedAtMs else 0L
                        val sinceLastCheckMs = nowMs - lastResumeSessionCheckAtMs
                        if (me != null && pausedDurationMs >= 60_000L && sinceLastCheckMs >= 60_000L) {
                            lastResumeSessionCheckAtMs = nowMs
                            scope.launch {
                                when (val res = api.fetchMeWithStatus()) {
                                    is com.jinhuan.forhappy.core.network.api.MeFetchResult.Unauthorized -> {
                                        handleSessionExpired()
                                    }
                                    is com.jinhuan.forhappy.core.network.api.MeFetchResult.Authenticated -> {
                                        me = res.user
                                    }
                                    is com.jinhuan.forhappy.core.network.api.MeFetchResult.Error -> Unit
                                }
                            }
                        }
                    }
                    Lifecycle.Event.ON_PAUSE -> {
                        isShellResumed = false
                        lastPausedAtMs = System.currentTimeMillis()
                    }
                    else -> Unit
                }
            }
        shellLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { shellLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isShellResumed, currentBossActive) {
        var trackedDay = ForHappyTimeFormatters.shanghaiIsoDate(ServerClock.serverNowMs() / 1000L)
        while (isShellResumed && !currentBossActive) {
            delay(1000L)
            val nowSec = ServerClock.serverNowMs() / 1000L
            val curDay = ForHappyTimeFormatters.shanghaiIsoDate(nowSec)
            if (curDay != trackedDay) {
                trackedDay = curDay
                moyuForegroundSecFlow.value = 0L
                api.putPref(KV_MOYU_FG_DAY, curDay)
                api.putPref(KV_MOYU_FG_SEC, "0")
            } else {
                val nextSec = moyuForegroundSecFlow.value + 1L
                moyuForegroundSecFlow.value = nextSec
                if (nextSec % 10L == 0L) {
                    api.putPref(KV_MOYU_FG_DAY, curDay)
                    api.putPref(KV_MOYU_FG_SEC, nextSec.toString())
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        api.rustNetManager.status
            .map { it.running }
            .distinctUntilChanged()
            .filter { it }
            .collect {
                bootstrapCoordinator.onNetworkReady()
            }
    }

    val seenFlushRev by app.seenTracker.flushRevision.collectAsState()
    LaunchedEffect(seenFlushRev, activeTab, me?.id) {
        if (me != null && (seenFlushRev > 0 || activeTab == "discover")) {
            api.fetchTodayStats()?.let { todayStats = it }
        }
    }

    LaunchedEffect(me?.id) {
        val uid = me?.id
        app.seenTracker.bindUser(uid)
        if (uid == null) return@LaunchedEffect
        while (me?.id == uid) {
            delay(90_000L)
            refreshNotifs(uid)
        }
    }

    LaunchedEffect(showNotifsSheet) {
        if (showNotifsSheet && me != null) {
            refreshNotifs()
        }
    }

    LaunchedEffect(bossKeyActive) {
        if (bossKeyActive) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            showPrivacySettingsSheet = false
            showNotifsSheet = false
            showDiscoverQuickRing = false
        }
    }

    LaunchedEffect(incomingIntents) {
        incomingIntents.collect { intent ->
            val sharePayload = DeepLinkRouter.parseShareIntent(intent)
            if (sharePayload != null) {
                if (currentBossActive) {
                    deferredSharePayload = sharePayload
                } else {
                    activeSharePayload = sharePayload
                }
                return@collect
            }
            val target = DeepLinkRouter.parseDeepLinkUri(intent.dataString) ?: return@collect
            if (currentBossActive) {
                deferredDeepLink = target
            } else {
                applyDeepLinkTarget(target)
            }
        }
    }

    LaunchedEffect(bossKeyActive, deferredDeepLink, deferredSharePayload) {
        val pending = deferredDeepLink
        val pendingShare = deferredSharePayload
        if (!bossKeyActive) {
            if (pendingShare != null) {
                deferredSharePayload = null
                activeSharePayload = pendingShare
            } else if (pending != null) {
                deferredDeepLink = null
                applyDeepLinkTarget(pending)
            }
        }
    }

    LaunchedEffect(updateState.status, updateState.latestRelease?.tagName, effectiveDisguise, bossKeyActive) {
        if (effectiveDisguise != AppDisguiseMode.NONE || bossKeyActive) return@LaunchedEffect
        val rel = updateState.latestRelease ?: return@LaunchedEffect
        val shouldPrompt =
            updateState.status == UpdateStatus.AVAILABLE ||
                updateState.status == UpdateStatus.READY_TO_INSTALL
        if (!shouldPrompt || rel.tagName == shownUpdateTag) return@LaunchedEffect
        shownUpdateTag = rel.tagName
        val message =
            if (updateState.status == UpdateStatus.READY_TO_INSTALL) {
                "新版本 v${rel.versionName} 已就绪"
            } else {
                "发现新版本 v${rel.versionName}"
            }
        val result =
            withTimeoutOrNull(4_000L) {
                snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = "查看",
                    duration = SnackbarDuration.Short,
                )
            }
        if (result == SnackbarResult.ActionPerformed) {
            pendingSettingsSubpage = "about"
            activeTab = "me"
        }
    }

    DisposableEffect(chatController) {
        chatController.onGroupReadAcknowledged = { gid, upTo ->
            scope.launch {
                var seenCount = 0
                notifs =
                    notifs.map { item ->
                        if (item.isUnread && item.isChatMessageNotif && item.gid == gid && (item.memeId ?: Long.MAX_VALUE) <= upTo) {
                            seenCount++
                            item.copy(unread = false)
                        } else {
                            item
                        }
                    }
                if (seenCount > 0) {
                    notifRequestSeq++
                    notifUnreadCount = (notifUnreadCount - seenCount).coerceAtLeast(0)
                }
            }
        }
        onDispose {
            chatController.onGroupReadAcknowledged = null
        }
    }

    CompositionLocalProvider(LocalCosmeticHttpClient provides api.okHttpClient) {
        Box(modifier = Modifier.fillMaxSize()) {
            BackHandler(
                enabled =
                    !bossKeyActive &&
                        effectiveDisguise == AppDisguiseMode.NONE &&
                        activeTab != "wall" &&
                        !showNotifsSheet &&
                        shellDetailMemeId == null &&
                        shellFullscreenImgUrl == null &&
                        !showLoginModal &&
                        webLinkModalUrl == null &&
                        !showPrivacySettingsSheet &&
                        !showDiscoverQuickRing &&
                        activeComposeRequest == null &&
                        activeSharePayload == null,
            ) {
                activeTab = "wall"
            }

            DoubleBackBossHandler(
                enabled =
                    !bossKeyActive &&
                        (effectiveDisguise != AppDisguiseMode.NONE || activeTab == "wall") &&
                        !WindowInsets.isImeVisible &&
                        !showNotifsSheet &&
                        shellDetailMemeId == null &&
                        shellFullscreenImgUrl == null &&
                        !showLoginModal &&
                        webLinkModalUrl == null &&
                        !showPrivacySettingsSheet &&
                        !showDiscoverQuickRing &&
                        activeComposeRequest == null &&
                        activeSharePayload == null,
                onTriggerBoss = {
                    if (privacyConfig.bossDoubleBack) {
                        onSetBossKeyActive(true)
                    } else {
                        (context as? Activity)?.moveTaskToBack(true)
                    }
                },
                onSingleBackTimeout = {
                    (context as? Activity)?.moveTaskToBack(true)
                },
            )

            when (effectiveDisguise) {
                AppDisguiseMode.FEISHU -> {
                    FeishuDisguiseScreen(
                        api = api,
                        chatController = chatController,
                        me = me,
                        themeMode = themeMode,
                        privacyConfig = privacyConfig,
                        privacyShieldEnabled = privacyShieldEnabled,
                        activeIconAlias = activeIconAlias,
                        onRequireLogin = { showLoginModal = true },
                        onToggleBlurAll = { enabled ->
                            onUpdatePrivacyConfig(privacyConfig.copy(blurAllEnabled = enabled))
                        },
                        onExitDisguise = { onChangeDisguise(AppDisguiseMode.NONE) },
                        onChangeDisguise = onChangeDisguise,
                        onChangeTheme = onChangeTheme,
                        onUpdatePrivacyConfig = onUpdatePrivacyConfig,
                        onTogglePrivacyShield = onTogglePrivacyShield,
                        onChangeIconAlias = onChangeIconAlias,
                        onLoggedOut = clearLoggedOutState,
                        onOpenUrl = { url -> openSmartRoute(url) },
                    )
                }

                AppDisguiseMode.LINUX_DO -> {
                    LinuxDoDisguiseScreen(
                        api = api,
                        chatController = chatController,
                        me = me,
                        themeMode = themeMode,
                        privacyConfig = privacyConfig,
                        privacyShieldEnabled = privacyShieldEnabled,
                        activeIconAlias = activeIconAlias,
                        onRequireLogin = { showLoginModal = true },
                        onExitDisguise = { onChangeDisguise(AppDisguiseMode.NONE) },
                        onChangeDisguise = onChangeDisguise,
                        onChangeTheme = onChangeTheme,
                        onUpdatePrivacyConfig = onUpdatePrivacyConfig,
                        onTogglePrivacyShield = onTogglePrivacyShield,
                        onChangeIconAlias = onChangeIconAlias,
                        onLoggedOut = clearLoggedOutState,
                        onOpenUrl = { url -> openSmartRoute(url) },
                    )
                }

                AppDisguiseMode.NONE -> {
                    var wallScrollDockHidden by remember { mutableStateOf(false) }
                    var chatDockHidden by remember { mutableStateOf(false) }

                    LaunchedEffect(activeTab) {
                        if (activeTab != "messages") {
                            chatController.isChatForegroundAtBottom = false
                            chatDockHidden = false
                        }
                        if (activeTab != "wall") {
                            wallScrollDockHidden = false
                        }
                    }

                    val isImeVisible = WindowInsets.isImeVisible
                    val hasNewDiscoverModule =
                        remember(modules) {
                            modules.any { it.isNewFromTopbar && !TopbarModuleScanner.isRetiredRoute(it.route) }
                        }
                    val hasUpdateDot =
                        effectiveDisguise == AppDisguiseMode.NONE &&
                            !bossKeyActive &&
                            (
                                updateState.status == UpdateStatus.AVAILABLE ||
                                    updateState.status == UpdateStatus.READY_TO_INSTALL
                            )

                    val showWallMoyuPill =
                        moyuConfig.showInWallHeader &&
                            effectiveDisguise == AppDisguiseMode.NONE &&
                            !bossKeyActive &&
                            moyuConfig.monthlySalary > 0.0

                    val onMessagesTabClick: () -> Unit = {
                        if (activeTab == "messages") {
                            val resolution =
                                resolveMessagesTabClickRequest(
                                    chatState = chatController.uiState.value,
                                    unreadCycleCursor = unreadCycleCursor,
                                )
                            unreadCycleCursor = resolution.nextUnreadCycleCursor
                            chatOpenRequest = resolution.request
                        } else {
                            activeTab = "messages"
                        }
                    }

                    val renderActiveTab = @Composable {
                        when (activeTab) {
                            "wall" ->
                                WallScreen(
                                    api = api,
                                    me = me,
                                    initialTag = wallTagArg,
                                    initialAuthor = wallAuthorArg,
                                    initialSeries = wallSeriesArg,
                                    initialDetailMemeId = wallMemeArg,
                                    notifUnreadCount = notifUnreadCount,
                                    openBrowseSettingsSignal = openBrowseSettingsSignal,
                                    openSeriesIndexSignal = openSeriesIndexSignal,
                                    scrollToTopSignal = wallScrollToTopSignal,
                                    externalRefreshSignal = wallRefreshSignal,
                                    onConsumeInitialArgs = {
                                        wallTagArg = null
                                        wallAuthorArg = null
                                        wallSeriesArg = null
                                        wallMemeArg = null
                                    },
                                    onOpenNotifications = { showNotifsSheet = true },
                                    onOpenUrl = { url -> openSmartRoute(url) },
                                    onOpenCompose = { req -> activeComposeRequest = req },
                                    onRequireLogin = { showLoginModal = true },
                                    onToggleBlurAll = { enabled ->
                                        onUpdatePrivacyConfig(privacyConfig.copy(blurAllEnabled = enabled))
                                    },
                                    moyuConfig = moyuConfig,
                                    showMoyuHeaderPill = showWallMoyuPill,
                                    onClickMoyuPill = {
                                        discoverInitialRoute = "/moyu"
                                        activeTab = "discover"
                                    },
                                    forceUnseenSignal = forceWallUnseenSignal,
                                    onDockScrollHideChanged = { hidden -> wallScrollDockHidden = hidden },
                                )

                            "messages" ->
                                ChatScreen(
                                    api = api,
                                    controller = chatController,
                                    me = me,
                                    hasFloatingDock = palette.isModernUi,
                                    onDockHideChanged = { hidden -> chatDockHidden = hidden },
                                    onToggleBlurAll = { enabled ->
                                        onUpdatePrivacyConfig(
                                            privacyConfig.copy(
                                                blurAllEnabled = enabled,
                                                blurDefaultsMigratedV1 = true,
                                            ),
                                        )
                                    },
                                    initialJump = pendingChatJump,
                                    onConsumeInitialJump = { pendingChatJump = null },
                                    onNavigateToMeme = { id ->
                                        wallMemeArg = id
                                        activeTab = "wall"
                                    },
                                    onNavigateToTag = { tag ->
                                        wallTagArg = tag
                                        activeTab = "wall"
                                    },
                                    onOpenUrl = { url -> openSmartRoute(url) },
                                    onRequireLogin = { showLoginModal = true },
                                    notifUnreadCount = notifUnreadCount,
                                    onOpenNotifications = { showNotifsSheet = true },
                                    openSessionRequest = chatOpenRequest,
                                    onConsumeOpenSessionRequest = { chatOpenRequest = null },
                                    onNavigateToAuthor = { uname ->
                                        wallTagArg = null
                                        wallSeriesArg = null
                                        wallAuthorArg = uname
                                        activeTab = "wall"
                                    },
                                    onOpenDiscoverRoute = { route ->
                                        openSmartRoute(route)
                                    },
                                    onConvertMessageToPost = { msg ->
                                        if (me == null) {
                                            showLoginModal = true
                                        } else {
                                            scope.launch {
                                                val files =
                                                    withContext(Dispatchers.IO) {
                                                        msg.allMedia.mapNotNull { media ->
                                                            val u = media.resolvedUrl
                                                            if (u.isNotBlank()) api.fetchCachedMediaFile(u)?.absolutePath else null
                                                        }
                                                    }
                                                val srcBody = msg.body.trim()
                                                val initContent =
                                                    buildString {
                                                        append("来源：群聊 @${msg.displayAuthor}")
                                                        if (srcBody.isNotBlank()) append("\n$srcBody")
                                                    }
                                                activeComposeRequest =
                                                    ComposeLaunchRequest(
                                                        triggerSeq = System.currentTimeMillis(),
                                                        initialGenre = ComposeGenre.IMAGE,
                                                        preStagedPaths = files,
                                                        initialContent = initContent,
                                                    )
                                            }
                                        }
                                    },
                                )

                            "discover" ->
                                HubScreen(
                                    api = api,
                                    me = me,
                                    modules = modules,
                                    initialModuleRoute = discoverInitialRoute,
                                    onConsumeInitialRoute = { discoverInitialRoute = null },
                                    onRefreshModules = {
                                        scope.launch { modules = api.scanDynamicTopbarModules() }
                                    },
                                    onRequireLogin = { showLoginModal = true },
                                    notifUnreadCount = notifUnreadCount,
                                    onOpenNotifications = { showNotifsSheet = true },
                                    onJumpUnseenWall = {
                                        forceWallUnseenSignal++
                                        activeTab = "wall"
                                    },
                                    chatController = chatController,
                                    effectiveDisguise = effectiveDisguise,
                                    bossKeyActive = bossKeyActive,
                                    todayStats = todayStats,
                                    moyuConfig = moyuConfig,
                                    onMoyuConfigUpdated = { moyuConfig = it },
                                    moyuForegroundSecFlow = moyuForegroundSecFlow,
                                    onResetMoyuForeground = {
                                        moyuForegroundSecFlow.value = 0L
                                        scope.launch { api.putPref(KV_MOYU_FG_SEC, "0") }
                                    },
                                    onPinnedIdsChanged = { pinnedHubIds = it },
                                    onJumpToGroupChat = { gid ->
                                        chatOpenRequest = ChatOpenSessionRequest(mode = "group", groupId = gid)
                                        activeTab = "messages"
                                    },
                                    onNavigateToAuthor = { uname ->
                                        wallTagArg = null
                                        wallSeriesArg = null
                                        wallAuthorArg = uname
                                        activeTab = "wall"
                                    },
                                    onNavigateToMeme = { id ->
                                        wallMemeArg = id
                                        activeTab = "wall"
                                    },
                                    onNavigateToTag = { tag ->
                                        wallAuthorArg = null
                                        wallSeriesArg = null
                                        wallTagArg = tag
                                        activeTab = "wall"
                                    },
                                    onOpenSeriesIndex = {
                                        openSeriesIndexSignal++
                                        activeTab = "wall"
                                    },
                                )

                            "me" ->
                                MeScreen(
                                    api = api,
                                    updateController = app.updateController,
                                    me = me,
                                    themeMode = themeMode,
                                    uiStyle = uiStyle,
                                    accentConfig = accentConfig,
                                    privacyConfig = privacyConfig,
                                    privacyShieldEnabled = privacyShieldEnabled,
                                    pauseCosmeticAnimations = pauseCosmeticAnimations,
                                    activeIconAlias = activeIconAlias,
                                    notifUnreadCount = notifUnreadCount,
                                    onOpenNotifications = { showNotifsSheet = true },
                                    onChangeTheme = onChangeTheme,
                                    onChangeUiStyle = onChangeUiStyle,
                                    onChangeAccentConfig = onChangeAccentConfig,
                                    onChangeDisguise = onChangeDisguise,
                                    onUpdatePrivacyConfig = onUpdatePrivacyConfig,
                                    onTogglePrivacyShield = onTogglePrivacyShield,
                                    onTogglePauseCosmeticAnimations = onTogglePauseCosmeticAnimations,
                                    onChangeIconAlias = onChangeIconAlias,
                                    onRequireLogin = { showLoginModal = true },
                                    onLoggedOut = clearLoggedOutState,
                                    onOpenMeme = { id -> shellDetailMemeId = id },
                                    onNavigateToAuthor = { uname ->
                                        wallTagArg = null
                                        wallSeriesArg = null
                                        wallAuthorArg = uname
                                        activeTab = "wall"
                                    },
                                    onOpenWebRoute = { route, title ->
                                        openSmartRoute(route, title)
                                    },
                                    onOpenNotifSettings = {
                                        openNotifPrefsDirectly = true
                                        showNotifsSheet = true
                                    },
                                    initialSettingsSubpage = pendingSettingsSubpage,
                                    onConsumeSettingsSubpage = { pendingSettingsSubpage = null },
                                    onRefreshMe = { bootstrapSession(force = true) },
                                    chatController = chatController,
                                    effectiveDisguise = effectiveDisguise,
                                    bossKeyActive = bossKeyActive,
                                )
                        }
                    }

                    if (palette.isModernUi) {
                        val showDock = !isImeVisible && !wallScrollDockHidden && !(activeTab == "messages" && chatDockHidden)
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(palette.bg),
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                renderActiveTab()
                            }

                            ModernShellNetworkStrip(
                                api = api,
                                startupGraceElapsed = startupGraceElapsed,
                                showDock = showDock,
                                palette = palette,
                                modifier = Modifier.align(Alignment.BottomCenter),
                                onOpenNetworkSettings = {
                                    pendingSettingsSubpage = "network"
                                    activeTab = "me"
                                },
                            )

                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(bottom = if (showDock) 80.dp else 14.dp),
                            )

                            AnimatedVisibility(
                                visible = showDock,
                                enter = slideInVertically { it * 2 } + fadeIn(),
                                exit = slideOutVertically { it * 2 } + fadeOut(),
                                modifier = Modifier.align(Alignment.BottomCenter),
                            ) {
                                Surface(
                                    color = palette.glassSurface,
                                    shape = CircleShape,
                                    shadowElevation = if (palette.isDark) 16.dp else 10.dp,
                                    modifier =
                                        Modifier
                                            .navigationBarsPadding()
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                            .widthIn(max = 400.dp)
                                            .fillMaxWidth()
                                            .height(58.dp)
                                            .border(1.dp, palette.glassBorder, CircleShape),
                                ) {
                                    Row(
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 6.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        ModernCapsuleDockItem(
                                            modifier = Modifier.weight(1f),
                                            selected = activeTab == "wall",
                                            icon = Icons.Rounded.Collections,
                                            label = "图廊",
                                            palette = palette,
                                            onClick = {
                                                if (activeTab == "wall") {
                                                    wallScrollToTopSignal++
                                                } else {
                                                    activeTab = "wall"
                                                }
                                            },
                                            onLongClick = {
                                                activeTab = "wall"
                                                openBrowseSettingsSignal++
                                            },
                                        )
                                        ModernMessagesDockItem(
                                            modifier = Modifier.weight(1f),
                                            selected = activeTab == "messages",
                                            chatController = chatController,
                                            palette = palette,
                                            onClick = onMessagesTabClick,
                                        )
                                        ModernCapsuleDockItem(
                                            modifier = Modifier.weight(1f),
                                            selected = activeTab == "discover",
                                            icon = Icons.Rounded.Explore,
                                            label = "发现",
                                            showDot = hasNewDiscoverModule,
                                            dotColor = palette.badge,
                                            palette = palette,
                                            onLongClick = { showDiscoverQuickRing = true },
                                            onClick = { activeTab = "discover" },
                                        )
                                        ModernCapsuleDockItem(
                                            modifier = Modifier.weight(1f),
                                            selected = activeTab == "me",
                                            icon = Icons.Rounded.Person,
                                            label = "我的",
                                            showDot = hasUpdateDot,
                                            dotColor = palette.primary,
                                            palette = palette,
                                            onClick = { activeTab = "me" },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Scaffold(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(palette.bg),
                            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                            topBar = {
                                Surface(
                                    color = palette.surface,
                                    modifier = Modifier.statusBarsPadding(),
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        ClassicShellNetworkStrip(
                                            api = api,
                                            startupGraceElapsed = startupGraceElapsed,
                                            palette = palette,
                                            onOpenNetworkSettings = {
                                                pendingSettingsSubpage = "network"
                                                activeTab = "me"
                                            },
                                        )
                                    }
                                }
                            },
                            bottomBar = {
                                if (!isImeVisible) {
                                    Surface(
                                        color = palette.surface,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(modifier = Modifier.navigationBarsPadding()) {
                                            HorizontalDivider(color = palette.line)
                                            Row(
                                                modifier =
                                                    Modifier
                                                        .fillMaxWidth()
                                                        .height(ForHappyDimens.bottomBarHeight),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                CompactBottomBarItem(
                                                    modifier = Modifier.weight(1f),
                                                    selected = activeTab == "wall",
                                                    icon = Icons.Rounded.Collections,
                                                    label = "图廊",
                                                    palette = palette,
                                                    onClick = {
                                                        if (activeTab == "wall") {
                                                            wallScrollToTopSignal++
                                                        } else {
                                                            activeTab = "wall"
                                                        }
                                                    },
                                                    onLongClick = {
                                                        activeTab = "wall"
                                                        openBrowseSettingsSignal++
                                                    },
                                                )
                                                ClassicMessagesBottomBarItem(
                                                    modifier = Modifier.weight(1f),
                                                    selected = activeTab == "messages",
                                                    chatController = chatController,
                                                    palette = palette,
                                                    onClick = onMessagesTabClick,
                                                )
                                                CompactBottomBarItem(
                                                    modifier = Modifier.weight(1f),
                                                    selected = activeTab == "discover",
                                                    icon = Icons.Rounded.Explore,
                                                    label = "发现",
                                                    showDot = hasNewDiscoverModule,
                                                    dotColor = palette.badge,
                                                    palette = palette,
                                                    onLongClick = { showDiscoverQuickRing = true },
                                                    onClick = { activeTab = "discover" },
                                                )
                                                CompactBottomBarItem(
                                                    modifier = Modifier.weight(1f),
                                                    selected = activeTab == "me",
                                                    icon = Icons.Rounded.Person,
                                                    label = "我的",
                                                    showDot = hasUpdateDot,
                                                    dotColor = palette.primary,
                                                    palette = palette,
                                                    onClick = { activeTab = "me" },
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                        ) { innerPadding ->
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(innerPadding)
                                        .consumeWindowInsets(innerPadding),
                            ) {
                                renderActiveTab()
                            }
                        }
                    }
                }
            }

            // Non-destructive Z5 Boss Cloud Doc cover (preserves underlying scroll/input state)
            if (bossKeyActive) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                                role = Role.Button,
                            ),
                ) {
                    BossDocScreen(
                        longPressTitleEnabled = privacyConfig.bossExitLongPressTitle,
                        tapCollabFiveEnabled = privacyConfig.bossExitTapCollabFive,
                        doubleBackExitEnabled = privacyConfig.bossDoubleBack,
                        hapticEnabled = privacyConfig.stealthHapticFeedback,
                        api = api,
                        onExit = { onSetBossKeyActive(false) },
                    )
                }
            }
        }

        if (!bossKeyActive && showPrivacySettingsSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showPrivacySettingsSheet = false },
                sheetState = sheetState,
                containerColor = palette.bg,
                dragHandle = null,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.86f)
                            .navigationBarsPadding(),
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(palette.surface)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("伪装与隐私设置", color = palette.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { showPrivacySettingsSheet = false }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = palette.muted)
                        }
                    }
                    HorizontalDivider(color = palette.line)
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                    ) {
                        PrivacyStealthSettingsContent(
                            themeMode = themeMode,
                            uiStyle = uiStyle,
                            privacyConfig = privacyConfig,
                            privacyShieldEnabled = privacyShieldEnabled,
                            activeIconAlias = activeIconAlias,
                            onChangeTheme = onChangeTheme,
                            onChangeDisguise = { next ->
                                onChangeDisguise(next)
                                showPrivacySettingsSheet = false
                            },
                            onUpdatePrivacyConfig = onUpdatePrivacyConfig,
                            onTogglePrivacyShield = onTogglePrivacyShield,
                            onChangeIconAlias = onChangeIconAlias,
                        )
                    }
                }
            }
        }

        if (!bossKeyActive && showNotifsSheet && me != null) {
            NotificationsSheet(
                api = api,
                items = notifs,
                unreadCount = notifUnreadCount,
                loading = notifsLoading,
                notifPrefs = me?.notifPrefs.orEmpty(),
                onRefresh = { refreshNotifs() },
                onMarkAllRead = { markAllNotificationsRead() },
                onMarkItemRead = { item -> markSingleNotificationRead(item) },
                onUpdatePref = { key, enabled ->
                    val prevPrefs = me?.notifPrefs.orEmpty()
                    me = me?.copy(notifPrefs = prevPrefs + (key to enabled))
                    scope.launch {
                        val updated = api.updateNotifPref(key, enabled)
                        if (updated != null) {
                            me = me?.copy(notifPrefs = updated)
                            refreshNotifs()
                        } else {
                            me = me?.copy(notifPrefs = prevPrefs)
                        }
                    }
                },
                onOpenMeme = { memeId -> shellDetailMemeId = memeId },
                onOpenChat = { gid, msgId ->
                    pendingChatJump =
                        ChatNotificationJump(
                            groupId = gid,
                            messageId = msgId,
                            triggerSeq = ++chatJumpSeq,
                        )
                    activeTab = "messages"
                },
                onNavigateHub = { activeTab = "discover" },
                onOpenUrl = { url -> openSmartRoute(url) },
                onDismiss = {
                    showNotifsSheet = false
                    openNotifPrefsDirectly = false
                },
                siteNotices = siteNotices,
                dismissedNoticeIds = dismissedNoticeIds,
                onDismissNotice = { nid ->
                    val next = dismissedNoticeIds + nid
                    dismissedNoticeIds = next
                    scope.launch {
                        api.putPref(
                            "ui.dismissed_notice_ids",
                            ForHappyJson.encodeToString(ListSerializer(Long.serializer()), next.toList().takeLast(50)),
                        )
                    }
                },
                onToggleItemReadLocal = { target ->
                    if (target.isUnread) {
                        markSingleNotificationRead(target)
                    } else {
                        notifs = notifs.map { if (it.matchesSameItem(target)) it.copy(unread = true) else it }
                        notifUnreadCount = (notifUnreadCount + 1).coerceAtLeast(1)
                    }
                },
                onOpenPetsRoute = {
                    discoverInitialRoute = "/pets"
                    activeTab = "discover"
                },
                initialShowSettings = openNotifPrefsDirectly,
            )
        }

        if (!bossKeyActive) {
            shellDetailMemeId?.let { memeId ->
                MemeDetailModal(
                    memeId = memeId,
                    api = api,
                    me = me,
                    onRequireLogin = { showLoginModal = true },
                    onDismiss = { shellDetailMemeId = null },
                    onOpenImageFullscreen = { url -> shellFullscreenImgUrl = url },
                    onTagClick = { tag ->
                        shellDetailMemeId = null
                        wallAuthorArg = null
                        wallSeriesArg = null
                        wallTagArg = tag
                        activeTab = "wall"
                    },
                    onAuthorClick = { uname ->
                        shellDetailMemeId = null
                        wallTagArg = null
                        wallSeriesArg = null
                        wallAuthorArg = uname
                        activeTab = "wall"
                    },
                    onOpenUrl = { url -> openSmartRoute(url) },
                    onOpenEditWorkbench = { targetMeme ->
                        shellDetailMemeId = null
                        activeComposeRequest =
                            ComposeLaunchRequest(
                                triggerSeq = System.currentTimeMillis(),
                                editingMeme = targetMeme,
                            )
                    },
                    onStateUpdated = {},
                )
            }

            activeSharePayload?.let { sharePayload ->
                val shareGroups by remember(chatController) {
                    chatController.uiState
                        .map { it.groups }
                        .distinctUntilChanged()
                }.collectAsState(initial = chatController.uiState.value.groups)
                SystemShareTargetSheet(
                    context = context,
                    api = api,
                    me = me,
                    payload = sharePayload,
                    disguiseMode = effectiveDisguise,
                    groups = shareGroups,
                    onRequireLogin = { showLoginModal = true },
                    onOpenComposeForShare = { req ->
                        activeComposeRequest = req
                    },
                    onSentToGroup = { gid ->
                        chatOpenRequest =
                            ChatOpenSessionRequest(
                                mode = "group",
                                groupId = gid,
                            )
                        activeTab = "messages"
                    },
                    onSentToDm = { tid ->
                        chatOpenRequest =
                            ChatOpenSessionRequest(
                                mode = "dm",
                                dmThreadId = tid,
                            )
                        activeTab = "messages"
                    },
                    onDismiss = { activeSharePayload = null },
                )
            }

            activeComposeRequest?.let { req ->
                ComposeWorkbench(
                    db = app.db,
                    api = api,
                    me = me,
                    launchRequest = req,
                    onPublished = { publishedIds ->
                        wallRefreshSignal++
                        val firstId = publishedIds.firstOrNull()
                        if (firstId != null && effectiveDisguise == AppDisguiseMode.NONE) {
                            scope.launch {
                                val msg =
                                    if (publishedIds.size > 1) {
                                        "已发布 ${publishedIds.size} 帖（No.$firstId 等）"
                                    } else {
                                        "已发布 No.$firstId"
                                    }
                                val res =
                                    snackbarHostState.showSnackbar(
                                        message = msg,
                                        actionLabel = "查看",
                                        duration = SnackbarDuration.Short,
                                    )
                                if (res == SnackbarResult.ActionPerformed) {
                                    shellDetailMemeId = firstId
                                }
                            }
                        }
                    },
                    onEdited = {
                        wallRefreshSignal++
                    },
                    onRequireLogin = { showLoginModal = true },
                    onDismiss = { activeComposeRequest = null },
                )
            }

            shellFullscreenImgUrl?.let { url ->
                FullscreenMediaOverlay(
                    imageUrl = url,
                    api = api,
                    onDismiss = { shellFullscreenImgUrl = null },
                )
            }

            if (showLoginModal) {
                Dialog(
                    onDismissRequest = { showLoginModal = false },
                    properties = FullscreenDialogProperties,
                ) {
                    ConfigureFullscreenDialogWindow(darkStatusIcons = !palette.isDark)
                    DialogBackOwnerScope {
                        LoginWebSheet(
                            api = api,
                            onAuthenticated = {
                                showLoginModal = false
                                bootstrapSession(force = true)
                            },
                            onDismiss = { showLoginModal = false },
                        )
                    }
                }
            }

            if (showDiscoverQuickRing) {
                val catalog = remember(modules) { resolveHubCatalog(modules) }
                val quickItems =
                    remember(catalog, pinnedHubIds) {
                        val map = catalog.associateBy { it.id }
                        val resolved = pinnedHubIds.mapNotNull { map[it] }
                        (resolved.ifEmpty { catalog }).take(4)
                    }
                AlertDialog(
                    onDismissRequest = { showDiscoverQuickRing = false },
                    containerColor = palette.surface,
                    titleContentColor = palette.text,
                    textContentColor = palette.text,
                    title = { Text("快捷入口 · 前4个常用", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            quickItems.forEach { entry ->
                                Surface(
                                    color = palette.surface2,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable(role = Role.Button) {
                                                showDiscoverQuickRing = false
                                                discoverInitialRoute = entry.route
                                                activeTab = "discover"
                                            },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = entry.icon,
                                            contentDescription = null,
                                            tint = palette.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(entry.label, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                            Text(entry.subtitle, color = palette.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text("打开 ›", color = palette.primary, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showDiscoverQuickRing = false }) { Text("关闭") }
                    },
                )
            }

            webLinkModalUrl?.let { url ->
                Dialog(
                    onDismissRequest = {
                        webLinkModalUrl = null
                        webLinkModalTitle = null
                    },
                    properties = FullscreenDialogProperties,
                ) {
                    ConfigureFullscreenDialogWindow(darkStatusIcons = !palette.isDark)
                    DialogBackOwnerScope {
                        Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
                            ShelllessWebScreen(
                                route = url,
                                title =
                                    webLinkModalTitle?.takeIf { it.isNotBlank() }
                                        ?: url.removePrefix("https://").removePrefix("http://"),
                                cookieJar = api.cookieJar,
                                assetCache = api.webAssetCache,
                                showCompactBar = false,
                                floatingCapsule = true,
                                pausedOverlay = currentBossActive,
                                onExit = {
                                    webLinkModalUrl = null
                                    webLinkModalTitle = null
                                },
                                api = api,
                                chatController = chatController,
                                me = me,
                                onRequireLogin = { showLoginModal = true },
                                onJumpToGroupChat = { gid ->
                                    webLinkModalUrl = null
                                    webLinkModalTitle = null
                                    chatOpenRequest = ChatOpenSessionRequest(mode = "group", groupId = gid)
                                    activeTab = "messages"
                                },
                                onNavigateToAuthor = { uname ->
                                    webLinkModalUrl = null
                                    webLinkModalTitle = null
                                    wallTagArg = null
                                    wallSeriesArg = null
                                    wallAuthorArg = uname
                                    activeTab = "wall"
                                },
                                onNavigateToMeme = { memeId ->
                                    webLinkModalUrl = null
                                    webLinkModalTitle = null
                                    wallMemeArg = memeId
                                    activeTab = "wall"
                                },
                                onNavigateToTag = { tag ->
                                    webLinkModalUrl = null
                                    webLinkModalTitle = null
                                    wallAuthorArg = null
                                    wallSeriesArg = null
                                    wallTagArg = tag
                                    activeTab = "wall"
                                },
                                onOpenWealthRank = {
                                    webLinkModalUrl = null
                                    webLinkModalTitle = null
                                    if (me == null) showLoginModal = true else showShellWealthRank = true
                                },
                            )
                        }
                    }
                }
            }

            if (showShellWealthRank && !currentBossActive) {
                WealthRankDialog(
                    api = api,
                    onNavigateToAuthor = { uname ->
                        showShellWealthRank = false
                        wallTagArg = null
                        wallSeriesArg = null
                        wallAuthorArg = uname
                        activeTab = "wall"
                    },
                    onDismiss = { showShellWealthRank = false },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ModernCapsuleDockItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    palette: ForHappyPalette,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0,
    badgeIsMention: Boolean = false,
    showDot: Boolean = false,
    dotColor: Color = palette.badge,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val fg = if (selected) palette.primary else palette.muted
    val pillBg =
        if (selected) {
            palette.primary.copy(alpha = if (palette.isDark) 0.20f else 0.13f)
        } else {
            Color.Transparent
        }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier =
            modifier
                .fillMaxHeight()
                .forHappyTabSemantics(
                    label = label,
                    selected = selected,
                    badgeCount = badgeCount,
                    badgeIsMention = badgeIsMention,
                    showDot = showDot,
                ).combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Tab,
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .clip(CircleShape)
                    .background(pillBg),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            DockIconBadge(
                icon = icon,
                tint = fg,
                iconSize = 21.dp,
                badgeCount = badgeCount,
                badgeIsMention = badgeIsMention,
                showDot = showDot,
                dotColor = dotColor,
                palette = palette,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                color = fg,
                fontSize = if (selected) 11.sp else 10.5.sp,
                lineHeight = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
            )
        }
    }
}

@Composable
private fun DockIconBadge(
    icon: ImageVector,
    tint: Color,
    iconSize: androidx.compose.ui.unit.Dp,
    badgeCount: Int,
    badgeIsMention: Boolean,
    showDot: Boolean,
    dotColor: Color,
    palette: ForHappyPalette,
) {
    Box(contentAlignment = Alignment.TopEnd) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
        if (badgeCount > 0 || badgeIsMention) {
            val badgeBg = if (badgeIsMention) palette.danger else palette.badge
            val text = formatMentionOrCountBadge(badgeCount, badgeIsMention)
            ForHappyCountBadge(
                text = text,
                containerColor = badgeBg,
                minSize = 15.dp,
                fontSize = 9.5.sp,
                horizontalPadding = if (text.length <= 1) 0.dp else 4.5.dp,
                modifier = Modifier.offset(x = 9.dp, y = (-4).dp),
            )
        } else if (showDot) {
            Box(
                modifier =
                    Modifier
                        .offset(x = 3.dp, y = (-2).dp)
                        .size(6.5.dp)
                        .clip(CircleShape)
                        .background(dotColor),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactBottomBarItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    palette: ForHappyPalette,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0,
    badgeIsMention: Boolean = false,
    showDot: Boolean = false,
    dotColor: Color = palette.badge,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val fg = if (selected) palette.primary else palette.muted
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier =
            modifier
                .fillMaxHeight()
                .forHappyTabSemantics(
                    label = label,
                    selected = selected,
                    badgeCount = badgeCount,
                    badgeIsMention = badgeIsMention,
                    showDot = showDot,
                ).combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Tab,
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        DockIconBadge(
            icon = icon,
            tint = fg,
            iconSize = 22.dp,
            badgeCount = badgeCount,
            badgeIsMention = badgeIsMention,
            showDot = showDot,
            dotColor = dotColor,
            palette = palette,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
        )
    }
}

@Composable
private fun ModernShellNetworkStrip(
    api: ForHappyApiClient,
    startupGraceElapsed: Boolean,
    showDock: Boolean,
    palette: ForHappyPalette,
    onOpenNetworkSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bannerState by remember(api.rustNetManager) {
        api.rustNetManager.status.toShellNetworkBannerState()
    }.collectAsState(
        initial =
            api.rustNetManager.status.value
                .toShellNetworkBannerState(),
    )

    if (!bannerState.shouldShow(startupGraceElapsed)) return
    val netFail = bannerState.isFailure
    Surface(
        color = palette.surfaceRaised,
        shape = CircleShape,
        shadowElevation = 8.dp,
        modifier =
            modifier
                .navigationBarsPadding()
                .padding(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = if (showDock) 80.dp else 14.dp,
                ).border(1.dp, palette.glassBorder, CircleShape)
                .clickable(role = Role.Tab) { onOpenNetworkSettings() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (netFail) palette.danger else palette.gold),
            )
            Text(
                text = if (netFail) "网络连接失败 · 点按查看" else "网络连接中…",
                color = if (netFail) palette.danger else palette.text,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Surface(
                color = palette.primaryContainer,
                shape = CircleShape,
                modifier =
                    Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            if (api.rustNetManager.status.value.running) {
                                api.rustNetManager.triggerReselect()
                            } else {
                                api.rustNetManager.start()
                            }
                        },
            ) {
                Text(
                    text = "重试",
                    color = palette.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun ClassicShellNetworkStrip(
    api: ForHappyApiClient,
    startupGraceElapsed: Boolean,
    palette: ForHappyPalette,
    onOpenNetworkSettings: () -> Unit,
) {
    val bannerState by remember(api.rustNetManager) {
        api.rustNetManager.status.toShellNetworkBannerState()
    }.collectAsState(
        initial =
            api.rustNetManager.status.value
                .toShellNetworkBannerState(),
    )

    if (!bannerState.shouldShow(startupGraceElapsed)) return
    val netFail = bannerState.isFailure
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(ForHappyDimens.inlineBannerHeight)
                .background(palette.surface2)
                .clickable(role = Role.Tab) { onOpenNetworkSettings() }
                .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (netFail) "网络连接失败 · 点按查看" else "网络连接中…",
            color = if (netFail) palette.danger else palette.muted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "重试",
            color = palette.primary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button) {
                        if (api.rustNetManager.status.value.running) {
                            api.rustNetManager.triggerReselect()
                        } else {
                            api.rustNetManager.start()
                        }
                    }.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
    HorizontalDivider(color = palette.line)
}

@Composable
private fun ModernMessagesDockItem(
    selected: Boolean,
    chatController: ChatSessionController,
    palette: ForHappyPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val badgeState by remember(chatController) {
        chatController.uiState.toUnreadBadgeState()
    }.collectAsState(initial = chatController.uiState.value.toUnreadBadgeState())

    ModernCapsuleDockItem(
        modifier = modifier,
        selected = selected,
        icon = Icons.AutoMirrored.Rounded.Chat,
        label = "消息",
        badgeCount = badgeState.totalUnreadCount,
        badgeIsMention = badgeState.hasUnreadMention,
        palette = palette,
        onClick = onClick,
    )
}

@Composable
private fun ClassicMessagesBottomBarItem(
    selected: Boolean,
    chatController: ChatSessionController,
    palette: ForHappyPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val badgeState by remember(chatController) {
        chatController.uiState.toUnreadBadgeState()
    }.collectAsState(initial = chatController.uiState.value.toUnreadBadgeState())

    CompactBottomBarItem(
        modifier = modifier,
        selected = selected,
        icon = Icons.AutoMirrored.Rounded.Chat,
        label = "消息",
        badgeCount = badgeState.totalUnreadCount,
        badgeIsMention = badgeState.hasUnreadMention,
        palette = palette,
        onClick = onClick,
    )
}
