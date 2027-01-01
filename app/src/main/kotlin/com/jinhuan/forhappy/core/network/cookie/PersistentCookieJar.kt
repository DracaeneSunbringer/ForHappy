package com.jinhuan.forhappy.core.network.cookie

import com.jinhuan.forhappy.core.db.CookiePersistenceStore
import com.jinhuan.forhappy.core.db.ForHappyDatabase
import okhttp3.Cookie
import okhttp3.HttpUrl
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Persistent Cookie store keyed strictly by the original HTTPS host/url rather than the
 * `127.0.0.1` local Rust gateway address.
 */
class PersistentCookieJar(
    private val store: CookiePersistenceStore,
) {
    private val memory = CopyOnWriteArrayList<CookieEntry>()

    private data class CookieEntry(
        val originHost: String,
        val cookie: Cookie,
        val originatedFromWebView: Boolean = false,
    )

    init {
        reloadFromDb()
    }

    fun reloadFromDb() {
        memory.clear()
        for (row in store.loadAllCookiesBlocking()) {
            val builder =
                Cookie
                    .Builder()
                    .name(row.name)
                    .value(row.value)
                    .expiresAt(row.expiresAtMs)
                    .path(row.path)
            if (row.hostOnly) builder.hostOnlyDomain(row.domain) else builder.domain(row.domain)
            if (row.secure) builder.secure()
            if (row.httpOnly) builder.httpOnly()
            memory += CookieEntry(row.host, builder.build(), originatedFromWebView = false)
        }
    }

    fun saveFromResponse(
        url: HttpUrl,
        setCookieHeaders: List<String>,
    ) {
        if (setCookieHeaders.isEmpty()) return
        val parsed = setCookieHeaders.mapNotNull { Cookie.parse(url, it) }
        if (parsed.isEmpty()) return
        upsertCookies(url.host.lowercase(), parsed, originatedFromWebView = false)
    }

    fun upsertCookies(
        originHost: String,
        cookies: List<Cookie>,
        originatedFromWebView: Boolean = false,
    ) {
        val now = System.currentTimeMillis()
        val toPersist = mutableListOf<ForHappyDatabase.PersistedCookie>()

        for (ck in cookies) {
            memory.removeAll {
                it.cookie.name == ck.name &&
                    it.cookie.domain.equals(ck.domain, ignoreCase = true) &&
                    it.cookie.path == ck.path
            }
            val expired = (ck.persistent && ck.expiresAt <= now) || ck.value.isEmpty()
            if (!expired) {
                memory += CookieEntry(originHost, ck, originatedFromWebView = originatedFromWebView)
            }
            if (!expired && ck.persistent) {
                toPersist +=
                    ForHappyDatabase.PersistedCookie(
                        host = originHost,
                        name = ck.name,
                        value = ck.value,
                        domain = ck.domain,
                        path = ck.path,
                        expiresAtMs = ck.expiresAt,
                        secure = ck.secure,
                        httpOnly = ck.httpOnly,
                        hostOnly = ck.hostOnly,
                    )
            } else {
                // Non-persistent session cookies stay in-memory only; remove any stale persisted row.
                toPersist +=
                    ForHappyDatabase.PersistedCookie(
                        host = originHost,
                        name = ck.name,
                        value = "",
                        domain = ck.domain,
                        path = ck.path,
                        expiresAtMs = 0L,
                        secure = ck.secure,
                        httpOnly = ck.httpOnly,
                        hostOnly = ck.hostOnly,
                    )
            }
        }
        store.upsertCookiesBlocking(toPersist)
    }

    internal fun findCookieForHost(
        host: String,
        name: String,
    ): Cookie? {
        val now = System.currentTimeMillis()
        val lowerHost = host.lowercase()
        return memory
            .asSequence()
            .map { it.cookie }
            .filter { it.name == name && it.expiresAt > now }
            .firstOrNull { ck ->
                val domain = ck.domain.lowercase()
                if (ck.hostOnly) {
                    lowerHost == domain
                } else {
                    lowerHost == domain || lowerHost.endsWith(".$domain")
                }
            }
    }

    internal fun isWebViewOriginated(
        host: String,
        name: String,
    ): Boolean {
        val now = System.currentTimeMillis()
        val lowerHost = host.lowercase()
        return memory
            .asSequence()
            .filter { it.cookie.name == name && it.cookie.expiresAt > now }
            .firstOrNull { entry ->
                val domain = entry.cookie.domain.lowercase()
                if (entry.cookie.hostOnly) {
                    lowerHost == domain
                } else {
                    lowerHost == domain || lowerHost.endsWith(".$domain")
                }
            }?.originatedFromWebView
            ?: false
    }

    fun loadForUrl(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return memory
            .asSequence()
            .map { it.cookie }
            .filter { it.expiresAt > now && it.matches(url) }
            .toList()
    }

    internal fun loadPushableForUrl(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return memory
            .asSequence()
            .filter { !it.originatedFromWebView && it.cookie.expiresAt > now && it.cookie.matches(url) }
            .map { it.cookie }
            .toList()
    }

    fun buildCookieHeader(url: HttpUrl): String? {
        val list = loadForUrl(url)
        if (list.isEmpty()) return null
        return list.joinToString("; ") { "${it.name}=${it.value}" }
    }

    fun hasSessionCookieFor(host: String = "52dmeme.com"): Boolean {
        val now = System.currentTimeMillis()
        return memory.any {
            it.cookie.expiresAt > now &&
                (host == it.cookie.domain || host.endsWith(".${it.cookie.domain}")) &&
                it.cookie.value.isNotBlank()
        }
    }

    fun clearAll() {
        memory.clear()
        store.clearAllCookiesBlocking()
    }
}
