package com.jinhuan.forhappy.core.db

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and decrypts persisted cookie values stored in SQLite `cookie_store`.
 */
interface CookieValueCipher {
    fun encrypt(plaintext: String): String

    fun decrypt(storedValue: String): DecryptResult

    data class DecryptResult(
        val plaintext: String?,
        val needsReencrypt: Boolean = false,
    )

    companion object {
        const val CIPHER_PREFIX = "enc:v1:"
    }
}

/**
 * AES-256-GCM cipher backed by a provided [SecretKey] (used by [AndroidKeystoreCookieCipher]
 * on Android devices and directly in JVM unit tests).
 */
class AesGcmCookieValueCipher(
    private val keyProvider: () -> SecretKey,
) : CookieValueCipher {
    override fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        val key = keyProvider()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return CookieValueCipher.CIPHER_PREFIX + Base64.getEncoder().encodeToString(combined)
    }

    override fun decrypt(storedValue: String): CookieValueCipher.DecryptResult {
        if (storedValue.isEmpty()) return CookieValueCipher.DecryptResult(plaintext = "")
        if (!storedValue.startsWith(CookieValueCipher.CIPHER_PREFIX)) {
            // Legacy plaintext row from earlier app version: return plaintext and flag for migration.
            return CookieValueCipher.DecryptResult(plaintext = storedValue, needsReencrypt = true)
        }
        val payloadB64 = storedValue.removePrefix(CookieValueCipher.CIPHER_PREFIX)
        val combined =
            runCatching { Base64.getDecoder().decode(payloadB64) }.getOrNull()
                ?: return CookieValueCipher.DecryptResult(plaintext = null)
        if (combined.size <= GCM_IV_LENGTH_BYTES) {
            return CookieValueCipher.DecryptResult(plaintext = null)
        }
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH_BYTES)
        val ciphertext = combined.copyOfRange(GCM_IV_LENGTH_BYTES, combined.size)
        val plain =
            runCatching {
                val key = keyProvider()
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
                String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            }.getOrNull()
        return CookieValueCipher.DecryptResult(plaintext = plain, needsReencrypt = false)
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}

/**
 * Android Keystore-backed AES-256-GCM implementation for runtime cookie persistence.
 */
object AndroidKeystoreCookieCipher : CookieValueCipher {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "forhappy_cookie_store_aes256_v1"

    private val delegate = AesGcmCookieValueCipher { getOrCreateKey() }

    override fun encrypt(plaintext: String): String = delegate.encrypt(plaintext)

    override fun decrypt(storedValue: String): CookieValueCipher.DecryptResult = delegate.decrypt(storedValue)

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec =
            KeyGenParameterSpec
                .Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }
}
