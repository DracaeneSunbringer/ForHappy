package com.jinhuan.forhappy.ui.web

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.jinhuan.forhappy.core.chat.ChatRichTextParser
import com.jinhuan.forhappy.core.chat.ChatSessionController
import com.jinhuan.forhappy.core.model.MeUser
import com.jinhuan.forhappy.core.model.NovelExcerptSpec
import com.jinhuan.forhappy.core.navigation.StealthExemptionGate
import com.jinhuan.forhappy.core.network.api.ForHappyApiClient
import com.jinhuan.forhappy.core.network.cookie.CookieSyncBridge
import com.jinhuan.forhappy.core.network.cookie.PersistentCookieJar
import com.jinhuan.forhappy.core.network.media.WebAssetCacheManager
import com.jinhuan.forhappy.ui.chat.ChatScreen
import com.jinhuan.forhappy.ui.components.ForHappyTextField
import com.jinhuan.forhappy.ui.theme.LocalForHappyPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Shellless WebView container routed through [WebAssetCacheManager] (Rust ECH+H2 gateway):
 * - Injects CSS hiding website chrome (`.topbar`, `.mobile-nav`, `.site-footer`, `.pet-dock`)
 * - Optional auto-fading floating capsule bar (`3s`) with pull/tap reveal at top edge
 * - Canvas bottom-200dp edge gesture exclusion for game canvases (`/pets`, `/arcade`, `/slime`)
 * - Immediate `onPause` + audio silence when backgrounded or covered by Boss Cloud Doc
 * - Novel Reader native bottom collaboration bar (`💬 群聊` half-sheet, `✂ 摘录分享`, `☰ 目录`)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ShelllessWebScreen(
    route: String,
    title: String,
    cookieJar: PersistentCookieJar,
    assetCache: WebAssetCacheManager,
    modifier: Modifier = Modifier,
    showCompactBar: Boolean = true,
    onCookiesSynced: (() -> Unit)? = null,
    floatingCapsule: Boolean = false,
    pausedOverlay: Boolean = false,
    isPinnedToHub: Boolean = false,
    onTogglePinToHub: (() -> Unit)? = null,
    onExit: (() -> Unit)? = null,
    onOpenChatDrawer: (() -> Unit)? = null,
    api: ForHappyApiClient? = null,
    chatController: ChatSessionController? = null,
    me: MeUser? = null,
    onRequireLogin: () -> Unit = {},
    onJumpToGroupChat: ((groupId: Long) -> Unit)? = null,
    onNavigateToAuthor: ((String) -> Unit)? = null,
    onNavigateToMeme: ((Long) -> Unit)? = null,
    onNavigateToTag: ((String) -> Unit)? = null,
    onOpenWealthRank: (() -> Unit)? = null,
) {
    val palette = LocalForHappyPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val cleanRoute = remember(route) { route.trim() }
    val actionTag =
        remember(cleanRoute) {
            cleanRoute.substringAfter('#', "").takeIf { it.startsWith("fh-") }
        }
    val safeTargetUrl =
        remember(cleanRoute) {
            WebSecurityPolicies.resolveShelllessTargetUrl(cleanRoute)
        }
    val targetUrl = safeTargetUrl.orEmpty()

    var currentWebUrl by remember(targetUrl) { mutableStateOf(targetUrl) }
    var receivedPageTitle by remember(targetUrl, title) { mutableStateOf<String?>(null) }
    val displayTitle =
        remember(receivedPageTitle, title) {
            WebAccessibilityHelpers.sanitizeWebPageTitle(receivedPageTitle, title)
        }
    var webLoadError by remember(targetUrl) { mutableStateOf<String?>(null) }
    var pendingExternalUri by remember { mutableStateOf<Uri?>(null) }
    val parsedUri = remember(currentWebUrl) { runCatching { Uri.parse(currentWebUrl) }.getOrNull() }
    val effectivePath =
        remember(parsedUri) {
            val p = parsedUri?.path?.ifBlank { "/" } ?: "/"
            if (p.length > 1) p.trimEnd('/') else p
        }
    val isModalHostPage =
        remember(effectivePath, actionTag) {
            effectivePath == "/me" && actionTag != null
        }
    val isPetsCanvas =
        remember(effectivePath) {
            effectivePath == "/pets" || effectivePath.startsWith("/pets/")
        }
    val isNovelReader =
        remember(effectivePath) {
            effectivePath.startsWith("/novels/") &&
                !effectivePath.startsWith("/novels/studio") &&
                effectivePath.removePrefix("/novels/").trim('/').isNotEmpty()
        }

    val latestOnExit by rememberUpdatedState(onExit)
    val latestOnJumpToGroupChat by rememberUpdatedState(onJumpToGroupChat)
    val latestOnNavigateToAuthor by rememberUpdatedState(onNavigateToAuthor)
    val latestOnNavigateToMeme by rememberUpdatedState(onNavigateToMeme)
    val latestOnNavigateToTag by rememberUpdatedState(onNavigateToTag)
    val latestOnOpenWealthRank by rememberUpdatedState(onOpenWealthRank)

    var progress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }

    var capsuleVisible by remember { mutableStateOf(true) }
    var capsulePinned by remember { mutableStateOf(false) }
    var lastInteractMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showNovelChatDrawer by remember { mutableStateOf(false) }
    var pendingExcerpt by remember { mutableStateOf<NovelExcerptSpec?>(null) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    var isAccessibilityActive by remember(context) {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        mutableStateOf(am != null && (am.isEnabled || am.isTouchExplorationEnabled))
    }

    DisposableEffect(context) {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        if (am == null) {
            onDispose {}
        } else {
            fun syncAccessibilityState() {
                isAccessibilityActive = am.isEnabled || am.isTouchExplorationEnabled
            }
            syncAccessibilityState()
            val stateListener = AccessibilityManager.AccessibilityStateChangeListener { syncAccessibilityState() }
            val touchListener = AccessibilityManager.TouchExplorationStateChangeListener { syncAccessibilityState() }
            am.addAccessibilityStateChangeListener(stateListener)
            am.addTouchExplorationStateChangeListener(touchListener)
            onDispose {
                am.removeAccessibilityStateChangeListener(stateListener)
                am.removeTouchExplorationStateChangeListener(touchListener)
            }
        }
    }

    LaunchedEffect(isAccessibilityActive, capsulePinned) {
        if (isAccessibilityActive || capsulePinned) {
            capsuleVisible = true
        }
    }

    // Auto-fade floating capsule after 3s idle unless TalkBack/accessibility is active or bar is pinned
    LaunchedEffect(floatingCapsule, lastInteractMs, capsuleVisible, showOverflowMenu, isAccessibilityActive, capsulePinned) {
        if (WebAccessibilityHelpers.shouldAutoHideFloatingCapsule(
                floatingCapsule = floatingCapsule,
                capsuleVisible = capsuleVisible,
                showOverflowMenu = showOverflowMenu,
                isAccessibilityActive = isAccessibilityActive,
                isCapsulePinned = capsulePinned,
            )
        ) {
            delay(3_000L)
            capsuleVisible = false
        }
    }

    LaunchedEffect(statusNotice, isAccessibilityActive) {
        if (statusNotice != null) {
            delay(WebAccessibilityHelpers.statusNoticeDismissDelayMs(isAccessibilityActive))
            statusNotice = null
        }
    }

    fun handleBackNavigation() {
        when {
            showOverflowMenu -> showOverflowMenu = false
            showNovelChatDrawer -> showNovelChatDrawer = false
            pendingExcerpt != null -> pendingExcerpt = null
            else -> {
                val wv = webViewRef
                if (wv == null) {
                    onExit?.invoke()
                } else {
                    wv.evaluateJavascript(
                        "(function(){var ds=Array.prototype.slice.call(document.querySelectorAll('dialog[open]'));if(ds.length){var d=ds[ds.length-1];try{d.close();}catch(e){d.removeAttribute('open');}return 'closed';}return 'none';})()",
                    ) { res ->
                        if (res != null && res.contains("closed")) {
                            return@evaluateJavascript
                        }
                        if (wv.canGoBack()) {
                            wv.goBack()
                        } else {
                            onExit?.invoke()
                        }
                    }
                }
            }
        }
    }

    BackHandler(enabled = showOverflowMenu || showNovelChatDrawer || pendingExcerpt != null || canGoBack || onExit != null) {
        handleBackNavigation()
    }

    // Pause WebView + HTML5/WebAudio immediately when Boss Key activates or activity backgrounds
    fun pauseWebMediaAndTimers(wv: WebView?) {
        wv ?: return
        wv.onPause()
        wv.pauseTimers()
        wv.evaluateJavascript(
            "try{document.querySelectorAll('audio,video').forEach(function(e){e.pause();});}catch(err){}",
            null,
        )
    }

    LaunchedEffect(pausedOverlay, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (pausedOverlay) {
            pauseWebMediaAndTimers(wv)
        } else {
            wv.onResume()
            wv.resumeTimers()
        }
    }

    DisposableEffect(lifecycleOwner, pausedOverlay) {
        val observer =
            LifecycleEventObserver { _, event ->
                val wv = webViewRef
                when (event) {
                    Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> pauseWebMediaAndTimers(wv)
                    Lifecycle.Event.ON_RESUME ->
                        if (!pausedOverlay) {
                            wv?.onResume()
                            wv?.resumeTimers()
                        }
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            CookieSyncBridge.pullFromWebViewToJar(cookieJar)
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    val statusBarTopDp =
        WindowInsets.statusBars
            .asPaddingValues()
            .calculateTopPadding()
            .value
            .toInt()
    val navBarBotDp =
        WindowInsets.navigationBars
            .asPaddingValues()
            .calculateBottomPadding()
            .value
            .toInt()

    val shelllessCss =
        remember(isPetsCanvas, isModalHostPage, floatingCapsule, showCompactBar, isNovelReader, statusBarTopDp, navBarBotDp) {
            val modalHideCss =
                if (isModalHostPage) {
                    "#main{opacity:0!important;pointer-events:none!important;max-height:100dvh!important;overflow:hidden!important;} dialog.ic-dialog,dialog.tr-dialog{max-height:calc(100dvh - ${statusBarTopDp + 16}px)!important;}"
                } else {
                    ""
                }
            if (isPetsCanvas) {
                ".topbar,.mobile-nav,.site-footer,.pet-dock,header.site-header{display:none!important;} html,body,#main{margin:0!important;padding:0!important;width:100%!important;height:100dvh!important;min-height:100%!important;max-width:none!important;overflow:hidden!important;} $modalHideCss"
            } else {
                val topPadPx =
                    when {
                        floatingCapsule -> statusBarTopDp + 44
                        !showCompactBar -> statusBarTopDp + 8
                        else -> 4
                    }
                val botPadPx = if (isNovelReader) 10 else navBarBotDp + 12
                ".topbar,.mobile-nav,.site-footer,.pet-dock,header.site-header{display:none!important;} html,body{min-height:100dvh!important;} body{padding-top:${topPadPx}px!important;padding-bottom:${botPadPx}px!important;box-sizing:border-box!important;} $modalHideCss"
            }
        }

    val modalInertScript =
        remember(isModalHostPage) {
            WebAccessibilityHelpers.buildModalInertScript(isModalHostPage)
        }

    val headInjectionHtml =
        remember(shelllessCss, modalInertScript) {
            """
            <style id="forhappy-shellless-css">$shelllessCss</style>
            <script>
            (function(){
              if(window.__fhBridgeInstalled) return;
              window.__fhBridgeInstalled = true;
              var pending = {};
              var seq = 0;
              function attachBridgeListener(){
                var bridge = window.ForHappyWebBridge;
                if(!bridge || bridge.__fhListenerBound) return;
                bridge.__fhListenerBound = true;
                bridge.onmessage = function(event){
                  try{
                    var res = JSON.parse((event && event.data) || '{}');
                    var id = res && res.id != null ? String(res.id) : '';
                    var cb = pending[id];
                    if(!cb) return;
                    delete pending[id];
                    cb.resolve(new Response(res.body || '', {
                      status: res.status || 200,
                      headers: { 'content-type': res.contentType || 'application/json' }
                    }));
                  }catch(err){}
                };
              }
              attachBridgeListener();
              var origFetch = window.fetch.bind(window);
              window.fetch = function(input, init){
                try{
                  var url = typeof input === 'string' ? input : (input && input.url) || '';
                  var abs = new URL(url, location.href);
                  var method = ((init && init.method) || (typeof input === 'object' && input && input.method) || 'GET').toUpperCase();
                  var isFormOrBlob = (typeof FormData !== 'undefined' && init && init.body instanceof FormData) ||
                                     (typeof Blob !== 'undefined' && init && init.body instanceof Blob);
                  var isAllowedMethod = method === 'POST' || method === 'PUT' || method === 'PATCH' || method === 'DELETE';
                  if(abs.protocol === 'https:' &&
                     (abs.hostname === '52dmeme.com' || abs.hostname === 'cc.52dmeme.com' || abs.hostname === 'img.52dmeme.com') &&
                     isAllowedMethod && !isFormOrBlob && window.ForHappyWebBridge && typeof window.ForHappyWebBridge.postMessage === 'function'){
                    attachBridgeListener();
                    var id = String(++seq);
                    var bodyStr = null;
                    if(init && init.body != null){
                      bodyStr = typeof init.body === 'string' ? init.body :
                        (init.body instanceof URLSearchParams ? init.body.toString() : String(init.body));
                    }
                    var ct = 'application/json';
                    var hdr = (init && init.headers) || (typeof input === 'object' && input && input.headers);
                    if(hdr){
                      if(typeof hdr.get === 'function'){ ct = hdr.get('content-type') || hdr.get('Content-Type') || ct; }
                      else{ ct = hdr['content-type'] || hdr['Content-Type'] || ct; }
                    }
                    return new Promise(function(resolve, reject){
                      pending[id] = { resolve: resolve, reject: reject };
                      window.ForHappyWebBridge.postMessage(JSON.stringify({
                        type: 'request',
                        id: id,
                        method: method,
                        url: abs.href,
                        contentType: ct,
                        body: bodyStr || ''
                      }));
                    });
                  }
                }catch(e){}
                return origFetch(input, init);
              };
            })();
            $modalInertScript
            </script>
            """.trimIndent()
        }

    val injectFallbackScript =
        remember(shelllessCss, modalInertScript) {
            val quotedCss = JSONObject.quote(shelllessCss)
            """
            (function(){
              var st=document.getElementById('forhappy-shellless-css');
              if(!st){
                st=document.createElement('style');
                st.id='forhappy-shellless-css';
                (document.head||document.documentElement).appendChild(st);
              }
              st.textContent=$quotedCss;
              setTimeout(function(){ window.dispatchEvent(new Event('resize')); }, 80);
            })();
            $modalInertScript
            """.trimIndent()
        }

    val latestHeadInjectionHtml by rememberUpdatedState(headInjectionHtml)
    val latestInjectFallbackScript by rememberUpdatedState(injectFallbackScript)

    LaunchedEffect(shelllessCss, isModalHostPage, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        val qCss = JSONObject.quote(shelllessCss)
        wv.evaluateJavascript(
            "(function(){var el=document.getElementById('forhappy-shellless-css');if(el){el.textContent=$qCss;}})();\n$modalInertScript",
            null,
        )
    }

    fun triggerExcerptCapture() {
        if (me == null) {
            onRequireLogin()
            return
        }
        val wv = webViewRef ?: return
        val script =
            """
            (function(){
              try {
                var sel = (window.getSelection && window.getSelection().toString() || '').trim();
                if (!sel) {
                  var p = document.querySelector('.novel-reader p, .reader-body p, article p, #reader p, main p');
                  if (p) sel = (p.innerText || p.textContent || '').trim();
                }
                sel = sel.slice(0, 1600);
                var path = location.pathname || '';
                var bm = path.match(/\/novels\/([a-z0-9-]{1,80})/i);
                var bookId = bm ? bm[1].toLowerCase() : 'novel';
                var usp = new URLSearchParams(location.search || '');
                var ch = parseInt(usp.get('chapter') || usp.get('ch') || '1', 10);
                if (!ch || ch < 1) ch = 1;
                var bookTitle = (document.querySelector('h1, .novel-title, .book-title')?.textContent || document.title || '站内书房').replace(/\s+/g,' ').trim().slice(0,100);
                var chTitle = (document.querySelector('h2, .chapter-title')?.textContent || ('第 ' + ch + ' 章')).replace(/\s+/g,' ').trim().slice(0,120);
                var themeAttr = (document.documentElement.dataset.readerTheme || document.body.dataset.theme || 'paper').toLowerCase();
                var theme = ['paper','white','green','night'].includes(themeAttr) ? themeAttr : 'paper';
                return JSON.stringify({bookId:bookId,chapter:ch,theme:theme,title:bookTitle,chapterTitle:chTitle,excerpt:sel});
              } catch(e) { return ''; }
            })();
            """.trimIndent()
        wv.evaluateJavascript(script) { rawResult ->
            val unquoted =
                runCatching {
                    val decoded = JSONObject("{\"v\":$rawResult}").optString("v")
                    JSONObject(decoded)
                }.getOrNull()
            val excerpt = unquoted?.optString("excerpt")?.trim().orEmpty()
            if (excerpt.isBlank()) {
                statusNotice = "请先在正文中长按选中一段文字再点击摘录"
            } else {
                pendingExcerpt =
                    NovelExcerptSpec(
                        bookId = unquoted?.optString("bookId").orEmpty().ifBlank { "novel" },
                        chapter = (unquoted?.optInt("chapter", 1) ?: 1).coerceAtLeast(1),
                        theme = unquoted?.optString("theme").orEmpty().ifBlank { "paper" },
                        title = unquoted?.optString("title").orEmpty().ifBlank { "站内书房" },
                        chapterTitle = unquoted?.optString("chapterTitle").orEmpty().ifBlank { "第 1 章" },
                        excerpt = excerpt,
                    )
            }
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(palette.bg),
    ) {
        if (showCompactBar && !floatingCapsule) {
            Surface(color = palette.surface, tonalElevation = 0.dp) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(displayTitle, color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("经本地 Rust + ECH/H2 无壳加速容器渲染", color = palette.muted, fontSize = 11.sp)
                    }
                    Surface(color = palette.surface2, shape = RoundedCornerShape(10.dp)) {
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "刷新", tint = palette.primary)
                        }
                    }
                }
            }
        }

        if (isLoading && progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = palette.primary,
                trackColor = palette.surface2,
            )
        }

        statusNotice?.let { note ->
            Surface(
                color = palette.primaryContainer,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = note,
                        color = palette.primary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    if (isAccessibilityActive) {
                        IconButton(
                            onClick = { statusNotice = null },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "关闭提示",
                                tint = palette.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val exclHeightPx = with(density) { 200.dp.roundToPx() }
            val exclWidthPx = with(density) { 44.dp.roundToPx() }

            if (safeTargetUrl == null) {
                WebLoadErrorPanel(
                    title = "已拦截不受信任的页面",
                    message = "内嵌安全容器仅允许加载受信任的 52dmeme.com HTTPS 页面。",
                    onSecondaryAction = onExit,
                    secondaryActionLabel = "关闭",
                )
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        CookieSyncBridge.pushJarToWebView(cookieJar)
                        CookieManager.getInstance().setAcceptCookie(true)
                        WebView(ctx).apply {
                            layoutParams =
                                ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                            if (isPetsCanvas) {
                                addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                                    val w = v.width
                                    val h = v.height
                                    if (w > exclWidthPx * 2 && h > exclHeightPx) {
                                        val top = (h - exclHeightPx).coerceAtLeast(0)
                                        ViewCompat.setSystemGestureExclusionRects(
                                            v,
                                            listOf(
                                                Rect(0, top, exclWidthPx, h),
                                                Rect(w - exclWidthPx, top, w, h),
                                            ),
                                        )
                                    }
                                }
                            }

                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = !isPetsCanvas
                            settings.loadWithOverviewMode = false
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

                            val wv = this
                            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                                WebViewCompat.addWebMessageListener(
                                    wv,
                                    "ForHappyWebBridge",
                                    WebSecurityPolicies.TRUSTED_BRIDGE_ORIGINS,
                                ) { _, message, sourceOrigin, isMainFrame, replyProxy ->
                                    if (!isMainFrame || !WebSecurityPolicies.isTrustedBridgeOrigin(sourceOrigin.toString())) {
                                        return@addWebMessageListener
                                    }
                                    val rawData = message.data ?: return@addWebMessageListener
                                    val json =
                                        runCatching { JSONObject(rawData) }.getOrNull()
                                            ?: return@addWebMessageListener
                                    when (json.optString("type")) {
                                        "request" -> {
                                            val reqId = json.optString("id")
                                            val method = json.optString("method")
                                            val url = json.optString("url")
                                            val contentType = json.optString("contentType")
                                            val body = json.optString("body")
                                            if (reqId.isBlank() || url.isBlank()) return@addWebMessageListener
                                            scope.launch {
                                                val res =
                                                    assetCache.executeBridgedMutation(
                                                        method = method,
                                                        urlString = url,
                                                        contentType = contentType,
                                                        bodyText = body,
                                                    )
                                                val replyJson =
                                                    JSONObject()
                                                        .put("id", reqId)
                                                        .put("status", res.status)
                                                        .put("contentType", res.contentType)
                                                        .put("body", res.body)
                                                        .toString()
                                                wv.post {
                                                    runCatching { replyProxy.postMessage(replyJson) }
                                                }
                                            }
                                        }
                                        "closeContainer" -> {
                                            wv.post { latestOnExit?.invoke() }
                                        }
                                    }
                                }
                            } else {
                                Log.w("ForHappyWeb", "WEB_MESSAGE_LISTENER unsupported; bridge disabled (fail closed).")
                            }

                            webChromeClient =
                                object : WebChromeClient() {
                                    override fun onProgressChanged(
                                        view: WebView?,
                                        newProgress: Int,
                                    ) {
                                        progress = newProgress
                                        isLoading = newProgress < 100
                                    }

                                    override fun onReceivedTitle(
                                        view: WebView?,
                                        title: String?,
                                    ) {
                                        receivedPageTitle = title
                                    }

                                    override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                                        if (cm != null) {
                                            Log.d("ForHappyWeb", "[${cm.messageLevel()}] ${cm.sourceId()}:${cm.lineNumber()} ${cm.message()}")
                                        }
                                        return true
                                    }
                                }
                            webViewClient =
                                object : WebViewClient() {
                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest,
                                    ): WebResourceResponse? =
                                        assetCache.interceptShelllessGet(
                                            request = request,
                                            htmlHeadInjection = if (request.isForMainFrame) latestHeadInjectionHtml else null,
                                        )

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest,
                                    ): Boolean {
                                        val uri = request.url ?: return true
                                        val decision =
                                            WebSecurityPolicies.evaluateWebNavigation(
                                                urlString = uri.toString(),
                                                isForMainFrame = request.isForMainFrame,
                                                hasGesture = request.hasGesture(),
                                            )
                                        when (decision) {
                                            WebSecurityPolicies.WebNavigationDecision.BLOCK -> return true
                                            WebSecurityPolicies.WebNavigationDecision.CONFIRM_EXTERNAL_BROWSER,
                                            WebSecurityPolicies.WebNavigationDecision.CONFIRM_EXTERNAL_APP,
                                            -> {
                                                pendingExternalUri = uri
                                                return true
                                            }
                                            WebSecurityPolicies.WebNavigationDecision.ALLOW_IN_WEBVIEW -> {
                                                if (!request.isForMainFrame) return false
                                            }
                                        }

                                        val path =
                                            (uri.path?.ifBlank { "/" } ?: "/").let {
                                                if (it.length > 1) it.trimEnd('/') else it
                                            }

                                        when {
                                            path == "/" -> {
                                                latestOnExit?.invoke()
                                                return true
                                            }
                                            path == "/valley" || path == "/pet-isle" -> {
                                                view?.loadUrl("https://52dmeme.com/pets")
                                                return true
                                            }
                                            path == "/leaderboard" || path == "/wealth-rank" -> {
                                                val handler = latestOnOpenWealthRank
                                                if (handler != null) {
                                                    handler.invoke()
                                                    latestOnExit?.invoke()
                                                    return true
                                                }
                                            }
                                            path.startsWith("/u/") -> {
                                                val username = Uri.decode(path.removePrefix("/u/")).trim()
                                                val handler = latestOnNavigateToAuthor
                                                if (username.isNotBlank() && handler != null) {
                                                    handler.invoke(username)
                                                    latestOnExit?.invoke()
                                                    return true
                                                }
                                            }
                                            path.startsWith("/m/") -> {
                                                val memeId = path.removePrefix("/m/").substringBefore('/').toLongOrNull()
                                                val handler = latestOnNavigateToMeme
                                                if (memeId != null && handler != null) {
                                                    handler.invoke(memeId)
                                                    latestOnExit?.invoke()
                                                    return true
                                                }
                                            }
                                            path.startsWith("/t/") -> {
                                                val tag = Uri.decode(path.removePrefix("/t/")).trim()
                                                val handler = latestOnNavigateToTag
                                                if (tag.isNotBlank() && handler != null) {
                                                    handler.invoke(tag)
                                                    latestOnExit?.invoke()
                                                    return true
                                                }
                                            }
                                            path == "/chat" || path.startsWith("/chat/") -> {
                                                val gid = path.removePrefix("/chat").trim('/').toLongOrNull() ?: 1L
                                                val handler = latestOnJumpToGroupChat
                                                if (handler != null) {
                                                    handler.invoke(gid)
                                                    return true
                                                }
                                            }
                                        }
                                        return false
                                    }

                                    override fun doUpdateVisitedHistory(
                                        view: WebView?,
                                        url: String?,
                                        isReload: Boolean,
                                    ) {
                                        if (!url.isNullOrBlank()) {
                                            currentWebUrl = url
                                        }
                                        canGoBack = view?.canGoBack() == true
                                    }

                                    override fun onPageStarted(
                                        view: WebView?,
                                        url: String?,
                                        favicon: Bitmap?,
                                    ) {
                                        isLoading = true
                                        webLoadError = null
                                        if (!url.isNullOrBlank()) {
                                            currentWebUrl = url
                                        }
                                        canGoBack = view?.canGoBack() == true
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?,
                                    ) {
                                        val isMain = request?.isForMainFrame == true
                                        val code = error?.errorCode ?: WebViewClient.ERROR_UNKNOWN
                                        val desc = error?.description?.toString()
                                        if (WebAccessibilityHelpers.shouldShowMainFrameWebError(isMain, code, desc)) {
                                            isLoading = false
                                            webLoadError =
                                                WebAccessibilityHelpers.formatWebLoadErrorMessage(
                                                    errorCode = code,
                                                    description = desc,
                                                )
                                        }
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: WebResourceResponse?,
                                    ) {
                                        val isMain = request?.isForMainFrame == true
                                        val status = errorResponse?.statusCode ?: 0
                                        if (WebAccessibilityHelpers.shouldShowMainFrameHttpError(isMain, status)) {
                                            isLoading = false
                                            webLoadError =
                                                WebAccessibilityHelpers.formatWebLoadErrorMessage(
                                                    httpStatus = status,
                                                )
                                        }
                                    }

                                    override fun onPageFinished(
                                        view: WebView?,
                                        url: String?,
                                    ) {
                                        isLoading = false
                                        if (!url.isNullOrBlank()) {
                                            currentWebUrl = url
                                        }
                                        canGoBack = view?.canGoBack() == true
                                        view?.evaluateJavascript(latestInjectFallbackScript, null)
                                        buildShelllessActionScript(actionTag)?.let { script ->
                                            view?.evaluateJavascript(script, null)
                                        }
                                        onCookiesSynced?.invoke()
                                    }
                                }
                            loadUrl(safeTargetUrl)
                            webViewRef = this
                        }
                    },
                    update = { view ->
                        if (view.url.isNullOrBlank()) {
                            view.loadUrl(safeTargetUrl)
                        }
                    },
                )

                webLoadError?.let { errMsg ->
                    WebLoadErrorPanel(
                        message = errMsg,
                        onRetry = {
                            webLoadError = null
                            webViewRef?.reload()
                        },
                        onSecondaryAction = onExit,
                        secondaryActionLabel = "返回",
                    )
                }
            }

            // Floating auto-fading capsule & 28dp top pull/tap reveal trigger
            if (floatingCapsule) {
                if (!capsuleVisible) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .height(28.dp)
                                .align(Alignment.TopCenter)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "显示顶部控制栏"
                                }.pointerInput(Unit) {
                                    detectVerticalDragGestures { _, dragAmount ->
                                        if (dragAmount > 12f) {
                                            capsuleVisible = true
                                            lastInteractMs = System.currentTimeMillis()
                                        }
                                    }
                                }.clickable(role = Role.Button, onClickLabel = "显示顶部控制栏") {
                                    capsuleVisible = true
                                    lastInteractMs = System.currentTimeMillis()
                                },
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = capsuleVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Surface(
                        color = palette.surface.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(999.dp),
                        shadowElevation = 4.dp,
                        modifier = Modifier.border(1.dp, palette.line.copy(alpha = 0.7f), RoundedCornerShape(999.dp)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            IconButton(
                                onClick = {
                                    lastInteractMs = System.currentTimeMillis()
                                    handleBackNavigation()
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.text, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = displayTitle,
                                color = palette.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(120.dp),
                            )
                            IconButton(
                                onClick = {
                                    lastInteractMs = System.currentTimeMillis()
                                    webViewRef?.reload()
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = palette.primary, modifier = Modifier.size(17.dp))
                            }
                            Box {
                                IconButton(
                                    onClick = {
                                        lastInteractMs = System.currentTimeMillis()
                                        showOverflowMenu = true
                                    },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(Icons.Rounded.MoreHoriz, contentDescription = "更多", tint = palette.text, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = {
                                        showOverflowMenu = false
                                        lastInteractMs = System.currentTimeMillis()
                                    },
                                ) {
                                    if (onTogglePinToHub != null) {
                                        DropdownMenuItem(
                                            text = { Text(if (isPinnedToHub) "从「常用」取消固定" else "固定到发现「常用」") },
                                            onClick = {
                                                showOverflowMenu = false
                                                onTogglePinToHub()
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(if (capsulePinned) "取消常驻顶部控制栏" else "常驻顶部控制栏") },
                                        onClick = {
                                            showOverflowMenu = false
                                            capsulePinned = !capsulePinned
                                            capsuleVisible = true
                                            lastInteractMs = System.currentTimeMillis()
                                            statusNotice = if (capsulePinned) "顶部控制栏已常驻显示" else "已恢复顶部控制栏自动隐藏"
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("复制当前链接") },
                                        onClick = {
                                            showOverflowMenu = false
                                            val copyUrl = webViewRef?.url?.takeIf { it.isNotBlank() } ?: targetUrl
                                            if (copyUrl.isNotBlank()) {
                                                clipboard.setText(AnnotatedString(copyUrl))
                                                statusNotice = "已复制链接"
                                            }
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("在系统浏览器打开") },
                                        onClick = {
                                            showOverflowMenu = false
                                            val openUrl = webViewRef?.url?.takeIf { it.isNotBlank() } ?: targetUrl
                                            val parsed = runCatching { Uri.parse(openUrl) }.getOrNull()
                                            val scheme = parsed?.scheme?.lowercase().orEmpty()
                                            if (parsed != null && (scheme == "http" || scheme == "https")) {
                                                StealthExemptionGate.markInternalJump()
                                                try {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, parsed)
                                                            .addCategory(Intent.CATEGORY_BROWSABLE)
                                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                                    )
                                                } catch (_: ActivityNotFoundException) {
                                                    StealthExemptionGate.clear()
                                                    statusNotice = "未找到可打开此链接的浏览器"
                                                } catch (_: Throwable) {
                                                    StealthExemptionGate.clear()
                                                    statusNotice = "无法打开外部浏览器"
                                                }
                                            }
                                        },
                                    )
                                    if (api != null && chatController != null || onOpenChatDrawer != null) {
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.Chat,
                                                    contentDescription = null,
                                                    tint = palette.primary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            },
                                            text = { Text("打开群聊抽屉") },
                                            onClick = {
                                                showOverflowMenu = false
                                                if (api != null && chatController != null) {
                                                    showNovelChatDrawer = true
                                                } else {
                                                    onOpenChatDrawer?.invoke()
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Novel Reader Native Bottom Collaboration Bar
        if (isNovelReader) {
            Surface(color = palette.surface) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(color = palette.line.copy(alpha = 0.7f))
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NovelCollabBarButton(
                            icon = Icons.AutoMirrored.Rounded.Chat,
                            label = "群聊",
                            onClick = {
                                if (api != null && chatController != null) {
                                    showNovelChatDrawer = true
                                } else {
                                    onOpenChatDrawer?.invoke()
                                }
                            },
                        )
                        NovelCollabBarButton(
                            icon = Icons.Rounded.ContentCut,
                            label = "摘录分享",
                            onClick = { triggerExcerptCapture() },
                        )
                        NovelCollabBarButton(
                            icon = Icons.Rounded.Menu,
                            label = "目录",
                            onClick = {
                                webViewRef?.evaluateJavascript(
                                    "try{document.querySelector('[data-toc], .toc-btn, .novel-toc-toggle, button[aria-label*=\"目录\"]')?.click();}catch(e){}",
                                    null,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    // Confirmation dialog before leaving app for an external link/URI
    pendingExternalUri?.let { externalUri ->
        val targetDisplay = externalUri.host?.takeIf { it.isNotBlank() } ?: externalUri.toString()
        AlertDialog(
            onDismissRequest = { pendingExternalUri = null },
            title = { Text("即将离开应用") },
            text = { Text("是否使用外部应用打开：$targetDisplay？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingExternalUri = null
                        StealthExemptionGate.markInternalJump()
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, externalUri)
                                    .addCategory(Intent.CATEGORY_BROWSABLE)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        } catch (_: ActivityNotFoundException) {
                            StealthExemptionGate.clear()
                            statusNotice = "未找到可打开此链接的应用"
                        } catch (_: Throwable) {
                            StealthExemptionGate.clear()
                            statusNotice = "无法拉起外部应用"
                        }
                    },
                ) {
                    Text("继续打开")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingExternalUri = null }) {
                    Text("取消")
                }
            },
        )
    }

    // Half-screen native Chat drawer preserving WebView scroll position
    if (showNovelChatDrawer && api != null && chatController != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showNovelChatDrawer = false },
            sheetState = sheetState,
            containerColor = palette.bg,
            dragHandle = null,
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.68f)
                        .navigationBarsPadding(),
            ) {
                ChatScreen(
                    api = api,
                    controller = chatController,
                    me = me,
                    onNavigateToMeme = {},
                    onNavigateToTag = {},
                    onOpenUrl = {},
                    onRequireLogin = onRequireLogin,
                    forcedChannelMode = "group",
                )
            }
        }
    }

    // Excerpt Share Preview Sheet
    pendingExcerpt?.let { spec ->
        if (api != null && chatController != null) {
            val chatState by chatController.uiState.collectAsState()
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            var editableExcerpt by remember(spec) { mutableStateOf(spec.excerpt) }
            var selectedGroupId by remember(chatState.groups) {
                mutableLongStateOf(chatState.groups.firstOrNull { it.joined }?.id ?: 1L)
            }
            var sending by remember { mutableStateOf(false) }

            ModalBottomSheet(
                onDismissRequest = { pendingExcerpt = null },
                sheetState = sheetState,
                containerColor = palette.bg,
                dragHandle = null,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("分享书房摘录卡", color = palette.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Surface(
                        color = Color(0xFFFBF8F1),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, palette.line, RoundedCornerShape(12.dp)),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("《${spec.title}》 · ${spec.chapterTitle}", color = Color(0xFF7A7468), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            ForHappyTextField(
                                value = editableExcerpt,
                                onValueChange = { if (it.length <= 1600) editableExcerpt = it },
                                placeholder = "编辑摘录正文…",
                                singleLine = false,
                                minLines = 3,
                                maxLines = 6,
                                containerColor = Color(0xFFF3EFE4),
                                contentColor = Color(0xFF2C2822),
                                placeholderColor = Color(0xFF8C8477),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    Text("发送到群聊：", color = palette.muted, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        chatState.groups.filter { it.joined }.forEach { grp ->
                            val sel = grp.id == selectedGroupId
                            Surface(
                                color = if (sel) palette.primary else palette.surface2,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.clickable(role = Role.Button) { selectedGroupId = grp.id },
                            ) {
                                Text(
                                    text = grp.name,
                                    color = if (sel) palette.onPrimary else palette.text,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { pendingExcerpt = null }, modifier = Modifier.weight(1f)) {
                            Text("取消")
                        }
                        Button(
                            enabled = editableExcerpt.isNotBlank() && !sending,
                            onClick = {
                                sending = true
                                scope.launch {
                                    val wire = ChatRichTextParser.serializeNovelExcerpt(spec.copy(excerpt = editableExcerpt.trim()))
                                    val res = api.sendChatMessage(selectedGroupId, wire, replyToId = null, retry = false)
                                    sending = false
                                    res
                                        .onSuccess {
                                            pendingExcerpt = null
                                            statusNotice = "摘录已发送到群聊"
                                            onJumpToGroupChat?.invoke(selectedGroupId)
                                        }.onFailure { err ->
                                            statusNotice = err.message ?: "发送摘录失败"
                                        }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (sending) "发送中…" else "发送至群聊")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NovelCollabBarButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalForHappyPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier =
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(role = Role.Button) { onClick() }
                .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = label, tint = palette.primary, modifier = Modifier.size(16.dp))
        Text(label, color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

private fun buildShelllessActionScript(actionTag: String?): String? {
    val tag = actionTag?.trim()?.takeIf { it.startsWith("fh-") } ?: return null
    val qTag = JSONObject.quote(tag)
    return """
        (function(){
          var tag = $qTag;
          if (!tag || window.__fhActionRan === tag) return;
          window.__fhActionRan = tag;
          function normText(el){ return ((el && el.textContent) || '').replace(/\s+/g, ' ').trim(); }
          function watchClose(dlg){
            if (!dlg || dlg.__fhCloseBound) return;
            dlg.__fhCloseBound = true;
            if (window.__fhSyncModalInert) { window.__fhSyncModalInert(true); }
            dlg.addEventListener('close', function(){
              setTimeout(function(){
                var tr = document.querySelector('dialog.tr-dialog[open]');
                if (tr) { watchClose(tr); return; }
                var ic = document.querySelector('dialog.ic-dialog[open]');
                if (ic) { watchClose(ic); return; }
                if (!document.querySelector('dialog[open]')) {
                  if (window.__fhSyncModalInert) { window.__fhSyncModalInert(false); }
                  if (window.ForHappyWebBridge && typeof window.ForHappyWebBridge.postMessage === 'function') {
                    window.ForHappyWebBridge.postMessage(JSON.stringify({ type: 'closeContainer' }));
                  }
                }
              }, 260);
            });
          }
          if (tag === 'fh-cards' || tag === 'fh-bubbles' || tag === 'fh-trials' || tag === 'fh-records' || tag === 'fh-raffle') {
            var targetTab = tag === 'fh-bubbles' ? '限定气泡' : (tag === 'fh-trials' ? '体验卡' : (tag === 'fh-records' ? '参与记录' : (tag === 'fh-raffle' ? '旧场次' : '')));
            var tries = 0;
            var timer = setInterval(function(){
              tries++;
              var ic = document.querySelector('dialog.ic-dialog');
              if (ic) {
                watchClose(ic);
                if (!targetTab) { clearInterval(timer); return; }
                var btns = Array.prototype.slice.call(ic.querySelectorAll('.ic-tabs button'));
                var hit = btns.find(function(b){ return normText(b).indexOf(targetTab) !== -1; });
                if (hit) {
                  clearInterval(timer);
                  hit.click();
                  if (tag === 'fh-raffle') {
                    var trTries = 0;
                    var trTimer = setInterval(function(){
                      trTries++;
                      var tr = document.querySelector('dialog.tr-dialog');
                      if (tr) { clearInterval(trTimer); watchClose(tr); }
                      else if (trTries > 40) { clearInterval(trTimer); }
                    }, 100);
                  }
                }
                return;
              }
              var quickBtns = Array.prototype.slice.call(document.querySelectorAll('.me-quick button, button'));
              var gachaBtn = quickBtns.find(function(b){ return normText(b) === '抽卡'; });
              if (gachaBtn && !window.__fhGachaClicked) {
                window.__fhGachaClicked = true;
                gachaBtn.click();
              }
              if (tries > 75) clearInterval(timer);
            }, 80);
          } else if (tag === 'fh-visit' || tag === 'fh-auto' || tag === 'fh-rank' || tag === 'fh-room') {
            var pTries = 0;
            var pTimer = setInterval(function(){
              pTries++;
              if (tag === 'fh-visit') {
                var vb = document.querySelector('.isle-visit-btn');
                if (vb) { clearInterval(pTimer); vb.click(); return; }
              } else if (tag === 'fh-auto') {
                var ab = document.querySelector('.isle-auto-chip');
                if (ab) { clearInterval(pTimer); ab.click(); return; }
              } else if (tag === 'fh-rank') {
                var rb = document.querySelector('.isle-rank-button');
                if (rb) { clearInterval(pTimer); rb.click(); return; }
              } else if (tag === 'fh-room') {
                var mb = document.querySelector('.isle-menu-btn');
                if (mb) {
                  clearInterval(pTimer);
                  mb.click();
                  setTimeout(function(){
                    var tiles = Array.prototype.slice.call(document.querySelectorAll('.isle-menu-tile'));
                    var roomTile = tiles.find(function(t){ return normText(t).indexOf('宠物屋') !== -1; });
                    if (roomTile) roomTile.click();
                  }, 100);
                  return;
                }
              }
              if (pTries > 75) clearInterval(pTimer);
            }, 120);
          }
        })();
        """.trimIndent()
}
