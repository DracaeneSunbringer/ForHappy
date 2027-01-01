package com.jinhuan.forhappy

import com.jinhuan.forhappy.core.db.AesGcmCookieValueCipher
import com.jinhuan.forhappy.core.db.CookiePersistenceStore
import com.jinhuan.forhappy.core.db.CookieValueCipher
import com.jinhuan.forhappy.core.db.ForHappyDatabase
import com.jinhuan.forhappy.core.network.cookie.CookieSyncBridge
import com.jinhuan.forhappy.core.network.cookie.PersistentCookieJar
import com.jinhuan.forhappy.core.network.cookie.WebViewCookieAdapter
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.crypto.KeyGenerator

class CookieSecurityTest {
    private class InMemoryCookieStore : CookiePersistenceStore {
        val rows = linkedMapOf<String, ForHappyDatabase.PersistedCookie>()

        private fun keyOf(c: ForHappyDatabase.PersistedCookie): String = "${c.host}|${c.domain}|${c.path}|${c.name}"

        override fun loadAllCookiesBlocking(): List<ForHappyDatabase.PersistedCookie> {
            val now = System.currentTimeMillis()
            return rows.values.filter { it.expiresAtMs > now }
        }

        override fun upsertCookiesBlocking(cookies: List<ForHappyDatabase.PersistedCookie>) {
            val now = System.currentTimeMillis()
            for (c in cookies) {
                if (c.expiresAtMs <= now || c.value.isEmpty()) {
                    rows.remove(keyOf(c))
                } else {
                    rows[keyOf(c)] = c
                }
            }
        }

        override fun clearAllCookiesBlocking() {
            rows.clear()
        }
    }

    private class FakeWebViewCookieAdapter : WebViewCookieAdapter {
        val cookiesByOrigin = linkedMapOf<String, String>()
        val setCookieCalls = mutableListOf<Pair<String, String>>()
        var acceptCookies = false
        var flushedCount = 0

        override fun setAcceptCookie(accept: Boolean) {
            acceptCookies = accept
        }

        override fun getCookie(url: String): String? = cookiesByOrigin[url]

        override fun setCookie(
            url: String,
            value: String,
        ) {
            setCookieCalls += url to value
        }

        override fun flush() {
            flushedCount++
        }

        override fun removeAllCookies() {
            cookiesByOrigin.clear()
            setCookieCalls.clear()
        }
    }

    @Test
    fun cookieSyncBridge_preservesHttpOnlyHostOnlyAndExpiryAcrossPullAndPush() {
        val store = InMemoryCookieStore()
        val jar = PersistentCookieJar(store)
        val url = "https://52dmeme.com/".toHttpUrl()
        val expectedMaxAgeSec = 7200L

        jar.saveFromResponse(
            url,
            listOf("session_id=tok_initial; Path=/; Max-Age=$expectedMaxAgeSec; Secure; HttpOnly"),
        )

        val before = jar.loadForUrl(url).single { it.name == "session_id" }
        assertTrue(before.httpOnly)
        assertTrue(before.hostOnly)
        assertTrue(before.secure)
        assertTrue(before.persistent)
        val originalExpiry = before.expiresAt

        val adapter = FakeWebViewCookieAdapter()
        // Case 1: WebView reports same cookie value -> attributes and expiry stay intact
        adapter.cookiesByOrigin["https://52dmeme.com/"] = "session_id=tok_initial"
        CookieSyncBridge.pullFromWebViewToJar(jar, adapter)

        val afterSame = jar.loadForUrl(url).single { it.name == "session_id" }
        assertEquals("tok_initial", afterSame.value)
        assertTrue(afterSame.httpOnly)
        assertTrue(afterSame.hostOnly)
        assertTrue(afterSame.secure)
        assertEquals(originalExpiry, afterSame.expiresAt)

        // Case 2: WebView rotates session cookie value -> value updates while HttpOnly/hostOnly/expiry preserved
        adapter.cookiesByOrigin["https://52dmeme.com/"] = "session_id=tok_rotated"
        CookieSyncBridge.pullFromWebViewToJar(jar, adapter)

        val afterRotated = jar.loadForUrl(url).single { it.name == "session_id" }
        assertEquals("tok_rotated", afterRotated.value)
        assertTrue(afterRotated.httpOnly)
        assertTrue(afterRotated.hostOnly)
        assertTrue(afterRotated.secure)
        assertEquals(originalExpiry, afterRotated.expiresAt)

        // Push back to WebView must keep HttpOnly & Secure and omit wildcard Domain
        CookieSyncBridge.pushJarToWebView(jar, adapter)
        val pushed = adapter.setCookieCalls.firstOrNull { it.first == "https://52dmeme.com/" }?.second
        assertNotNull(pushed)
        assertTrue(pushed!!.contains("session_id=tok_rotated"))
        assertTrue(pushed.contains("; HttpOnly"))
        assertTrue(pushed.contains("; Secure"))
        assertFalse("Host-only cookie must not emit Domain=", pushed.contains("; Domain="))
    }

    @Test
    fun cookieSyncBridge_newWebViewCookieUsesHostOnlyAndIsNotDowngradedOnPush() {
        val store = InMemoryCookieStore()
        val jar = PersistentCookieJar(store)
        val adapter = FakeWebViewCookieAdapter()
        adapter.cookiesByOrigin["https://52dmeme.com/"] = "oauth_sess=secret_from_webview"

        CookieSyncBridge.pullFromWebViewToJar(jar, adapter)

        val url = "https://52dmeme.com/".toHttpUrl()
        val pulled = jar.loadForUrl(url).single { it.name == "oauth_sess" }
        assertTrue("Newly discovered WebView cookie must be host-only", pulled.hostOnly)
        assertTrue(pulled.secure)
        assertFalse("Newly discovered WebView cookie must not force 30-day persistence", pulled.persistent)
        assertTrue("Non-persistent session cookie should not be persisted to DB", store.rows.isEmpty())

        // Pushing jar back to WebView must NOT overwrite WebView-originated opaque cookie without HttpOnly
        CookieSyncBridge.pushJarToWebView(jar, adapter)
        assertTrue(
            "WebView-originated opaque cookie should not be pushed back without HttpOnly",
            adapter.setCookieCalls.none { it.second.startsWith("oauth_sess=") },
        )
    }

    @Test
    fun persistentCookieJar_doesNotForce30DayExpiryOnSessionCookies() {
        val store = InMemoryCookieStore()
        val jar = PersistentCookieJar(store)
        val url = "https://52dmeme.com/".toHttpUrl()

        jar.saveFromResponse(
            url,
            listOf(
                "ephemeral_sid=abc123; Path=/; Secure; HttpOnly",
                "remember_me=xyz789; Path=/; Max-Age=3600; Secure; HttpOnly",
            ),
        )

        val loaded = jar.loadForUrl(url)
        assertEquals(2, loaded.size)
        assertFalse(loaded.first { it.name == "ephemeral_sid" }.persistent)
        assertTrue(loaded.first { it.name == "remember_me" }.persistent)

        // Only the persistent cookie is written to DB, with server-defined expiry (not 30 days)
        assertEquals(1, store.rows.size)
        val persisted = store.rows.values.single()
        assertEquals("remember_me", persisted.name)
        val deltaMs = persisted.expiresAtMs - System.currentTimeMillis()
        assertTrue("Expected ~1h server expiry, got ${deltaMs}ms", deltaMs in 3_500_000L..3_700_000L)
    }

    @Test
    fun cookieValueCipher_encryptsAndDecryptsAesGcmAndMigratesLegacyPlaintext() {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        val secretKey = keyGen.generateKey()
        val cipher = AesGcmCookieValueCipher { secretKey }

        val encrypted1 = cipher.encrypt("super_secret_cookie_value")
        val encrypted2 = cipher.encrypt("super_secret_cookie_value")
        assertTrue(encrypted1.startsWith(CookieValueCipher.CIPHER_PREFIX))
        assertNotEquals("Each encryption must use a fresh random IV", encrypted1, encrypted2)
        assertFalse(encrypted1.contains("super_secret_cookie_value"))

        val decrypted = cipher.decrypt(encrypted1)
        assertEquals("super_secret_cookie_value", decrypted.plaintext)
        assertFalse(decrypted.needsReencrypt)

        // Legacy plaintext migration path
        val legacy = cipher.decrypt("legacy_plaintext_cookie")
        assertEquals("legacy_plaintext_cookie", legacy.plaintext)
        assertTrue(legacy.needsReencrypt)

        // Corrupted ciphertext fails closed without crashing
        val corrupted = cipher.decrypt("${CookieValueCipher.CIPHER_PREFIX}!!!invalid-base64!!!")
        assertNull(corrupted.plaintext)
    }

    @Test
    fun androidManifestAndBackupXml_excludeCookieStorageFromBackups() {
        val manifestFile =
            listOf(
                File("src/main/AndroidManifest.xml"),
                File("app/src/main/AndroidManifest.xml"),
            ).first { it.isFile }
        val manifestText = manifestFile.readText()
        assertTrue(manifestText.contains("""android:allowBackup="false""""))
        assertTrue(manifestText.contains("""android:dataExtractionRules="@xml/data_extraction_rules""""))
        assertTrue(manifestText.contains("""android:fullBackupContent="@xml/backup_rules""""))

        val xmlDir = File(manifestFile.parentFile, "res/xml")
        val backupRules = File(xmlDir, "backup_rules.xml").readText()
        val extractionRules = File(xmlDir, "data_extraction_rules.xml").readText()

        for (rules in listOf(backupRules, extractionRules)) {
            assertTrue(rules.contains("forhappy.db"))
            assertTrue(rules.contains("forhappy.db-wal"))
            assertTrue(rules.contains("forhappy.db-shm"))
            assertTrue(rules.contains("app_webview"))
        }
    }
}
