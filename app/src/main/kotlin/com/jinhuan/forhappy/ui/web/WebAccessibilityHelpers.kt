package com.jinhuan.forhappy.ui.web

import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jinhuan.forhappy.ui.theme.LocalForHappyPalette

internal object WebAccessibilityHelpers {
    const val DEFAULT_STATUS_NOTICE_DELAY_MS: Long = 2_500L
    const val ACCESSIBILITY_STATUS_NOTICE_DELAY_MS: Long = 8_000L

    // Chromium net::ERR_ABORTED (-3)
    private const val CHROMIUM_ERR_ABORTED: Int = -3

    private val RAW_URL_TITLE_REGEX =
        Regex(
            "^((https?://|file://|about:|data:|javascript:)\\S*|([a-z0-9-]+\\.)+[a-z]{2,}(/\\S*)?)$",
            RegexOption.IGNORE_CASE,
        )

    /**
     * Sanitizes a `WebChromeClient.onReceivedTitle` string for WCAG 2.2 SC 2.4.2 (Page Titled).
     * Ignores null/blank strings, `about:blank`, and raw URL strings, falling back to [fallbackTitle].
     */
    fun sanitizeWebPageTitle(
        receivedTitle: String?,
        fallbackTitle: String,
    ): String {
        val candidate = receivedTitle?.trim().orEmpty()
        if (candidate.isEmpty()) return fallbackTitle
        if (candidate.equals("about:blank", ignoreCase = true)) return fallbackTitle
        if (!candidate.contains(' ') && RAW_URL_TITLE_REGEX.matches(candidate)) {
            return fallbackTitle
        }
        return candidate
    }

    /**
     * Determines whether the floating capsule's 3-second auto-hide timer should run.
     * Pauses auto-hide whenever assistive services are active or the user pinned the bar
     * (WCAG 2.2 SC 2.2.1 Timing Adjustable).
     */
    fun shouldAutoHideFloatingCapsule(
        floatingCapsule: Boolean,
        capsuleVisible: Boolean,
        showOverflowMenu: Boolean,
        isAccessibilityActive: Boolean,
        isCapsulePinned: Boolean,
    ): Boolean {
        if (!floatingCapsule || !capsuleVisible || showOverflowMenu) return false
        if (isAccessibilityActive || isCapsulePinned) return false
        return true
    }

    /**
     * Returns an extended dismiss delay for `statusNotice` banners when accessibility services
     * are active so screen readers have time to announce the message (WCAG 2.2 SC 4.1.3).
     */
    fun statusNoticeDismissDelayMs(isAccessibilityActive: Boolean): Long =
        if (isAccessibilityActive) {
            ACCESSIBILITY_STATUS_NOTICE_DELAY_MS
        } else {
            DEFAULT_STATUS_NOTICE_DELAY_MS
        }

    /**
     * Filters `WebViewClient.onReceivedError` callbacks so subresource failures and aborted
     * navigations do not replace valid page content with the error retry panel.
     */
    fun shouldShowMainFrameWebError(
        isForMainFrame: Boolean,
        errorCode: Int,
        description: String? = null,
    ): Boolean {
        if (!isForMainFrame) return false
        if (errorCode == CHROMIUM_ERR_ABORTED) return false
        if (description?.contains("ERR_ABORTED", ignoreCase = true) == true) return false
        return true
    }

    /**
     * Filters `WebViewClient.onReceivedHttpError` callbacks so only main-frame 4xx/5xx responses
     * trigger the error retry panel.
     */
    fun shouldShowMainFrameHttpError(
        isForMainFrame: Boolean,
        statusCode: Int,
    ): Boolean {
        if (!isForMainFrame) return false
        return statusCode >= 400
    }

    /**
     * Builds a clear Chinese error summary for the WebView retry panel.
     */
    fun formatWebLoadErrorMessage(
        errorCode: Int? = null,
        httpStatus: Int? = null,
        description: String? = null,
    ): String {
        if (httpStatus != null && httpStatus >= 400) {
            return "页面返回错误状态（HTTP $httpStatus），请稍后重试。"
        }
        val cleanDesc = description?.trim().orEmpty()
        return when (errorCode) {
            WebViewClient.ERROR_HOST_LOOKUP,
            WebViewClient.ERROR_CONNECT,
            -> "无法连接到服务器，请检查网络后重试。"
            WebViewClient.ERROR_TIMEOUT -> "页面加载超时，请点击重试。"
            WebViewClient.ERROR_FAILED_SSL_HANDSHAKE -> "安全连接建立失败，请检查网络环境后重试。"
            else ->
                if (cleanDesc.isNotEmpty()) {
                    "页面加载失败（$cleanDesc），请点击重试。"
                } else {
                    "页面加载失败，请点击重试。"
                }
        }
    }

    /**
     * Generates a JavaScript snippet that defines `window.__fhSyncModalInert(enabled)` and applies
     * `inert` + `aria-hidden="true"` to background DOM elements behind open modal `<dialog>`
     * elements (WCAG 2.2 SC 2.4.3 Focus Order).
     *
     * Handles both sibling `<dialog>` elements outside `#main` and `<dialog>` elements nested
     * inside `#main` without making the open dialog itself inert.
     */
    fun buildModalInertScript(isModalHostPage: Boolean): String {
        val enabledLiteral = if (isModalHostPage) "true" else "false"
        return """
            (function(){
              function clearInert(){
                var prev = document.querySelectorAll('[data-fh-inert="1"]');
                for (var i = 0; i < prev.length; i++) {
                  prev[i].inert = false;
                  prev[i].removeAttribute('inert');
                  prev[i].removeAttribute('aria-hidden');
                  prev[i].removeAttribute('data-fh-inert');
                }
              }
              function markInert(el){
                if (!el || el.nodeType !== 1) return;
                el.inert = true;
                el.setAttribute('aria-hidden', 'true');
                el.setAttribute('data-fh-inert', '1');
              }
              window.__fhSyncModalInert = function(enabled){
                clearInert();
                if (!enabled) return;
                var mainEl = document.getElementById('main');
                if (!mainEl) return;
                var openDialogs = Array.prototype.slice.call(document.querySelectorAll('dialog[open]'));
                var nestedDialogs = openDialogs.filter(function(d){ return mainEl.contains(d); });
                if (nestedDialogs.length === 0) {
                  markInert(mainEl);
                  return;
                }
                // Walk from each nested open dialog up to #main, isolating non-dialog sibling subtrees.
                var keepSet = [];
                nestedDialogs.forEach(function(d){
                  var cur = d;
                  while (cur && cur !== mainEl) {
                    if (keepSet.indexOf(cur) === -1) keepSet.push(cur);
                    cur = cur.parentElement;
                  }
                });
                keepSet.forEach(function(node){
                  var parent = node.parentElement;
                  if (!parent || !mainEl.contains(parent)) return;
                  var siblings = parent.children;
                  for (var j = 0; j < siblings.length; j++) {
                    var sib = siblings[j];
                    if (keepSet.indexOf(sib) === -1 && nestedDialogs.indexOf(sib) === -1) {
                      markInert(sib);
                    }
                  }
                });
              };
              if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', function(){
                  window.__fhSyncModalInert($enabledLiteral);
                }, { once: true });
              } else {
                window.__fhSyncModalInert($enabledLiteral);
              }
            })();
            """.trimIndent()
    }
}

@Composable
internal fun WebLoadErrorPanel(
    title: String = "页面加载失败",
    message: String,
    onRetry: (() -> Unit)? = null,
    onSecondaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String = "返回",
    modifier: Modifier = Modifier,
) {
    val palette = LocalForHappyPalette.current
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(palette.bg)
                .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 2.dp,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = palette.danger,
                    modifier = Modifier.size(34.dp),
                )
                Text(
                    text = title,
                    color = palette.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = message,
                    color = palette.muted,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (onSecondaryAction != null) {
                        OutlinedButton(onClick = onSecondaryAction) {
                            Text(secondaryActionLabel)
                        }
                    }
                    if (onRetry != null) {
                        Button(
                            onClick = onRetry,
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = palette.primary,
                                    contentColor = palette.onPrimary,
                                ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text("重新加载")
                        }
                    }
                }
            }
        }
    }
}
