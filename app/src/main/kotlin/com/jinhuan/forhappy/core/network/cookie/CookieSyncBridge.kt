package com.jinhuan.forhappy.core.network.cookie

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal interface WebViewCookieAdapter {
    fun setAcceptCookie(accept: Boolean)

    fun getCookie(url: String): String?

    fun setCookie(
        url: String,
        value: String,
    )

    fun flush()

    fun removeAllCookies()
}

private object AndroidWebViewCookieAdapter : WebViewCookieAdapter {
    override fun setAcceptCookie(accept: Boolean) {
        CookieManager.getInstance().setAcceptCookie(accept)
    }

    override fun getCookie(url: String): String? = CookieManager.getInstance().getCookie(url)

    override fun setCookie(
        url: String,
        value: String,
    ) {
        CookieManager.getInstance().setCookie(url, value)
    }

    override fun flush() {
        CookieManager.getInstance().flush()
    }

    override fun removeAllCookies() {
        val cm = CookieManager.getInstance()
        cm.removeAllCookies(null)
        cm.flush()
    }
}

/**
 * Bidirectional sync between OkHttp [PersistentCookieJar] and Android WebView [CookieManager]
 * so Turnstile/OAuth logins in [LoginWebSheet] immediately authenticate native OkHttp API calls
 * and vice versa, while preserving `HttpOnly`, host-only scope, and server-defined expiry.
 */
object CookieSyncBridge {
    private val SYNC_ORIGINS =
        listOf(
            "https://52dmeme.com/",
            "https://cc.52dmeme.com/",
            "https://img.52dmeme.com/",
        )

    fun syncResponseToWebView(
        url: HttpUrl,
        setCookieHeaders: List<String>,
    ) {
        if (setCookieHeaders.isEmpty()) return
        runCatching {
            val cm = CookieManager.getInstance()
            val urlStr = url.toString()
            for (header in setCookieHeaders) {
                cm.setCookie(urlStr, header)
            }
            cm.flush()
        }
    }

    fun pushJarToWebView(jar: PersistentCookieJar) {
        pushJarToWebView(jar, AndroidWebViewCookieAdapter)
    }

    internal fun pushJarToWebView(
        jar: PersistentCookieJar,
        adapter: WebViewCookieAdapter,
    ) {
        runCatching {
            adapter.setAcceptCookie(true)
            for (origin in SYNC_ORIGINS) {
                val url = origin.toHttpUrlOrNull() ?: continue
                for (ck in jar.loadPushableForUrl(url)) {
                    val str =
                        buildString {
                            append(ck.name).append('=').append(ck.value)
                            append("; Path=").append(ck.path)
                            if (!ck.hostOnly) append("; Domain=").append(ck.domain)
                            if (ck.secure) append("; Secure")
                            if (ck.httpOnly) append("; HttpOnly")
                        }
                    adapter.setCookie(origin, str)
                }
            }
            adapter.flush()
        }
    }

    fun pullFromWebViewToJar(jar: PersistentCookieJar) {
        pullFromWebViewToJar(jar, AndroidWebViewCookieAdapter)
    }

    internal fun pullFromWebViewToJar(
        jar: PersistentCookieJar,
        adapter: WebViewCookieAdapter,
    ) {
        runCatching {
            for (origin in SYNC_ORIGINS) {
                val url = origin.toHttpUrlOrNull() ?: continue
                val raw = adapter.getCookie(origin) ?: continue
                val updatedKnown = mutableListOf<Cookie>()
                val newlyDiscovered = mutableListOf<Cookie>()
                for (pair in raw.split(';')) {
                    val trimmed = pair.trim()
                    val eq = trimmed.indexOf('=')
                    if (eq <= 0) continue
                    val name = trimmed.substring(0, eq).trim()
                    val value = trimmed.substring(eq + 1).trim()
                    if (name.isEmpty()) continue

                    val existing = jar.findCookieForHost(url.host, name)
                    if (existing != null) {
                        if (existing.value == value) {
                            continue
                        }
                        val builder =
                            Cookie
                                .Builder()
                                .name(existing.name)
                                .value(value)
                                .path(existing.path)
                        if (existing.hostOnly) {
                            builder.hostOnlyDomain(existing.domain)
                        } else {
                            builder.domain(existing.domain)
                        }
                        if (existing.persistent) {
                            builder.expiresAt(existing.expiresAt)
                        }
                        if (existing.secure) builder.secure()
                        if (existing.httpOnly) builder.httpOnly()
                        val rebuilt = builder.build()
                        if (jar.isWebViewOriginated(url.host, name)) {
                            newlyDiscovered += rebuilt
                        } else {
                            updatedKnown += rebuilt
                        }
                    } else {
                        newlyDiscovered +=
                            Cookie
                                .Builder()
                                .name(name)
                                .value(value)
                                .hostOnlyDomain(url.host)
                                .path("/")
                                .secure()
                                .build()
                    }
                }
                if (updatedKnown.isNotEmpty()) {
                    jar.upsertCookies(url.host, updatedKnown, originatedFromWebView = false)
                }
                if (newlyDiscovered.isNotEmpty()) {
                    jar.upsertCookies(url.host, newlyDiscovered, originatedFromWebView = true)
                }
            }
        }
    }

    fun clearWebViewCookies() {
        runCatching {
            AndroidWebViewCookieAdapter.removeAllCookies()
        }
    }
}
