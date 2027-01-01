package com.jinhuan.forhappy

import androidx.compose.ui.graphics.Color
import com.jinhuan.forhappy.core.model.ACCENT_PRESETS
import com.jinhuan.forhappy.ui.theme.BossDocDarkPalette
import com.jinhuan.forhappy.ui.theme.BossDocLightPalette
import com.jinhuan.forhappy.ui.theme.BossDocPalette
import com.jinhuan.forhappy.ui.theme.FeishuWorkDarkPalette
import com.jinhuan.forhappy.ui.theme.FeishuWorkPalette
import com.jinhuan.forhappy.ui.theme.ForHappyPalette
import com.jinhuan.forhappy.ui.theme.LinuxDoDarkPalette
import com.jinhuan.forhappy.ui.theme.LinuxDoPalette
import com.jinhuan.forhappy.ui.theme.ModernAiryLightPalette
import com.jinhuan.forhappy.ui.theme.ModernObsidianDarkPalette
import com.jinhuan.forhappy.ui.theme.PineNightDarkPalette
import com.jinhuan.forhappy.ui.theme.WarmPaperLightPalette
import com.jinhuan.forhappy.ui.theme.applyCustomAccentToPalette
import com.jinhuan.forhappy.ui.theme.contrastRatio
import com.jinhuan.forhappy.ui.theme.parseHexColorOrNull
import com.jinhuan.forhappy.ui.theme.resolveAccessibleOnColor
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {
    private val allForHappyPalettes: List<Pair<String, ForHappyPalette>> =
        listOf(
            "ModernAiryLightPalette" to ModernAiryLightPalette,
            "ModernObsidianDarkPalette" to ModernObsidianDarkPalette,
            "WarmPaperLightPalette" to WarmPaperLightPalette,
            "PineNightDarkPalette" to PineNightDarkPalette,
            "FeishuWorkPalette" to FeishuWorkPalette,
            "FeishuWorkDarkPalette" to FeishuWorkDarkPalette,
            "LinuxDoPalette" to LinuxDoPalette,
            "LinuxDoDarkPalette" to LinuxDoDarkPalette,
        )

    private val allBossDocPalettes: List<Pair<String, BossDocPalette>> =
        listOf(
            "BossDocLightPalette" to BossDocLightPalette,
            "BossDocDarkPalette" to BossDocDarkPalette,
        )

    private fun assertMinContrast(
        label: String,
        foreground: Color,
        background: Color,
        minRatio: Float,
    ) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(
            "$label contrast ratio was %.2f:1, expected >= %.2f:1".format(ratio, minRatio),
            ratio >= minRatio,
        )
    }

    @Test
    fun `all 8 ForHappyPalette definitions meet WCAG 2_2 AA text and non-text contrast`() {
        allForHappyPalettes.forEach { (name, p) ->
            // Text pairs >= 4.5:1 (WCAG 2.2 SC 1.4.3)
            assertMinContrast("$name text on bg", p.text, p.bg, 4.5f)
            assertMinContrast("$name text on surface", p.text, p.surface, 4.5f)
            assertMinContrast("$name text on surface2", p.text, p.surface2, 4.5f)
            assertMinContrast("$name muted on bg", p.muted, p.bg, 4.5f)
            assertMinContrast("$name muted on surface", p.muted, p.surface, 4.5f)
            assertMinContrast("$name muted on surface2", p.muted, p.surface2, 4.5f)
            assertMinContrast("$name primary on bg", p.primary, p.bg, 4.5f)
            assertMinContrast("$name primary on surface", p.primary, p.surface, 4.5f)
            assertMinContrast("$name primary on primaryContainer", p.primary, p.primaryContainer, 4.5f)
            assertMinContrast("$name onPrimary on primary", p.onPrimary, p.primary, 4.5f)
            assertMinContrast("$name danger on surface", p.danger, p.surface, 4.5f)
            assertMinContrast("$name gold on surface", p.gold, p.surface, 4.5f)
            assertMinContrast("$name success on surface", p.success, p.surface, 4.5f)
            assertMinContrast("$name white on badge", Color.White, p.badge, 4.5f)
            assertMinContrast("$name white on redpacket", Color.White, p.redpacket, 4.5f)

            // Secondary onColor resolution >= 4.5:1
            val onSecondary = resolveAccessibleOnColor(p.accent)
            assertMinContrast("$name onSecondary on accent", onSecondary, p.accent, 4.5f)

            // Non-text border pairs >= 3.0:1 (WCAG 2.2 SC 1.4.11)
            assertMinContrast("$name line on surface", p.line, p.surface, 3.0f)
            assertMinContrast("$name line on bg", p.line, p.bg, 3.0f)
        }
    }

    @Test
    fun `both BossDocPalette definitions meet WCAG 2_2 AA text and border contrast`() {
        allBossDocPalettes.forEach { (name, p) ->
            assertMinContrast("$name text on bg", p.text, p.bg, 4.5f)
            assertMinContrast("$name subText on bg", p.subText, p.bg, 4.5f)
            assertMinContrast("$name textMuted on bg", p.textMuted, p.bg, 4.5f)
            assertMinContrast("$name link on bg", p.link, p.bg, 4.5f)
            assertMinContrast("$name okFg on okBg", p.okFg, p.okBg, 4.5f)
            assertMinContrast("$name warnFg on warnBg", p.warnFg, p.warnBg, 4.5f)
            assertMinContrast("$name tableBorder on bg", p.tableBorder, p.bg, 3.0f)
        }
    }

    @Test
    fun `applyCustomAccentToPalette meets 4_5 contrast across all presets and edge-case seeds`() {
        val basePalettes =
            listOf(
                "ModernAiryLight" to ModernAiryLightPalette,
                "ModernObsidianDark" to ModernObsidianDarkPalette,
                "WarmPaperLight" to WarmPaperLightPalette,
                "PineNightDark" to PineNightDarkPalette,
            )
        val edgeSeeds = listOf("#FFFFFF", "#000000", "#FFFF00", "#808080", "#00FF00", "#0000FF", "#FF00FF")
        val allSeeds = ACCENT_PRESETS.map { it.id to it.hex } + edgeSeeds.map { it to it }

        basePalettes.forEach { (baseName, base) ->
            allSeeds.forEach { (seedLabel, hex) ->
                val seed = parseHexColorOrNull(hex)!!
                val resolved = applyCustomAccentToPalette(base, seed)
                assertMinContrast("$baseName+$seedLabel onPrimary on primary", resolved.onPrimary, resolved.primary, 4.5f)
                assertMinContrast("$baseName+$seedLabel primary on surface", resolved.primary, resolved.surface, 4.5f)
                assertMinContrast("$baseName+$seedLabel primary on bg", resolved.primary, resolved.bg, 4.5f)
                assertMinContrast(
                    "$baseName+$seedLabel primary on primaryContainer",
                    resolved.primary,
                    resolved.primaryContainer,
                    4.5f,
                )
                val onSecondary = resolveAccessibleOnColor(resolved.accent)
                assertMinContrast("$baseName+$seedLabel onSecondary on accent", onSecondary, resolved.accent, 4.5f)
            }
        }
    }

    @Test
    fun `contrastRatio alpha-composites translucent foreground over opaque background`() {
        val transparentBlack = Color.Black.copy(alpha = 0f)
        assertTrue(contrastRatio(transparentBlack, Color.White) in 0.99f..1.01f)

        val semiBlack = Color.Black.copy(alpha = 0.5f)
        val expectedMidGray = Color(1f - semiBlack.alpha, 1f - semiBlack.alpha, 1f - semiBlack.alpha, 1f)
        val r1 = contrastRatio(semiBlack, Color.White)
        val r2 = contrastRatio(expectedMidGray, Color.White)
        assertTrue("Expected composited ratio $r1 to match $r2", kotlin.math.abs(r1 - r2) < 0.01f)
    }
}
