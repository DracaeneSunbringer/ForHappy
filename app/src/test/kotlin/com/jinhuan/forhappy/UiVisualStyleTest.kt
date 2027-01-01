package com.jinhuan.forhappy

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.jinhuan.forhappy.core.model.ACCENT_PRESETS
import com.jinhuan.forhappy.core.model.AccentColorConfig
import com.jinhuan.forhappy.core.model.AccentColorMode
import com.jinhuan.forhappy.core.model.AppDisguiseMode
import com.jinhuan.forhappy.core.model.AppIconAlias
import com.jinhuan.forhappy.core.model.AppThemeMode
import com.jinhuan.forhappy.core.model.AppUiStyle
import com.jinhuan.forhappy.core.model.ChatMessage
import com.jinhuan.forhappy.core.model.PrivacyStealthConfig
import com.jinhuan.forhappy.ui.chat.ChatStreamEntry
import com.jinhuan.forhappy.ui.chat.buildReversedChatStreamEntries
import com.jinhuan.forhappy.ui.chat.resolveChatMediaBlurLabel
import com.jinhuan.forhappy.ui.components.forHappyInputTextStyle
import com.jinhuan.forhappy.ui.theme.FeishuWorkDarkPalette
import com.jinhuan.forhappy.ui.theme.FeishuWorkPalette
import com.jinhuan.forhappy.ui.theme.LinuxDoDarkPalette
import com.jinhuan.forhappy.ui.theme.LinuxDoPalette
import com.jinhuan.forhappy.ui.theme.ModernAiryLightPalette
import com.jinhuan.forhappy.ui.theme.ModernObsidianDarkPalette
import com.jinhuan.forhappy.ui.theme.PineNightDarkPalette
import com.jinhuan.forhappy.ui.theme.WarmPaperLightPalette
import com.jinhuan.forhappy.ui.theme.colorToHsv
import com.jinhuan.forhappy.ui.theme.formatColorHex
import com.jinhuan.forhappy.ui.theme.hsvToColor
import com.jinhuan.forhappy.ui.theme.parseHexColorOrNull
import com.jinhuan.forhappy.ui.theme.resolveForHappyPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiVisualStyleTest {
    @Test
    fun `AppUiStyle defaults to MODERN on null blank or unknown keys`() {
        assertEquals(AppUiStyle.MODERN, AppUiStyle.fromKey(null))
        assertEquals(AppUiStyle.MODERN, AppUiStyle.fromKey(""))
        assertEquals(AppUiStyle.MODERN, AppUiStyle.fromKey("unknown_style"))
        assertEquals(AppUiStyle.MODERN, AppUiStyle.fromKey("modern"))
        assertEquals(AppUiStyle.CLASSIC_WEB, AppUiStyle.fromKey("classic_web"))
        assertEquals(AppUiStyle.CLASSIC_WEB, AppUiStyle.fromKey("CLASSIC_WEB"))
    }

    @Test
    fun `resolveForHappyPalette returns modern palettes when not disguised and MODERN selected`() {
        val light =
            resolveForHappyPalette(
                mode = AppThemeMode.FOLLOW_SYSTEM,
                uiStyle = AppUiStyle.MODERN,
                privacyConfig = PrivacyStealthConfig(),
                systemDark = false,
            )
        assertEquals(ModernAiryLightPalette, light)
        assertTrue(light.isModernUi)
        assertFalse(light.isDark)
        assertEquals(Color(0xFF4A6B8A), light.primary)
        assertEquals(Color.White, light.onPrimary)

        val dark =
            resolveForHappyPalette(
                mode = AppThemeMode.FOLLOW_SYSTEM,
                uiStyle = AppUiStyle.MODERN,
                privacyConfig = PrivacyStealthConfig(),
                systemDark = true,
            )
        assertEquals(ModernObsidianDarkPalette, dark)
        assertTrue(dark.isModernUi)
        assertTrue(dark.isDark)
        assertEquals(Color(0xFF84A9CE), dark.primary)
        assertEquals(Color(0xFF0B1219), dark.onPrimary)

        val defaultAccentLight =
            resolveForHappyPalette(
                mode = AppThemeMode.WARM_PAPER_LIGHT,
                uiStyle = AppUiStyle.MODERN,
                accentConfig = AccentColorConfig(),
            )
        assertEquals(Color(0xFF4A6B8A), defaultAccentLight.primary)
        val defaultAccentDark =
            resolveForHappyPalette(
                mode = AppThemeMode.PINE_NIGHT_DARK,
                uiStyle = AppUiStyle.MODERN,
                accentConfig = AccentColorConfig(),
            )
        assertEquals(Color(0xFF84A9CE), defaultAccentDark.primary)
        assertEquals("slate", ACCENT_PRESETS.first().id)

        val explicitDark =
            resolveForHappyPalette(
                mode = AppThemeMode.PINE_NIGHT_DARK,
                uiStyle = AppUiStyle.MODERN,
                privacyConfig = PrivacyStealthConfig(),
                systemDark = false,
            )
        assertEquals(ModernObsidianDarkPalette, explicitDark)
        assertEquals(Color(0xFF82CAA7), PineNightDarkPalette.primary)
        assertEquals(Color(0xFF0C1F17), PineNightDarkPalette.onPrimary)
    }

    @Test
    fun `resolveForHappyPalette supports classic web fallback and preserves disguise isolation`() {
        val classicLight =
            resolveForHappyPalette(
                mode = AppThemeMode.WARM_PAPER_LIGHT,
                uiStyle = AppUiStyle.CLASSIC_WEB,
                privacyConfig = PrivacyStealthConfig(),
                systemDark = false,
            )
        assertEquals(WarmPaperLightPalette, classicLight)
        assertFalse(classicLight.isModernUi)

        val classicDark =
            resolveForHappyPalette(
                mode = AppThemeMode.PINE_NIGHT_DARK,
                uiStyle = AppUiStyle.CLASSIC_WEB,
                privacyConfig = PrivacyStealthConfig(),
                systemDark = false,
            )
        assertEquals(PineNightDarkPalette, classicDark)
        assertFalse(classicDark.isModernUi)

        val feishu =
            resolveForHappyPalette(
                mode = AppThemeMode.FOLLOW_SYSTEM,
                uiStyle = AppUiStyle.MODERN,
                privacyConfig = PrivacyStealthConfig(disguiseMode = AppDisguiseMode.FEISHU),
                systemDark = false,
            )
        assertEquals(FeishuWorkPalette, feishu)
        assertFalse(feishu.isModernUi)

        val feishuDark =
            resolveForHappyPalette(
                mode = AppThemeMode.PINE_NIGHT_DARK,
                uiStyle = AppUiStyle.MODERN,
                privacyConfig = PrivacyStealthConfig(disguiseMode = AppDisguiseMode.FEISHU),
                systemDark = false,
            )
        assertEquals(FeishuWorkDarkPalette, feishuDark)
        assertFalse(feishuDark.isModernUi)

        val linuxDo =
            resolveForHappyPalette(
                mode = AppThemeMode.FOLLOW_SYSTEM,
                uiStyle = AppUiStyle.MODERN,
                privacyConfig = PrivacyStealthConfig(disguiseMode = AppDisguiseMode.LINUX_DO),
                systemDark = false,
            )
        assertEquals(LinuxDoPalette, linuxDo)
        assertFalse(linuxDo.isModernUi)

        val linuxDoDark =
            resolveForHappyPalette(
                mode = AppThemeMode.FOLLOW_SYSTEM,
                uiStyle = AppUiStyle.MODERN,
                privacyConfig = PrivacyStealthConfig(disguiseMode = AppDisguiseMode.LINUX_DO),
                systemDark = true,
            )
        assertEquals(LinuxDoDarkPalette, linuxDoDark)
        assertFalse(linuxDoDark.isModernUi)
    }

    @Test
    fun `AppThemeMode displayLabel adapts to active UI style`() {
        assertEquals("跟随系统（雾白/曜石）", AppThemeMode.FOLLOW_SYSTEM.displayLabel(AppUiStyle.MODERN))
        assertEquals("浅色 · 冷雾白", AppThemeMode.WARM_PAPER_LIGHT.displayLabel(AppUiStyle.MODERN))
        assertEquals("深色 · 深曜石", AppThemeMode.PINE_NIGHT_DARK.displayLabel(AppUiStyle.MODERN))

        assertEquals("跟随系统（暖纸/深松）", AppThemeMode.FOLLOW_SYSTEM.displayLabel(AppUiStyle.CLASSIC_WEB))
        assertEquals("暖纸松绿（日间）", AppThemeMode.WARM_PAPER_LIGHT.displayLabel(AppUiStyle.CLASSIC_WEB))
        assertEquals("深松暗夜（夜间）", AppThemeMode.PINE_NIGHT_DARK.displayLabel(AppUiStyle.CLASSIC_WEB))
    }

    @Test
    fun `buildReversedChatStreamEntries folds consecutive system notices when enabled`() {
        val t0 = 1_700_000_000L
        val sysMsgs =
            (1L..9L).map { idx ->
                ChatMessage(
                    id = idx,
                    systemKind = "redpack_result",
                    systemRef = (100L + idx).toString(),
                    body = "红包已结束 #$idx",
                    createdAt = t0 + idx,
                )
            }
        val chatBefore = ChatMessage(id = 1000L, userId = 7L, body = "前一条", createdAt = t0 - 10)
        val chatAfter1 = ChatMessage(id = 1001L, userId = 8L, body = "第一条", createdAt = t0 + 20)
        val chatAfter2 = ChatMessage(id = 1002L, userId = 8L, body = "紧跟连续消息", createdAt = t0 + 30)
        val chrono = listOf(chatBefore) + sysMsgs + listOf(chatAfter1, chatAfter2)

        val folded =
            buildReversedChatStreamEntries(
                chronologicalMessages = chrono,
                enableSystemFolding = true,
                expandedGroupIds = emptySet(),
            )
        assertEquals(4, folded.size)
        val item2 = folded[0] as ChatStreamEntry.MessageItem
        assertEquals(1002L, item2.message.id)
        assertTrue(item2.isContinuation)
        val item1 = folded[1] as ChatStreamEntry.MessageItem
        assertEquals(1001L, item1.message.id)
        assertFalse(item1.isContinuation)
        val foldGroup = folded[2] as ChatStreamEntry.FoldedSystemGroup
        assertEquals(9, foldGroup.messages.size)
        assertEquals(9L, foldGroup.groupKeyId)
        assertEquals(1000L, (folded[3] as ChatStreamEntry.MessageItem).message.id)
    }

    @Test
    fun `buildReversedChatStreamEntries supports expanding folded group and leaves isolated notices unfolded`() {
        val t0 = 1_700_000_000L
        val sysRun =
            (1L..3L).map { idx ->
                ChatMessage(id = idx, systemKind = "redpack_result", body = "红包 #$idx", createdAt = t0 + idx)
            }
        val isolated = ChatMessage(id = 50L, systemKind = "join", body = "入群", createdAt = t0 + 100)
        val midUser = ChatMessage(id = 40L, userId = 5L, body = "hi", createdAt = t0 + 50)
        val chrono = sysRun + listOf(midUser, isolated)

        val expanded =
            buildReversedChatStreamEntries(
                chronologicalMessages = chrono,
                enableSystemFolding = true,
                expandedGroupIds = setOf(3L),
            )
        assertEquals(6, expanded.size)
        assertEquals(50L, (expanded[0] as ChatStreamEntry.MessageItem).message.id)
        assertEquals(40L, (expanded[1] as ChatStreamEntry.MessageItem).message.id)
        val collapseHandle = expanded[2] as ChatStreamEntry.CollapseSystemGroupHandle
        assertEquals(3L, collapseHandle.groupKeyId)
        assertEquals(3, collapseHandle.count)
        assertEquals(3L, (expanded[3] as ChatStreamEntry.MessageItem).message.id)
        assertEquals(1L, (expanded[5] as ChatStreamEntry.MessageItem).message.id)
    }

    @Test
    fun `AccentColorConfig encode decode and color math round-trip reliably`() {
        val original =
            AccentColorConfig(
                mode = AccentColorMode.CUSTOM,
                presetId = "emerald",
                customHex = "#0EA5E9",
            )
        val encoded = AccentColorConfig.encode(original)
        assertEquals(original, AccentColorConfig.decode(encoded))
        assertEquals(AccentColorConfig(), AccentColorConfig.decode(null))
        assertEquals(AccentColorConfig(), AccentColorConfig.decode("{broken-json"))

        val parsed = parseHexColorOrNull("#4f46e5")!!
        assertEquals("#4F46E5", formatColorHex(parsed))
        assertEquals("#0284C7", formatColorHex(parseHexColorOrNull("0284c7")!!))
        assertNull(parseHexColorOrNull("#XYZ"))

        val hsv = colorToHsv(parsed)
        val roundTripped = hsvToColor(hsv[0], hsv[1], hsv[2])
        assertEquals("#4F46E5", formatColorHex(roundTripped))
        assertEquals(10, ACCENT_PRESETS.size)
    }

    @Test
    fun `resolveForHappyPalette applies custom accent contrast rules and preserves disguise isolation`() {
        val presetTeal = AccentColorConfig(mode = AccentColorMode.PRESET, presetId = "teal")
        val tealLight =
            resolveForHappyPalette(
                mode = AppThemeMode.WARM_PAPER_LIGHT,
                uiStyle = AppUiStyle.MODERN,
                accentConfig = presetTeal,
            )
        assertEquals(Color.White, tealLight.onPrimary)
        assertTrue(
            com.jinhuan.forhappy.ui.theme
                .contrastRatio(tealLight.primary, tealLight.surface) >= 4.5f,
        )
        assertTrue(
            com.jinhuan.forhappy.ui.theme
                .contrastRatio(tealLight.primary, tealLight.primaryContainer) >= 4.5f,
        )
        assertNotEquals(ModernAiryLightPalette.bubbleSelf, tealLight.bubbleSelf)

        // Ultra-pale color in Light mode should be darkened for legible contrast
        val paleLight =
            resolveForHappyPalette(
                mode = AppThemeMode.WARM_PAPER_LIGHT,
                uiStyle = AppUiStyle.MODERN,
                accentConfig = AccentColorConfig(mode = AccentColorMode.CUSTOM, customHex = "#FEF08A"),
            )
        assertTrue(
            com.jinhuan.forhappy.ui.theme
                .contrastRatio(paleLight.primary, paleLight.surface) >= 4.5f,
        )

        // Ultra-dark color in Dark mode should be lifted so it reads cleanly against dark surfaces
        val darkSeedOnDark =
            resolveForHappyPalette(
                mode = AppThemeMode.PINE_NIGHT_DARK,
                uiStyle = AppUiStyle.MODERN,
                accentConfig = AccentColorConfig(mode = AccentColorMode.CUSTOM, customHex = "#0F172A"),
            )
        assertTrue(
            com.jinhuan.forhappy.ui.theme
                .contrastRatio(darkSeedOnDark.primary, darkSeedOnDark.surface) >= 4.5f,
        )

        // Dynamic color mode applies supplied seed when non-null
        val dynamicApplied =
            resolveForHappyPalette(
                mode = AppThemeMode.WARM_PAPER_LIGHT,
                uiStyle = AppUiStyle.MODERN,
                accentConfig = AccentColorConfig(mode = AccentColorMode.DYNAMIC),
                dynamicSeedColor = Color(0xFF7C3AED),
            )
        assertTrue(
            com.jinhuan.forhappy.ui.theme
                .contrastRatio(dynamicApplied.primary, dynamicApplied.surface) >= 4.5f,
        )
        assertTrue(
            com.jinhuan.forhappy.ui.theme
                .contrastRatio(dynamicApplied.onPrimary, dynamicApplied.primary) >= 4.5f,
        )

        // Disguises MUST remain isolated from custom accent colors
        val redCustom = AccentColorConfig(mode = AccentColorMode.CUSTOM, customHex = "#E11D48")
        val feishu =
            resolveForHappyPalette(
                mode = AppThemeMode.FOLLOW_SYSTEM,
                privacyConfig = PrivacyStealthConfig(disguiseMode = AppDisguiseMode.FEISHU),
                accentConfig = redCustom,
            )
        val linuxDo =
            resolveForHappyPalette(
                mode = AppThemeMode.FOLLOW_SYSTEM,
                privacyConfig = PrivacyStealthConfig(disguiseMode = AppDisguiseMode.LINUX_DO),
                accentConfig = redCustom,
            )
        assertEquals(FeishuWorkPalette, feishu)
        assertEquals(LinuxDoPalette, linuxDo)
    }

    @Test
    fun `AppIconAlias separates 4 jinhuan geometric variants from 2 disguise icons`() {
        val jinhuanIcons = AppIconAlias.jinhuanEntries
        val disguiseIcons = AppIconAlias.disguiseEntries
        assertEquals(4, jinhuanIcons.size)
        assertEquals(2, disguiseIcons.size)
        assertTrue(jinhuanIcons.all { it.launcherLabel == "尽欢" && !it.isDisguise })
        assertTrue(disguiseIcons.all { it.isDisguise })
    }

    @Test
    fun `forHappyInputTextStyle enforces centered line height without font padding for cursor alignment`() {
        val placeholderColor = Color(0xFF64748B)
        listOf(12.5.sp, 13.sp, 13.5.sp, 14.sp).forEach { size ->
            val inputStyle =
                forHappyInputTextStyle(
                    color = Color(0xFF1E293B),
                    fontSize = size,
                )
            assertEquals(false, inputStyle.platformStyle?.paragraphStyle?.includeFontPadding)
            assertEquals(LineHeightStyle.Alignment.Center, inputStyle.lineHeightStyle?.alignment)
            assertEquals(LineHeightStyle.Trim.None, inputStyle.lineHeightStyle?.trim)
            assertEquals(0.sp, inputStyle.letterSpacing)
            assertEquals(size, inputStyle.fontSize)
            assertEquals((size.value + 6f).sp, inputStyle.lineHeight)

            val placeholderStyle = inputStyle.copy(color = placeholderColor)
            assertEquals(inputStyle.fontSize, placeholderStyle.fontSize)
            assertEquals(inputStyle.lineHeight, placeholderStyle.lineHeight)
            assertEquals(inputStyle.platformStyle, placeholderStyle.platformStyle)
            assertEquals(inputStyle.lineHeightStyle, placeholderStyle.lineHeightStyle)
            assertEquals(placeholderColor, placeholderStyle.color)
        }
    }

    @Test
    fun `resolveChatMediaBlurLabel adapts concisely to solo 2-col and 3-col grids`() {
        assertEquals("已模糊 · 轻触显示", resolveChatMediaBlurLabel(1))
        assertEquals("轻触显示", resolveChatMediaBlurLabel(2))
        assertEquals("显示", resolveChatMediaBlurLabel(3))
    }
}
