package com.jinhuan.forhappy.core.util

import java.io.File
import java.security.MessageDigest

private const val SHA256_FILE_BUFFER_SIZE = 16 * 1024

private fun ByteArray.toLowerHex(): String = joinToString("") { "%02x".format(it) }

/**
 * Computes the lowercase hexadecimal SHA-256 digest of [input] encoded as UTF-8.
 */
fun sha256Hex(input: String): String = sha256Hex(input.toByteArray(Charsets.UTF_8))

/**
 * Computes the lowercase hexadecimal SHA-256 digest of [bytes].
 */
fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).toLowerHex()

/**
 * Computes the lowercase hexadecimal SHA-256 digest of [file] using a 16 KiB streaming buffer.
 */
fun sha256Hex(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(SHA256_FILE_BUFFER_SIZE)
    file.inputStream().use { input ->
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n > 0) md.update(buffer, 0, n)
        }
    }
    return md.digest().toLowerHex()
}
