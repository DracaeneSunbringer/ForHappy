package com.jinhuan.forhappy.core.util

import androidx.compose.ui.graphics.Color

enum class HexAlphaOrder {
    /** CSS `#RGBA` / `#RRGGBBAA` order where alpha is in the trailing nibble(s). */
    CSS_RGBA,

    /** Android `#ARGB` / `#AARRGGBB` order where alpha is in the leading nibble(s). */
    ANDROID_ARGB,
}

/**
 * Parses a hex color string into a Compose [Color] according to explicit alpha-channel ordering
 * and length rules, returning `null` if [raw] is blank, malformed, or has an unsupported length.
 */
fun parseHexColorOrNull(
    raw: String,
    alphaOrder: HexAlphaOrder,
    allowShortHex: Boolean = false,
    allowAlpha: Boolean = true,
): Color? {
    val clean = raw.trim().removePrefix("#")
    if (clean.isEmpty() || !clean.all(::isHexDigit)) return null
    val normalizedArgb =
        when (clean.length) {
            3 -> {
                if (!allowShortHex) return null
                "FF${clean[0]}${clean[0]}${clean[1]}${clean[1]}${clean[2]}${clean[2]}"
            }
            4 -> {
                if (!allowShortHex || !allowAlpha) return null
                when (alphaOrder) {
                    HexAlphaOrder.CSS_RGBA ->
                        "${clean[3]}${clean[3]}${clean[0]}${clean[0]}${clean[1]}${clean[1]}${clean[2]}${clean[2]}"
                    HexAlphaOrder.ANDROID_ARGB ->
                        "${clean[0]}${clean[0]}${clean[1]}${clean[1]}${clean[2]}${clean[2]}${clean[3]}${clean[3]}"
                }
            }
            6 -> "FF$clean"
            8 -> {
                if (!allowAlpha) return null
                when (alphaOrder) {
                    HexAlphaOrder.CSS_RGBA -> clean.substring(6, 8) + clean.substring(0, 6)
                    HexAlphaOrder.ANDROID_ARGB -> clean
                }
            }
            else -> return null
        }
    val argb = normalizedArgb.toLongOrNull(16) ?: return null
    return Color(argb)
}

private fun isHexDigit(ch: Char): Boolean = ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'
