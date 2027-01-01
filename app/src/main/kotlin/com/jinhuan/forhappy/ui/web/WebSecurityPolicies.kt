package com.jinhuan.forhappy.ui.web

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI

internal object WebSecurityPolicies {
    val TRUSTED_BRIDGE_ORIGINS: Set<String> =
        setOf(
            "https://52dmeme.com",
            "https://cc.52dmeme.com",
        )

    val TRUSTED_BRIDGE_HOSTS: Set<String> =
        setOf(
            "52dmeme.com",
            "cc.52dmeme.com",
        )

    val TRUSTED_SHELLLESS_HOSTS: Set<String> =
        setOf(
            "52dmeme.com",
            "cc.52dmeme.com",
            "img.52dmeme.com",
        )

    val SMART_ROUTE_INTERNAL_HOSTS: Set<String> =
        setOf(
            "52dmeme.com",
            "www.52dmeme.com",
            "cc.52dmeme.com",
        )

    val ALLOWED_EXTERNAL_SCHEMES: Set<String> =
        setOf(
            "mailto",
            "tel",
        )

    private val SCHEME_PREFIX_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

    sealed class SmartRouteTarget {
        data class InternalRoute(
            val normalizedRoute: String,
            val pathOnly: String,
        ) : SmartRouteTarget()

        data class ExternalBrowser(
            val url: String,
        ) : SmartRouteTarget()

        data object Blocked : SmartRouteTarget()
    }

    enum class WebNavigationDecision {
        ALLOW_IN_WEBVIEW,
        CONFIRM_EXTERNAL_BROWSER,
        CONFIRM_EXTERNAL_APP,
        BLOCK,
    }

    /**
     * Verifies that a WebMessage `sourceOrigin` is strictly `https://52dmeme.com` or
     * `https://cc.52dmeme.com` on the default HTTPS port (443) with no credentials or path.
     */
    fun isTrustedBridgeOrigin(origin: String?): Boolean {
        val raw = origin?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val parsed = raw.toHttpUrlOrNull() ?: return false
        if (!parsed.scheme.equals("https", ignoreCase = true)) return false
        if (parsed.port != 443) return false
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return false
        val host = parsed.host.lowercase()
        return host in TRUSTED_BRIDGE_HOSTS
    }

    /**
     * Validates that a URL is an HTTPS URL on one of [TRUSTED_SHELLLESS_HOSTS].
     */
    fun isTrustedShelllessTargetUrl(url: String?): Boolean {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val parsed = raw.toHttpUrlOrNull() ?: return false
        if (!parsed.scheme.equals("https", ignoreCase = true)) return false
        val host = parsed.host.lowercase()
        return host in TRUSTED_SHELLLESS_HOSTS
    }

    /**
     * Resolves a route passed into [ShelllessWebScreen] into a validated trusted `https://` URL,
     * or returns `null` if the route uses a disallowed scheme or untrusted host.
     */
    fun resolveShelllessTargetUrl(rawRoute: String): String? {
        val clean = rawRoute.trim()
        if (clean.isEmpty()) return null
        if (clean.startsWith("//")) return null

        val candidate =
            if (SCHEME_PREFIX_REGEX.containsMatchIn(clean)) {
                clean
            } else {
                val normalizedPath = if (clean.startsWith("/")) clean else "/$clean"
                "https://52dmeme.com$normalizedPath"
            }
        return candidate.takeIf { isTrustedShelllessTargetUrl(it) }
    }

    /**
     * Classifies a route passed into `ForHappyShell.openSmartRoute`:
     * - Non-52dmeme.com `http://`/`https://` URLs route to [SmartRouteTarget.ExternalBrowser]
     *   so untrusted pages never open inside [ShelllessWebScreen].
     * - Disallowed schemes (`javascript:`, `file:`, `intent:`, `content:`, etc.) return [SmartRouteTarget.Blocked].
     * - Internal relative paths and trusted `52dmeme.com` URLs return [SmartRouteTarget.InternalRoute].
     */
    fun resolveSmartRouteTarget(rawRoute: String): SmartRouteTarget {
        val clean = rawRoute.trim()
        if (clean.isEmpty() || clean.startsWith("//")) return SmartRouteTarget.Blocked

        if (SCHEME_PREFIX_REGEX.containsMatchIn(clean)) {
            val parsed = clean.toHttpUrlOrNull() ?: return SmartRouteTarget.Blocked
            val scheme = parsed.scheme.lowercase()
            if (scheme != "http" && scheme != "https") {
                return SmartRouteTarget.Blocked
            }
            val host = parsed.host.lowercase()
            if (host !in SMART_ROUTE_INTERNAL_HOSTS) {
                return SmartRouteTarget.ExternalBrowser(clean)
            }
            val pathOnly = normalizePath(parsed.encodedPath)
            val normalizedRoute =
                if (scheme == "https" && host in TRUSTED_SHELLLESS_HOSTS) {
                    clean
                } else {
                    // Upgrade www.52dmeme.com or plain http internal URLs to canonical https://52dmeme.com
                    val targetHost = if (host == "cc.52dmeme.com") "cc.52dmeme.com" else "52dmeme.com"
                    parsed
                        .newBuilder()
                        .scheme("https")
                        .host(targetHost)
                        .build()
                        .toString()
                }
            return SmartRouteTarget.InternalRoute(
                normalizedRoute = normalizedRoute,
                pathOnly = pathOnly,
            )
        }

        val pathOnly = normalizePath(clean.substringBefore('?').substringBefore('#'))
        return SmartRouteTarget.InternalRoute(
            normalizedRoute = clean,
            pathOnly = pathOnly,
        )
    }

    /**
     * Evaluates a WebView navigation request for `shouldOverrideUrlLoading`:
     * - Enforces an explicit allowlist of non-HTTP(S) schemes ([ALLOWED_EXTERNAL_SCHEMES]).
     * - Blocks `file`, `content`, `intent`, `javascript`, `data`, and unknown custom schemes.
     * - Requires `hasGesture == true` before allowing any external browser or external app launch.
     * - For subframes, blocks disallowed non-HTTP(S) schemes while allowing standard HTTPS/about:blank
     *   (subframes never receive bridge access due to `isMainFrame == true` + origin checks).
     */
    fun evaluateWebNavigation(
        urlString: String?,
        isForMainFrame: Boolean,
        hasGesture: Boolean,
    ): WebNavigationDecision {
        val raw = urlString?.trim().orEmpty()
        if (raw.isEmpty()) return WebNavigationDecision.BLOCK

        val scheme = extractScheme(raw) ?: return WebNavigationDecision.BLOCK

        if (!isForMainFrame) {
            return when (scheme) {
                "https" -> WebNavigationDecision.ALLOW_IN_WEBVIEW
                "about" ->
                    if (raw.equals("about:blank", ignoreCase = true)) {
                        WebNavigationDecision.ALLOW_IN_WEBVIEW
                    } else {
                        WebNavigationDecision.BLOCK
                    }
                else -> WebNavigationDecision.BLOCK
            }
        }

        if (scheme == "http" || scheme == "https") {
            val parsed = raw.toHttpUrlOrNull() ?: return WebNavigationDecision.BLOCK
            val host = parsed.host.lowercase()
            val isInternalHost = host == "52dmeme.com" || host.endsWith(".52dmeme.com")
            if (isInternalHost && scheme == "https") {
                return WebNavigationDecision.ALLOW_IN_WEBVIEW
            }
            return if (hasGesture) {
                WebNavigationDecision.CONFIRM_EXTERNAL_BROWSER
            } else {
                WebNavigationDecision.BLOCK
            }
        }

        if (scheme in ALLOWED_EXTERNAL_SCHEMES) {
            return if (hasGesture) {
                WebNavigationDecision.CONFIRM_EXTERNAL_APP
            } else {
                WebNavigationDecision.BLOCK
            }
        }

        return WebNavigationDecision.BLOCK
    }

    private fun extractScheme(rawUrl: String): String? {
        val colonIdx = rawUrl.indexOf(':')
        if (colonIdx <= 0) return null
        val candidate = rawUrl.substring(0, colonIdx)
        if (!SCHEME_PREFIX_REGEX.matches("$candidate:")) return null
        // Validate general URI syntax when possible
        runCatching { URI(rawUrl) }.getOrNull()?.scheme?.let { return it.lowercase() }
        return candidate.lowercase()
    }

    private fun normalizePath(rawPath: String): String {
        val base = rawPath.ifBlank { "/" }
        val withSlash = if (base.startsWith("/")) base else "/$base"
        return if (withSlash.length > 1) withSlash.trimEnd('/') else withSlash
    }
}
