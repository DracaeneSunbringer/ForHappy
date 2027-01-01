package com.jinhuan.forhappy.ui.web

import android.webkit.WebViewClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAccessibilityHelpersTest {

    @Test
    fun sanitizeWebPageTitleIgnoresBlankAboutBlankAndRawUrls() {
        assertEquals("默认标题", WebAccessibilityHelpers.sanitizeWebPageTitle(null, "默认标题"))
        assertEquals("默认标题", WebAccessibilityHelpers.sanitizeWebPageTitle("   ", "默认标题"))
        assertEquals("默认标题", WebAccessibilityHelpers.sanitizeWebPageTitle("about:blank", "默认标题"))
        assertEquals("默认标题", WebAccessibilityHelpers.sanitizeWebPageTitle("ABOUT:BLANK", "默认标题"))
        assertEquals(
            "登录 52dmeme.com",
            WebAccessibilityHelpers.sanitizeWebPageTitle("https://52dmeme.com/auth/login", "登录 52dmeme.com"),
        )
        assertEquals(
            "登录 52dmeme.com",
            WebAccessibilityHelpers.sanitizeWebPageTitle("http://example.com/oauth", "登录 52dmeme.com"),
        )
        assertEquals(
            "默认标题",
            WebAccessibilityHelpers.sanitizeWebPageTitle("52dmeme.com/pets", "默认标题"),
        )
    }

    @Test
    fun sanitizeWebPageTitlePreservesHumanReadableDocumentTitles() {
        assertEquals("鱼鱼谷 · 尽欢", WebAccessibilityHelpers.sanitizeWebPageTitle("  鱼鱼谷 · 尽欢  ", "探索页面"))
        assertEquals("Sign in to GitHub", WebAccessibilityHelpers.sanitizeWebPageTitle("Sign in to GitHub", "登录 52dmeme.com"))
        assertEquals("站内书房", WebAccessibilityHelpers.sanitizeWebPageTitle("站内书房", "探索页面"))
    }

    @Test
    fun floatingCapsuleAutoHidePausesWhenAccessibilityActiveOrPinnedOrMenuOpen() {
        assertTrue(
            WebAccessibilityHelpers.shouldAutoHideFloatingCapsule(
                floatingCapsule = true,
                capsuleVisible = true,
                showOverflowMenu = false,
                isAccessibilityActive = false,
                isCapsulePinned = false,
            ),
        )
        // Paused when TalkBack / accessibility services are active (WCAG 2.2 SC 2.2.1)
        assertFalse(
            WebAccessibilityHelpers.shouldAutoHideFloatingCapsule(
                floatingCapsule = true,
                capsuleVisible = true,
                showOverflowMenu = false,
                isAccessibilityActive = true,
                isCapsulePinned = false,
            ),
        )
        // Paused when user pinned the floating capsule
        assertFalse(
            WebAccessibilityHelpers.shouldAutoHideFloatingCapsule(
                floatingCapsule = true,
                capsuleVisible = true,
                showOverflowMenu = false,
                isAccessibilityActive = false,
                isCapsulePinned = true,
            ),
        )
        // Paused when overflow menu is expanded
        assertFalse(
            WebAccessibilityHelpers.shouldAutoHideFloatingCapsule(
                floatingCapsule = true,
                capsuleVisible = true,
                showOverflowMenu = true,
                isAccessibilityActive = false,
                isCapsulePinned = false,
            ),
        )
        // Disabled when floating capsule mode is off or already hidden
        assertFalse(
            WebAccessibilityHelpers.shouldAutoHideFloatingCapsule(
                floatingCapsule = false,
                capsuleVisible = true,
                showOverflowMenu = false,
                isAccessibilityActive = false,
                isCapsulePinned = false,
            ),
        )
        assertFalse(
            WebAccessibilityHelpers.shouldAutoHideFloatingCapsule(
                floatingCapsule = true,
                capsuleVisible = false,
                showOverflowMenu = false,
                isAccessibilityActive = false,
                isCapsulePinned = false,
            ),
        )
    }

    @Test
    fun statusNoticeDismissDelayExtendsWhenAccessibilityIsActive() {
        assertEquals(
            WebAccessibilityHelpers.DEFAULT_STATUS_NOTICE_DELAY_MS,
            WebAccessibilityHelpers.statusNoticeDismissDelayMs(isAccessibilityActive = false),
        )
        assertEquals(
            WebAccessibilityHelpers.ACCESSIBILITY_STATUS_NOTICE_DELAY_MS,
            WebAccessibilityHelpers.statusNoticeDismissDelayMs(isAccessibilityActive = true),
        )
        assertTrue(
            WebAccessibilityHelpers.statusNoticeDismissDelayMs(true) >
                WebAccessibilityHelpers.statusNoticeDismissDelayMs(false),
        )
    }

    @Test
    fun mainFrameErrorFilteringIgnoresSubresourcesAndAbortedNavigations() {
        assertFalse(
            WebAccessibilityHelpers.shouldShowMainFrameWebError(
                isForMainFrame = false,
                errorCode = WebViewClient.ERROR_HOST_LOOKUP,
                description = "net::ERR_NAME_NOT_RESOLVED",
            ),
        )
        assertFalse(
            WebAccessibilityHelpers.shouldShowMainFrameWebError(
                isForMainFrame = true,
                errorCode = -3,
                description = "net::ERR_ABORTED",
            ),
        )
        assertFalse(
            WebAccessibilityHelpers.shouldShowMainFrameWebError(
                isForMainFrame = true,
                errorCode = WebViewClient.ERROR_UNKNOWN,
                description = "net::ERR_ABORTED",
            ),
        )
        assertTrue(
            WebAccessibilityHelpers.shouldShowMainFrameWebError(
                isForMainFrame = true,
                errorCode = WebViewClient.ERROR_CONNECT,
                description = "net::ERR_CONNECTION_REFUSED",
            ),
        )
    }

    @Test
    fun mainFrameHttpErrorFilteringRequiresMainFrameAnd4xxOr5xxStatus() {
        assertFalse(WebAccessibilityHelpers.shouldShowMainFrameHttpError(isForMainFrame = false, statusCode = 500))
        assertFalse(WebAccessibilityHelpers.shouldShowMainFrameHttpError(isForMainFrame = true, statusCode = 200))
        assertFalse(WebAccessibilityHelpers.shouldShowMainFrameHttpError(isForMainFrame = true, statusCode = 302))
        assertTrue(WebAccessibilityHelpers.shouldShowMainFrameHttpError(isForMainFrame = true, statusCode = 404))
        assertTrue(WebAccessibilityHelpers.shouldShowMainFrameHttpError(isForMainFrame = true, statusCode = 502))
    }

    @Test
    fun formatWebLoadErrorMessageProducesReadableChineseFeedback() {
        assertTrue(WebAccessibilityHelpers.formatWebLoadErrorMessage(httpStatus = 503).contains("HTTP 503"))
        assertTrue(
            WebAccessibilityHelpers.formatWebLoadErrorMessage(errorCode = WebViewClient.ERROR_TIMEOUT).contains("超时"),
        )
        assertTrue(
            WebAccessibilityHelpers.formatWebLoadErrorMessage(errorCode = WebViewClient.ERROR_HOST_LOOKUP).contains("网络"),
        )
    }

    @Test
    fun buildModalInertScriptTogglesInertAndAriaHiddenAndHandlesNestedDialogs() {
        val enabledScript = WebAccessibilityHelpers.buildModalInertScript(isModalHostPage = true)
        assertTrue(enabledScript.contains("window.__fhSyncModalInert"))
        assertTrue(enabledScript.contains("inert"))
        assertTrue(enabledScript.contains("aria-hidden"))
        assertTrue(enabledScript.contains("mainEl.contains(d)"))
        assertTrue(enabledScript.contains("window.__fhSyncModalInert(true)"))

        val disabledScript = WebAccessibilityHelpers.buildModalInertScript(isModalHostPage = false)
        assertTrue(disabledScript.contains("window.__fhSyncModalInert(false)"))
        assertTrue(disabledScript.contains("removeAttribute('aria-hidden')"))
        assertTrue(disabledScript.contains("removeAttribute('inert')"))
    }
}
