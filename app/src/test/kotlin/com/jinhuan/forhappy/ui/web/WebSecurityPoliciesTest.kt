package com.jinhuan.forhappy.ui.web

import com.jinhuan.forhappy.core.navigation.StealthExemptionTracker
import com.jinhuan.forhappy.core.network.media.WebAssetCacheManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSecurityPoliciesTest {
    @Test
    fun trustedBridgeOriginAllowsOnlyHttps52dmemeAndCcOrigins() {
        assertTrue(WebSecurityPolicies.isTrustedBridgeOrigin("https://52dmeme.com"))
        assertTrue(WebSecurityPolicies.isTrustedBridgeOrigin("https://52dmeme.com/"))
        assertTrue(WebSecurityPolicies.isTrustedBridgeOrigin("https://cc.52dmeme.com"))
        assertTrue(WebSecurityPolicies.isTrustedBridgeOrigin("HTTPS://52DMEME.COM"))

        assertFalse(WebSecurityPolicies.isTrustedBridgeOrigin("http://52dmeme.com"))
        assertFalse(WebSecurityPolicies.isTrustedBridgeOrigin("https://img.52dmeme.com"))
        assertFalse(WebSecurityPolicies.isTrustedBridgeOrigin("https://evil.com"))
        assertFalse(WebSecurityPolicies.isTrustedBridgeOrigin("https://52dmeme.com.evil.com"))
        assertFalse(WebSecurityPolicies.isTrustedBridgeOrigin("https://52dmeme.com:8443"))
        assertFalse(WebSecurityPolicies.isTrustedBridgeOrigin("https://user:pass@52dmeme.com"))
        assertFalse(WebSecurityPolicies.isTrustedBridgeOrigin("null"))
        assertFalse(WebSecurityPolicies.isTrustedBridgeOrigin(""))
        assertFalse(WebSecurityPolicies.isTrustedBridgeOrigin(null))
    }

    @Test
    fun resolveShelllessTargetUrlRejectsNonHttpsAndUntrustedHosts() {
        assertEquals(
            "https://52dmeme.com/pets",
            WebSecurityPolicies.resolveShelllessTargetUrl("/pets"),
        )
        assertEquals(
            "https://52dmeme.com/me#fh-cards",
            WebSecurityPolicies.resolveShelllessTargetUrl("me#fh-cards"),
        )
        assertEquals(
            "https://cc.52dmeme.com/novels/book-1",
            WebSecurityPolicies.resolveShelllessTargetUrl("https://cc.52dmeme.com/novels/book-1"),
        )
        assertEquals(
            "https://img.52dmeme.com/asset.png",
            WebSecurityPolicies.resolveShelllessTargetUrl("https://img.52dmeme.com/asset.png"),
        )

        assertNull(WebSecurityPolicies.resolveShelllessTargetUrl("http://52dmeme.com/pets"))
        assertNull(WebSecurityPolicies.resolveShelllessTargetUrl("https://evil.com/phish"))
        assertNull(WebSecurityPolicies.resolveShelllessTargetUrl("https://52dmeme.com.evil.com/"))
        assertNull(WebSecurityPolicies.resolveShelllessTargetUrl("javascript:alert(1)"))
        assertNull(WebSecurityPolicies.resolveShelllessTargetUrl("file:///etc/passwd"))
        assertNull(WebSecurityPolicies.resolveShelllessTargetUrl("content://com.android.contacts/data"))
        assertNull(WebSecurityPolicies.resolveShelllessTargetUrl("//evil.com/path"))
        assertNull(WebSecurityPolicies.resolveShelllessTargetUrl("   "))
    }

    @Test
    fun resolveSmartRouteTargetIsolatesExternalUrlsAndBlocksDangerousSchemes() {
        val external = WebSecurityPolicies.resolveSmartRouteTarget("https://example.com/article?id=1")
        assertEquals(
            WebSecurityPolicies.SmartRouteTarget.ExternalBrowser("https://example.com/article?id=1"),
            external,
        )

        val externalHttp = WebSecurityPolicies.resolveSmartRouteTarget("http://untrusted.test/login")
        assertEquals(
            WebSecurityPolicies.SmartRouteTarget.ExternalBrowser("http://untrusted.test/login"),
            externalHttp,
        )

        val internalRelative = WebSecurityPolicies.resolveSmartRouteTarget("/pets#battle")
        assertEquals(
            WebSecurityPolicies.SmartRouteTarget.InternalRoute(
                normalizedRoute = "/pets#battle",
                pathOnly = "/pets",
            ),
            internalRelative,
        )

        val internalHttps = WebSecurityPolicies.resolveSmartRouteTarget("https://52dmeme.com/novels/demo")
        assertEquals(
            WebSecurityPolicies.SmartRouteTarget.InternalRoute(
                normalizedRoute = "https://52dmeme.com/novels/demo",
                pathOnly = "/novels/demo",
            ),
            internalHttps,
        )

        val internalWwwUpgraded = WebSecurityPolicies.resolveSmartRouteTarget("http://www.52dmeme.com/me#fh-cards")
        assertEquals(
            WebSecurityPolicies.SmartRouteTarget.InternalRoute(
                normalizedRoute = "https://52dmeme.com/me#fh-cards",
                pathOnly = "/me",
            ),
            internalWwwUpgraded,
        )

        assertEquals(
            WebSecurityPolicies.SmartRouteTarget.Blocked,
            WebSecurityPolicies.resolveSmartRouteTarget("javascript:alert(1)"),
        )
        assertEquals(
            WebSecurityPolicies.SmartRouteTarget.Blocked,
            WebSecurityPolicies.resolveSmartRouteTarget("intent://scan/#Intent;end"),
        )
        assertEquals(
            WebSecurityPolicies.SmartRouteTarget.Blocked,
            WebSecurityPolicies.resolveSmartRouteTarget("file:///sdcard/secret.txt"),
        )
        assertEquals(
            WebSecurityPolicies.SmartRouteTarget.Blocked,
            WebSecurityPolicies.resolveSmartRouteTarget("   "),
        )
    }

    @Test
    fun bridgedMutationValidationRejectsNonHttpsUntrustedHostsAndReadOnlyMethods() {
        // Allowed HTTPS mutating methods on covered hosts
        assertNull(WebAssetCacheManager.validateBridgedMutationRequest("POST", "https://52dmeme.com/api/pet/feed"))
        assertNull(WebAssetCacheManager.validateBridgedMutationRequest("put", "https://cc.52dmeme.com/api/profile"))
        assertNull(WebAssetCacheManager.validateBridgedMutationRequest("PATCH", "https://52dmeme.com/api/note"))
        assertNull(WebAssetCacheManager.validateBridgedMutationRequest("DELETE", "https://img.52dmeme.com/api/temp"))

        // Reject non-HTTPS schemes
        val httpRejected = WebAssetCacheManager.validateBridgedMutationRequest("POST", "http://52dmeme.com/api/pet/feed")
        assertNotNull(httpRejected)
        assertEquals(403, httpRejected?.status)

        val fileRejected = WebAssetCacheManager.validateBridgedMutationRequest("POST", "file:///data/data/secret")
        assertNotNull(fileRejected)
        assertEquals(403, fileRejected?.status)

        // Reject non-covered hosts
        val evilHost = WebAssetCacheManager.validateBridgedMutationRequest("POST", "https://evil.com/steal")
        assertNotNull(evilHost)
        assertEquals(403, evilHost?.status)

        val spoofHost = WebAssetCacheManager.validateBridgedMutationRequest("POST", "https://52dmeme.com.evil.com/api")
        assertNotNull(spoofHost)
        assertEquals(403, spoofHost?.status)

        // Reject GET / HEAD / OPTIONS methods
        val getRejected = WebAssetCacheManager.validateBridgedMutationRequest("GET", "https://52dmeme.com/api/me")
        assertNotNull(getRejected)
        assertEquals(405, getRejected?.status)

        val headRejected = WebAssetCacheManager.validateBridgedMutationRequest("HEAD", "https://52dmeme.com/api/me")
        assertNotNull(headRejected)
        assertEquals(405, headRejected?.status)

        val optionsRejected = WebAssetCacheManager.validateBridgedMutationRequest("OPTIONS", "https://52dmeme.com/api/me")
        assertNotNull(optionsRejected)
        assertEquals(405, optionsRejected?.status)
    }

    @Test
    fun webNavigationPolicyBlocksDisallowedSchemesAndNonGestureExternalJumps() {
        val tracker = StealthExemptionTracker(ttlMs = 180_000L)

        // Internal HTTPS routes stay in WebView
        assertEquals(
            WebSecurityPolicies.WebNavigationDecision.ALLOW_IN_WEBVIEW,
            WebSecurityPolicies.evaluateWebNavigation(
                urlString = "https://52dmeme.com/pets",
                isForMainFrame = true,
                hasGesture = false,
            ),
        )
        assertEquals(
            WebSecurityPolicies.WebNavigationDecision.ALLOW_IN_WEBVIEW,
            WebSecurityPolicies.evaluateWebNavigation(
                urlString = "https://cc.52dmeme.com/novels/1",
                isForMainFrame = true,
                hasGesture = false,
            ),
        )

        // Disallowed URI schemes are always blocked even with user gesture
        listOf(
            "file:///etc/hosts",
            "content://com.android.providers.downloads/1",
            "intent://evil/#Intent;scheme=https;end",
            "javascript:alert(1)",
            "data:text/html,<script>alert(1)</script>",
            "weixin://dl/business/",
            "alipays://platformapi/startapp",
        ).forEach { blockedUrl ->
            val decision =
                WebSecurityPolicies.evaluateWebNavigation(
                    urlString = blockedUrl,
                    isForMainFrame = true,
                    hasGesture = true,
                )
            assertEquals("Expected $blockedUrl to be blocked", WebSecurityPolicies.WebNavigationDecision.BLOCK, decision)
        }

        // Allowed non-HTTP(S) schemes (mailto, tel) require user gesture
        assertEquals(
            WebSecurityPolicies.WebNavigationDecision.BLOCK,
            WebSecurityPolicies.evaluateWebNavigation(
                urlString = "mailto:support@52dmeme.com",
                isForMainFrame = true,
                hasGesture = false,
            ),
        )
        assertEquals(
            WebSecurityPolicies.WebNavigationDecision.CONFIRM_EXTERNAL_APP,
            WebSecurityPolicies.evaluateWebNavigation(
                urlString = "mailto:support@52dmeme.com",
                isForMainFrame = true,
                hasGesture = true,
            ),
        )
        assertEquals(
            WebSecurityPolicies.WebNavigationDecision.CONFIRM_EXTERNAL_APP,
            WebSecurityPolicies.evaluateWebNavigation(
                urlString = "tel:+8613800138000",
                isForMainFrame = true,
                hasGesture = true,
            ),
        )

        // External HTTP(S) links require user gesture and confirmation
        assertEquals(
            WebSecurityPolicies.WebNavigationDecision.BLOCK,
            WebSecurityPolicies.evaluateWebNavigation(
                urlString = "https://example.com/landing",
                isForMainFrame = true,
                hasGesture = false,
            ),
        )
        assertEquals(
            WebSecurityPolicies.WebNavigationDecision.CONFIRM_EXTERNAL_BROWSER,
            WebSecurityPolicies.evaluateWebNavigation(
                urlString = "https://example.com/landing",
                isForMainFrame = true,
                hasGesture = true,
            ),
        )

        // Subframe navigations block non-HTTPS schemes (e.g. intent/file/mailto)
        assertEquals(
            WebSecurityPolicies.WebNavigationDecision.BLOCK,
            WebSecurityPolicies.evaluateWebNavigation(
                urlString = "intent://evil/#Intent;end",
                isForMainFrame = false,
                hasGesture = true,
            ),
        )
        assertEquals(
            WebSecurityPolicies.WebNavigationDecision.BLOCK,
            WebSecurityPolicies.evaluateWebNavigation(
                urlString = "file:///etc/passwd",
                isForMainFrame = false,
                hasGesture = true,
            ),
        )
        assertEquals(
            WebSecurityPolicies.WebNavigationDecision.ALLOW_IN_WEBVIEW,
            WebSecurityPolicies.evaluateWebNavigation(
                urlString = "https://challenges.cloudflare.com/turnstile",
                isForMainFrame = false,
                hasGesture = false,
            ),
        )

        // Blocked navigation must never arm StealthExemptionTracker
        assertFalse(tracker.consumeShouldSuppress(1_000L))
    }
}
