package com.jinhuan.forhappy.ui.chat

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.ContextThemeWrapper
import androidx.webkit.WebSettingsCompat
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.jinhuan.forhappy.core.model.*
import com.jinhuan.forhappy.core.network.api.ForHappyApiClient
import com.jinhuan.forhappy.core.network.cookie.CookieSyncBridge
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.io.ByteArrayInputStream
import kotlinx.coroutines.delay

private const val CHAT_ORIGIN = "https://52dmeme.com"
private const val CHAT_PREFIX = "/__forhappy_chat__/"
private const val CHAT_PAGE = "$CHAT_ORIGIN${CHAT_PREFIX}index.html"

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun ChatWebView(
    api: ForHappyApiClient,
    messages: List<ChatMessage>,
    me: MeUser?,
    groupId: Long,
    history: Boolean,
    dark: Boolean,
    foreground: Boolean,
    clean: Boolean,
    preferences: DecoConfig,
    blurAll: Boolean,
    hasOlder: Boolean,
    hasNewer: Boolean,
    loading: Boolean,
    scrollPolicy: ChatScrollPolicy,
    catalogRevision: Long,
    commandSequence: Int,
    commandMessageId: Long,
    topPadding: Float,
    bottomPadding: Float,
    modifier: Modifier = Modifier,
    onEvent: (JsonObject) -> Unit,
) {
    val context = LocalContext.current
    val latestEvent by rememberUpdatedState(onEvent)
    val latestStream by rememberUpdatedState(groupId to history)
    var webView by remember { mutableStateOf<WebView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var catalogs by remember { mutableStateOf<JsonElement>(JsonObject(emptyMap())) }
    LaunchedEffect(catalogRevision, me?.id) {
        catalogs = api.getPref("cosmetics.me_catalog.v1")?.let {
            runCatching { ForHappyJson.parseToJsonElement(it) }.getOrNull()
        } ?: JsonObject(emptyMap())
    }
    val payload = remember(messages, me, groupId, history, dark, foreground, clean, preferences,
        blurAll, hasOlder, hasNewer, loading, scrollPolicy, catalogs, commandSequence,
        commandMessageId, topPadding, bottomPadding) {
        buildJsonObject {
            put("messages", ForHappyJson.encodeToJsonElement(messages))
            put("me", ForHappyJson.encodeToJsonElement(me))
            put("catalogs", catalogs)
            put("groupId", groupId)
            put("history", history)
            put("dark", dark)
            put("foreground", foreground)
            put("hasOlder", hasOlder)
            put("hasNewer", hasNewer)
            put("loading", loading)
            put("scrollPolicy", when (scrollPolicy) {
                ChatScrollPolicy.AUTO_FOLLOW -> "auto"
                ChatScrollPolicy.MANUAL -> "manual"
                else -> "smart"
            })
            put("topPadding", topPadding)
            put("bottomPadding", bottomPadding)
            put("command", buildJsonObject {
                put("sequence", commandSequence)
                put("id", commandMessageId)
            })
            put("preferences", buildJsonObject {
                put("clean", clean)
                put("blurAll", blurAll)
                put("cleanHideOthersNick", preferences.cleanHideOthersNick)
                put("cleanHideOthersBadges", preferences.cleanHideOthersBadges)
                put("cleanHideOthersStyles", preferences.cleanHideOthersStyles)
                put("cleanHideBubbles", preferences.cleanHideBubbles)
                put("cleanHideReplyFrames", preferences.cleanHideReplyFrames)
                put("cleanPauseOrnaments", preferences.cleanPauseOrnaments)
                put("blockedCosmeticKeys", ForHappyJson.encodeToJsonElement(preferences.blockedCosmeticKeys))
                put("blockedKeyHideFullSet", preferences.blockedKeyHideFullSet)
            })
        }.toString()
    }
    LaunchedEffect(payload, ready, webView) {
        if (ready) {
            // Encode the entire JSON as a JS string, not executable markup or interpolation.
            val quoted = ForHappyJson.encodeToString(payload)
            webView?.evaluateJavascript("window.ForHappyChat?.render(JSON.parse($quoted));", null)
        }
    }
    LaunchedEffect(foreground, webView) {
        if (foreground) webView?.onResume() else webView?.onPause()
    }
    LaunchedEffect(webView, ready) {
        if (webView != null && !ready) {
            delay(30_000)
            latestEvent(buildJsonObject { put("type", "error"); put("message", "Chat renderer did not initialize") })
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            webView?.apply {
                stopLoading()
                if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    WebViewCompat.removeWebMessageListener(this, "ForHappyChatEvents")
                }
                destroy()
            }
        }
    }
    AndroidView(
        modifier = modifier,
        factory = {
            // Chromium obtains prefers-color-scheme from the view's isLightTheme attribute.
            // The parent keys this view on the selected app theme, not only system night mode.
            val themedContext = ContextThemeWrapper(context, if (dark) android.R.style.Theme_DeviceDefault else android.R.style.Theme_DeviceDefault_Light)
            WebView(themedContext).apply {
                webView = this
                setBackgroundColor(Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.textZoom = (context.resources.configuration.fontScale * 100).toInt()
                settings.mediaPlaybackRequiresUserGesture = true
                if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                    WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
                }
                CookieSyncBridge.pushJarToWebView(api.cookieJar)
                if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    WebViewCompat.addWebMessageListener(this, "ForHappyChatEvents", setOf(CHAT_ORIGIN)) { view, message, origin, mainFrame, _ ->
                        if (mainFrame && origin.toString().trimEnd('/') == CHAT_ORIGIN && view.url == CHAT_PAGE) {
                            val raw = message.data.orEmpty()
                            if (raw.length <= 16_384) {
                                val event = runCatching { ForHappyJson.parseToJsonElement(raw).jsonObject }.getOrNull()
                                if (event != null) {
                                    if (event["type"]?.jsonPrimitive?.contentOrNull == "ready") ready = true
                                    else if (event["type"]?.jsonPrimitive?.contentOrNull == "error" ||
                                        (event["groupId"]?.jsonPrimitive?.longOrNull == latestStream.first &&
                                            event["history"]?.jsonPrimitive?.booleanOrNull == latestStream.second)) latestEvent(event)
                                }
                            }
                        }
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest): WebResourceResponse? {
                        val url = request.url
                        if (url.scheme == "https" && url.host == "52dmeme.com" && url.path.orEmpty().startsWith(CHAT_PREFIX)) {
                            val relative = url.path.orEmpty().removePrefix(CHAT_PREFIX)
                            val safe = relative.isNotBlank() && relative.split('/').none { it == ".." || it == "." } && !relative.contains('\\')
                            val input = if (safe) runCatching { context.assets.open("chat/$relative") }.getOrNull() else null
                            val mime = when {
                                relative.endsWith(".js") -> "application/javascript"
                                relative.endsWith(".css") -> "text/css"
                                relative.endsWith(".html") -> "text/html"
                                else -> "text/plain"
                            }
                            return WebResourceResponse(mime, "utf-8", if (input != null) 200 else 404,
                                if (input != null) "OK" else "Not Found", mapOf("Cache-Control" to "no-cache"),
                                input ?: ByteArrayInputStream(ByteArray(0)))
                        }
                        return api.webAssetCache.interceptShelllessGet(request)
                    }

                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest): Boolean {
                        if (request.url.toString() == CHAT_PAGE && request.isForMainFrame) return false
                        if (request.isForMainFrame && request.url.scheme in setOf("https", "http")) {
                            latestEvent(buildJsonObject { put("type", "link"); put("url", request.url.toString()) })
                        }
                        return true
                    }
                }
                loadUrl(CHAT_PAGE)
            }
        },
    )
}

internal fun supportsChatWebView(): Boolean = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
