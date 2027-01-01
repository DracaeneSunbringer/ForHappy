package com.jinhuan.forhappy.core.util

import androidx.compose.ui.graphics.Color
import com.jinhuan.forhappy.core.cosmetics.ChatBubbleCosmetics
import com.jinhuan.forhappy.ui.me.parseHexColor as parseMeHexColor
import com.jinhuan.forhappy.ui.theme.parseHexColorOrNull as parseThemeHexColorOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class SharedUtilityHelpersTest {

    @Test
    fun sha256HexComputesKnownUtf8Digests() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256Hex(""),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc"),
        )
        // Multi-byte UTF-8 input ("欢欢")
        assertEquals(
            "c2c9a422dcc83403370b667f377dc68a38d2c9667848a12d97e862caf55ad6b6",
            sha256Hex("欢欢"),
        )
    }

    @Test
    fun sha256HexByteArrayComputesEmptyKnownAndBinaryDigests() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256Hex(ByteArray(0)),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc".toByteArray(Charsets.UTF_8)),
        )
        assertEquals(
            sha256Hex("欢欢"),
            sha256Hex("欢欢".toByteArray(Charsets.UTF_8)),
        )
        // Binary bytes including high-bit (>= 0x80) values
        val binary = byteArrayOf(0x00, 0x0f, 0x7f, 0x80.toByte(), 0xff.toByte())
        assertEquals(
            "9d67e63e5d5eba2386e62f2e9b21cb4effaf101a72b0dc4f34772557f0cb96b8",
            sha256Hex(binary),
        )
    }

    @Test
    fun sha256HexFileComputesEmptyKnownAndMultiChunkDigestsAndPropagatesIoError() {
        val tempDir = Files.createTempDirectory("forhappy_hash_utils").toFile()
        val emptyFile = File(tempDir, "empty.bin")
        val smallFile = File(tempDir, "abc.bin")
        val largeFile = File(tempDir, "large.bin")
        val missingFile = File(tempDir, "missing.bin")
        try {
            emptyFile.writeBytes(ByteArray(0))
            assertEquals(
                "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                sha256Hex(emptyFile),
            )

            smallFile.writeBytes("abc".toByteArray(Charsets.UTF_8))
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                sha256Hex(smallFile),
            )

            // Exceed 16 KiB buffer boundary (40 KiB + 123 bytes)
            val largePayload = ByteArray(40 * 1024 + 123) { idx -> ((idx * 31 + 17) and 0xFF).toByte() }
            largeFile.writeBytes(largePayload)
            assertEquals(sha256Hex(largePayload), sha256Hex(largeFile))

            assertThrows(IOException::class.java) {
                sha256Hex(missingFile)
            }
        } finally {
            emptyFile.delete()
            smallFile.delete()
            largeFile.delete()
            tempDir.delete()
        }
    }

    @Test
    fun parseHexColorOrNullHandlesCssRgbaAndAndroidArgbModes() {
        // 3-digit short hex
        assertEquals(
            Color(0xFFFF8800L),
            parseHexColorOrNull("#f80", HexAlphaOrder.CSS_RGBA, allowShortHex = true, allowAlpha = true),
        )
        assertNull(
            parseHexColorOrNull("#f80", HexAlphaOrder.ANDROID_ARGB, allowShortHex = false, allowAlpha = true),
        )

        // 4-digit short hex with alpha
        assertEquals(
            Color(0x88FF0044L),
            parseHexColorOrNull("#f048", HexAlphaOrder.CSS_RGBA, allowShortHex = true, allowAlpha = true),
        )
        assertEquals(
            Color(0x88FF0044L),
            parseHexColorOrNull("#8f04", HexAlphaOrder.ANDROID_ARGB, allowShortHex = true, allowAlpha = true),
        )
        assertNull(
            parseHexColorOrNull("#f048", HexAlphaOrder.CSS_RGBA, allowShortHex = true, allowAlpha = false),
        )

        // 6-digit RGB hex
        assertEquals(
            Color(0xFF123456L),
            parseHexColorOrNull("  #123456  ", HexAlphaOrder.CSS_RGBA, allowShortHex = false, allowAlpha = false),
        )
        assertEquals(
            Color(0xFF123456L),
            parseHexColorOrNull("123456", HexAlphaOrder.ANDROID_ARGB, allowShortHex = false, allowAlpha = false),
        )

        // 8-digit hex: CSS #RRGGBBAA vs Android #AARRGGBB
        assertEquals(
            Color(0x80112233L),
            parseHexColorOrNull("#11223380", HexAlphaOrder.CSS_RGBA, allowShortHex = false, allowAlpha = true),
        )
        assertEquals(
            Color(0x80112233L),
            parseHexColorOrNull("#80112233", HexAlphaOrder.ANDROID_ARGB, allowShortHex = false, allowAlpha = true),
        )
        assertNull(
            parseHexColorOrNull("#80112233", HexAlphaOrder.ANDROID_ARGB, allowShortHex = false, allowAlpha = false),
        )
    }

    @Test
    fun parseHexColorOrNullRejectsMalformedInputs() {
        val invalid = listOf("", "   ", "#", "#12", "#12345", "#1234567", "#123456789", "#GGGGGG", "-12345")
        for (raw in invalid) {
            assertNull("Expected null for '$raw' in CSS_RGBA", parseHexColorOrNull(raw, HexAlphaOrder.CSS_RGBA, allowShortHex = true, allowAlpha = true))
            assertNull("Expected null for '$raw' in ANDROID_ARGB", parseHexColorOrNull(raw, HexAlphaOrder.ANDROID_ARGB, allowShortHex = true, allowAlpha = true))
        }
    }

    @Test
    fun delegatedCallersPreserveDistinctHexSemantics() {
        val fallback = Color.Magenta

        // ChatBubbleCosmetics.parseHexColorPure: 3/4/6/8 digits, CSS #RRGGBBAA
        assertEquals(Color(0xFFFF00AAL), ChatBubbleCosmetics.parseHexColorPure("#f0a", fallback))
        assertEquals(Color(0x44FF00AAL), ChatBubbleCosmetics.parseHexColorPure("#f0a4", fallback))
        assertEquals(Color(0x80112233L), ChatBubbleCosmetics.parseHexColorPure("#11223380", fallback))
        assertEquals(fallback, ChatBubbleCosmetics.parseHexColorPure("xyz", fallback))

        // Theme.parseHexColorOrNull: strict 6-digit only
        assertEquals(Color(0xFF336699L), parseThemeHexColorOrNull("#336699"))
        assertNull(parseThemeHexColorOrNull("#369"))
        assertNull(parseThemeHexColorOrNull("#80336699"))

        // MeSubScreens.parseHexColor: 6-digit and 8-digit Android #AARRGGBB
        assertEquals(Color(0xFF336699L), parseMeHexColor("#336699", fallback))
        assertEquals(Color(0x80336699L), parseMeHexColor("#80336699", fallback))
        assertEquals(fallback, parseMeHexColor("#369", fallback))
        assertEquals(fallback, parseMeHexColor("not-a-color", fallback))
    }
}
