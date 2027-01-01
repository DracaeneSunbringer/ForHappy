package com.jinhuan.forhappy.core.util

import java.security.MessageDigest

/**
 * Computes the lowercase hexadecimal SHA-256 digest of [input] encoded as UTF-8.
 */
fun sha256Hex(input: String): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(input.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
