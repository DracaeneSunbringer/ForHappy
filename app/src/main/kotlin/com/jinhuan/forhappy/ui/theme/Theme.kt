package com.jinhuan.forhappy.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.jinhuan.forhappy.core.model.AccentColorConfig
import com.jinhuan.forhappy.core.model.AccentColorMode
import com.jinhuan.forhappy.core.model.AppDisguiseMode
import com.jinhuan.forhappy.core.model.AppThemeMode
import com.jinhuan.forhappy.core.model.AppUiStyle
import com.jinhuan.forhappy.core.model.PrivacyStealthConfig
import com.jinhuan.forhappy.core.seen.LocalSeenTracker
import com.jinhuan.forhappy.core.seen.SeenTracker
import com.jinhuan.forhappy.core.util.HexAlphaOrder
import com.jinhuan.forhappy.ui.components.LocalPauseCosmeticAnimations
import kotlin.math.abs
import kotlin.math.pow
import com.jinhuan.forhappy.core.util.parseHexColorOrNull as parseSharedHexColorOrNull

const val TABULAR_FONT_FEATURE = "tnum"

@Immutable
object ForHappyDimens {
    val radiusM = 12.dp

    val topBarHeight = 48.dp
    val bottomBarHeight = 56.dp
    val inlineBannerHeight = 34.dp
    val minTouchTarget = 48.dp
    val avatarConversation = 48.dp
    val avatarProfile = 64.dp
}

val ForHappyTypography =
    Typography(
        displaySmall =
            TextStyle(
                fontSize = 28.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                fontFeatureSettings = TABULAR_FONT_FEATURE,
            ),
        titleLarge =
            TextStyle(
                fontSize = 20.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
            ),
        titleMedium =
            TextStyle(
                fontSize = 18.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
            ),
        titleSmall =
            TextStyle(
                fontSize = 16.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Medium,
            ),
        bodyLarge =
            TextStyle(
                fontSize = 15.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Normal,
            ),
        bodyMedium =
            TextStyle(
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Normal,
            ),
        labelLarge =
            TextStyle(
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
            ),
        bodySmall =
            TextStyle(
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Normal,
            ),
        labelSmall =
            TextStyle(
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
            ),
    )

@Immutable
data class ForHappyPalette(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val text: Color,
    val muted: Color,
    val primary: Color,
    val onPrimary: Color,
    val accent: Color,
    val gold: Color,
    val line: Color,
    val danger: Color,
    val isDark: Boolean,
    val appDisplayName: String,
    val surfaceRaised: Color = surface,
    val textDisabled: Color = muted.copy(alpha = 0.6f),
    val primaryContainer: Color = primary.copy(alpha = 0.14f),
    val redpacket: Color = Color(0xFFD9433B),
    val like: Color = Color(0xFFE0475B),
    val badge: Color = Color(0xFFE5484D),
    val highlight: Color = Color(0xFFFFF1B8),
    val scrim: Color = Color.Black.copy(alpha = if (isDark) 0.56f else 0.40f),
    val blurOverlay: Color = Color.Black.copy(alpha = if (isDark) 0.24f else 0.12f),
    val bubbleSelf: Color = primaryContainer,
    val success: Color = primary,
    val isModernUi: Boolean = false,
    val glassSurface: Color = surface.copy(alpha = if (isDark) 0.86f else 0.90f),
    val glassBorder: Color = line,
    val cardBorder: Color = line.copy(alpha = 0.7f),
) {
    val surfaceVariant: Color get() = surface2
    val outline: Color get() = line
    val textMuted: Color get() = muted
    val coin: Color get() = gold
}

@Immutable
data class BossDocPalette(
    val bg: Color,
    val barBg: Color,
    val text: Color,
    val subText: Color,
    val textMuted: Color,
    val tableHeader: Color,
    val tableBorder: Color,
    val calloutBg: Color,
    val link: Color,
    val okBg: Color,
    val okFg: Color,
    val warnBg: Color,
    val warnFg: Color,
    val isDark: Boolean,
)

val BossDocLightPalette =
    BossDocPalette(
        bg = Color(0xFFFFFFFF),
        barBg = Color(0xFFFAFAFB),
        text = Color(0xFF1F2329),
        subText = Color(0xFF646A73),
        textMuted = Color(0xFF646A73),
        tableHeader = Color(0xFFF5F6F7),
        tableBorder = Color(0xFF8E9299),
        calloutBg = Color(0xFFFFF5EB),
        link = Color(0xFF1F54D6),
        okBg = Color(0xFFE8F7EE),
        okFg = Color(0xFF0E6B56),
        warnBg = Color(0xFFFFF3E0),
        warnFg = Color(0xFF9A5204),
        isDark = false,
    )

val BossDocDarkPalette =
    BossDocPalette(
        bg = Color(0xFF1A1A1A),
        barBg = Color(0xFF222326),
        text = Color(0xFFE6E6E6),
        subText = Color(0xFFB3B8C0),
        textMuted = Color(0xFF8A8A8A),
        tableHeader = Color(0xFF262626),
        tableBorder = Color(0xFF6E7177),
        calloutBg = Color(0xFF3A2C1E),
        link = Color(0xFF4C88FF),
        okBg = Color(0xFF163628),
        okFg = Color(0xFF51BA43),
        warnBg = Color(0xFF3B2C16),
        warnFg = Color(0xFFF59E0B),
        isDark = true,
    )

val WarmPaperLightPalette =
    ForHappyPalette(
        bg = Color(0xFFF7F6F0),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFEEF0E6),
        text = Color(0xFF172D25),
        muted = Color(0xFF5A6F65),
        primary = Color(0xFF1F6B4F),
        onPrimary = Color(0xFFFFFFFF),
        accent = Color(0xFF4D8B6F),
        gold = Color(0xFF945E12),
        line = Color(0xFF858C7A),
        danger = Color(0xFFC2410C),
        isDark = false,
        appDisplayName = "尽欢",
        surfaceRaised = Color(0xFFFFFFFF),
        textDisabled = Color(0xFF9AA89F),
        primaryContainer = Color(0xFFDCEBD9),
        redpacket = Color(0xFFC62828),
        like = Color(0xFFE0475B),
        badge = Color(0xFFC92A32),
        highlight = Color(0xFFFFF1B8),
        scrim = Color.Black.copy(alpha = 0.40f),
        blurOverlay = Color.Black.copy(alpha = 0.12f),
        bubbleSelf = Color(0xFFDCEBD9),
        success = Color(0xFF1F6B4F),
    )

val PineNightDarkPalette =
    ForHappyPalette(
        bg = Color(0xFF14261F),
        surface = Color(0xFF1D3329),
        surface2 = Color(0xFF243D31),
        text = Color(0xFFF2F4EC),
        muted = Color(0xFFA3B6AA),
        primary = Color(0xFF82CAA7),
        onPrimary = Color(0xFF0C1F17),
        accent = Color(0xFF78B093),
        gold = Color(0xFFE9B949),
        line = Color(0xFF6E8D7B),
        danger = Color(0xFFF97316),
        isDark = true,
        appDisplayName = "尽欢",
        surfaceRaised = Color(0xFF2A4538),
        textDisabled = Color(0xFF5E7468),
        primaryContainer = Color(0xFF233F33),
        redpacket = Color(0xFFC62828),
        like = Color(0xFFF06A7B),
        badge = Color(0xFFC92A32),
        highlight = Color(0xFF5A4A12),
        scrim = Color.Black.copy(alpha = 0.56f),
        blurOverlay = Color.Black.copy(alpha = 0.24f),
        bubbleSelf = Color(0xFF254437),
        success = Color(0xFF5CA382),
    )

val FeishuWorkPalette =
    ForHappyPalette(
        bg = Color(0xFFF2F3F5),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFE8EAEE),
        text = Color(0xFF1F2329),
        muted = Color(0xFF5C626B),
        primary = Color(0xFF1F54D6),
        onPrimary = Color(0xFFFFFFFF),
        accent = Color(0xFFE1EAFF),
        gold = Color(0xFF9A5204),
        line = Color(0xFF868A92),
        danger = Color(0xFFC92A2A),
        isDark = false,
        appDisplayName = "飞书",
        surfaceRaised = Color(0xFFFFFFFF),
        textDisabled = Color(0xFF9AA0A8),
        primaryContainer = Color(0xFFD8E6FF),
        redpacket = Color(0xFFC92A2A),
        like = Color(0xFFF54A45),
        badge = Color(0xFFC92A2A),
        highlight = Color(0xFFFFF1B8),
        scrim = Color.Black.copy(alpha = 0.40f),
        blurOverlay = Color.Black.copy(alpha = 0.12f),
        bubbleSelf = Color(0xFFD8E6FF),
        success = Color(0xFF007D1E),
    )

val FeishuWorkDarkPalette =
    ForHappyPalette(
        bg = Color(0xFF111215),
        surface = Color(0xFF24272E),
        surface2 = Color(0xFF2B2F37),
        text = Color(0xFFEFF0F2),
        muted = Color(0xFF9DA4B0),
        primary = Color(0xFF7AA7FF),
        onPrimary = Color(0xFF0B1526),
        accent = Color(0xFF1E355E),
        gold = Color(0xFFF59E0B),
        line = Color(0xFF7A808D),
        danger = Color(0xFFF76964),
        isDark = true,
        appDisplayName = "飞书",
        surfaceRaised = Color(0xFF1A1C20),
        textDisabled = Color(0xFF666A70),
        primaryContainer = Color(0xFF1D3766),
        redpacket = Color(0xFFC62828),
        like = Color(0xFFF76964),
        badge = Color(0xFFC92A2A),
        highlight = Color(0xFF5A4A12),
        scrim = Color.Black.copy(alpha = 0.56f),
        blurOverlay = Color.Black.copy(alpha = 0.24f),
        bubbleSelf = Color(0xFF1D3766),
        success = Color(0xFF27C346),
    )

val LinuxDoPalette =
    ForHappyPalette(
        bg = Color(0xFFF7F8FA),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFECEFF4),
        text = Color(0xFF222222),
        muted = Color(0xFF616161),
        primary = Color(0xFF006CA3),
        onPrimary = Color(0xFFFFFFFF),
        accent = Color(0xFF93C5FD),
        gold = Color(0xFFB45309),
        line = Color(0xFF87898C),
        danger = Color(0xFFDC2626),
        isDark = false,
        appDisplayName = "LINUX DO",
        surfaceRaised = Color(0xFFFFFFFF),
        textDisabled = Color(0xFFB5B5B5),
        primaryContainer = Color(0xFFE1F2FB),
        redpacket = Color(0xFFC62828),
        like = Color(0xFFFA6C8D),
        badge = Color(0xFFC2255C),
        highlight = Color(0xFFFFFFE0),
        scrim = Color.Black.copy(alpha = 0.40f),
        blurOverlay = Color.Black.copy(alpha = 0.12f),
        bubbleSelf = Color(0xFFE1F2FB),
        success = Color(0xFF127A37),
    )

val LinuxDoDarkPalette =
    ForHappyPalette(
        bg = Color(0xFF1D1F21),
        surface = Color(0xFF25282A),
        surface2 = Color(0xFF2F3336),
        text = Color(0xFFDDDDDD),
        muted = Color(0xFFA3A3A3),
        primary = Color(0xFF6EC3FB),
        onPrimary = Color(0xFF0A1924),
        accent = Color(0xFF274863),
        gold = Color(0xFFF59E0B),
        line = Color(0xFF7B7F85),
        danger = Color(0xFFF87171),
        isDark = true,
        appDisplayName = "LINUX DO",
        surfaceRaised = Color(0xFF33373B),
        textDisabled = Color(0xFF666666),
        primaryContainer = Color(0xFF274863),
        redpacket = Color(0xFFC62828),
        like = Color(0xFFFA6C8D),
        badge = Color(0xFFC2255C),
        highlight = Color(0xFF3B3A24),
        scrim = Color.Black.copy(alpha = 0.56f),
        blurOverlay = Color.Black.copy(alpha = 0.24f),
        bubbleSelf = Color(0xFF274863),
        success = Color(0xFF22C55E),
    )

val ModernAiryLightPalette =
    ForHappyPalette(
        bg = Color(0xFFF3F6F9),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFE8EEF4),
        text = Color(0xFF0F172A),
        muted = Color(0xFF526277),
        primary = Color(0xFF4A6B8A),
        onPrimary = Color(0xFFFFFFFF),
        accent = Color(0xFF5D81A3),
        gold = Color(0xFF9A5204),
        line = Color(0xFF7B8794),
        danger = Color(0xFFE11D48),
        isDark = false,
        appDisplayName = "尽欢",
        surfaceRaised = Color(0xFFFFFFFF),
        textDisabled = Color(0xFF94A3B8),
        primaryContainer = Color(0xFFE4ECF4),
        redpacket = Color(0xFFC62828),
        like = Color(0xFFFF3B5C),
        badge = Color(0xFFC81E32),
        highlight = Color(0xFFFFF3C4),
        scrim = Color.Black.copy(alpha = 0.40f),
        blurOverlay = Color.Black.copy(alpha = 0.12f),
        bubbleSelf = Color(0xFFE1EAF3),
        success = Color(0xFF047857),
        isModernUi = true,
        glassSurface = Color(0xF2F7F9FC),
        glassBorder = Color(0x140F172A),
        cardBorder = Color.Transparent,
    )

val ModernObsidianDarkPalette =
    ForHappyPalette(
        bg = Color(0xFF0B0E13),
        surface = Color(0xFF151B23),
        surface2 = Color(0xFF1E2631),
        text = Color(0xFFF1F5F9),
        muted = Color(0xFF8B98AF),
        primary = Color(0xFF84A9CE),
        onPrimary = Color(0xFF0B1219),
        accent = Color(0xFF82A4C4),
        gold = Color(0xFFFBBF24),
        line = Color(0xFF6B7785),
        danger = Color(0xFFFB7185),
        isDark = true,
        appDisplayName = "尽欢",
        surfaceRaised = Color(0xFF202936),
        textDisabled = Color(0xFF525E73),
        primaryContainer = Color(0xFF1F2D3D),
        redpacket = Color(0xFFC62828),
        like = Color(0xFFFF5470),
        badge = Color(0xFFC81E32),
        highlight = Color(0xFF4A3B10),
        scrim = Color.Black.copy(alpha = 0.62f),
        blurOverlay = Color.Black.copy(alpha = 0.26f),
        bubbleSelf = Color(0xFF223244),
        success = Color(0xFF34D399),
        isModernUi = true,
        glassSurface = Color(0xF2131922),
        glassBorder = Color(0x22FFFFFF),
        cardBorder = Color(0x0FFFFFFF),
    )

val LocalForHappyPalette = staticCompositionLocalOf { ModernAiryLightPalette }
val LocalAppUiStyle = staticCompositionLocalOf { AppUiStyle.MODERN }
val LocalAccentColorConfig = staticCompositionLocalOf { AccentColorConfig() }
val LocalPrivacyStealthConfig = staticCompositionLocalOf { PrivacyStealthConfig() }
val LocalBossKeyActive = staticCompositionLocalOf { false }

private val ForHappyShapes =
    Shapes(
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

fun parseHexColorOrNull(raw: String): Color? =
    parseSharedHexColorOrNull(
        raw = raw,
        alphaOrder = HexAlphaOrder.ANDROID_ARGB,
        allowShortHex = false,
        allowAlpha = false,
    )

fun formatColorHex(color: Color): String {
    val r = (color.red.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
    val g = (color.green.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
    val b = (color.blue.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
    return String.format(java.util.Locale.US, "#%02X%02X%02X", r, g, b)
}

fun colorToHsv(color: Color): FloatArray {
    val r = color.red.coerceIn(0f, 1f)
    val g = color.green.coerceIn(0f, 1f)
    val b = color.blue.coerceIn(0f, 1f)
    val maxC = maxOf(r, g, b)
    val minC = minOf(r, g, b)
    val delta = maxC - minC
    val hue =
        when {
            delta <= 1e-5f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }
    val sat = if (maxC <= 1e-5f) 0f else (delta / maxC).coerceIn(0f, 1f)
    return floatArrayOf(hue, sat, maxC)
}

fun hsvToColor(
    hue: Float,
    saturation: Float,
    value: Float,
): Color {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)
    val c = v * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (r1, g1, b1) =
        when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f,
    )
}

private val ContrastDarkInk = Color(0xFF0B1219)
private val ContrastLightInk = Color(0xFFFFFFFF)

fun relativeLuminance(color: Color): Float {
    fun linearize(channel: Float): Float {
        val c = channel.coerceIn(0f, 1f)
        return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }
    return 0.2126f * linearize(color.red) +
        0.7152f * linearize(color.green) +
        0.0722f * linearize(color.blue)
}

fun compositeOverOpaque(
    foreground: Color,
    background: Color,
): Color {
    val alpha = foreground.alpha.coerceIn(0f, 1f)
    if (alpha >= 0.999f) return foreground.copy(alpha = 1f)
    val inv = 1f - alpha
    return Color(
        red = (foreground.red * alpha + background.red * inv).coerceIn(0f, 1f),
        green = (foreground.green * alpha + background.green * inv).coerceIn(0f, 1f),
        blue = (foreground.blue * alpha + background.blue * inv).coerceIn(0f, 1f),
        alpha = 1f,
    )
}

fun contrastRatio(
    foreground: Color,
    background: Color,
): Float {
    val opaqueBg = background.copy(alpha = 1f)
    val compositedFg = compositeOverOpaque(foreground, opaqueBg)
    val l1 = relativeLuminance(compositedFg)
    val l2 = relativeLuminance(opaqueBg)
    val lighter = maxOf(l1, l2)
    val darker = minOf(l1, l2)
    return (lighter + 0.05f) / (darker + 0.05f)
}

fun resolveAccessibleOnColor(
    background: Color,
    darkInk: Color = ContrastDarkInk,
    lightInk: Color = ContrastLightInk,
): Color {
    val darkContrast = contrastRatio(darkInk, background)
    val lightContrast = contrastRatio(lightInk, background)
    return when {
        darkContrast >= lightContrast && darkContrast >= 4.5f -> darkInk
        lightContrast >= 4.5f -> lightInk
        else -> {
            val pureBlackContrast = contrastRatio(Color.Black, background)
            if (pureBlackContrast >= lightContrast) Color.Black else lightInk
        }
    }
}

fun lerpColor(
    start: Color,
    stop: Color,
    fraction: Float,
): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (stop.red - start.red) * t,
        green = start.green + (stop.green - start.green) * t,
        blue = start.blue + (stop.blue - start.blue) * t,
        alpha = start.alpha + (stop.alpha - start.alpha) * t,
    )
}

fun applyCustomAccentToPalette(
    base: ForHappyPalette,
    seed: Color,
): ForHappyPalette {
    val hsv = colorToHsv(seed)
    val h = hsv[0]
    var s = hsv[1]
    var v = hsv[2]
    val containerBlend = if (base.isDark) 0.22f else 0.13f

    fun buildContainer(primary: Color): Color = lerpColor(base.surface, primary, containerBlend)

    fun meetsTargets(primary: Color): Boolean {
        val container = buildContainer(primary)
        val onPrimary = resolveAccessibleOnColor(primary)
        return contrastRatio(primary, base.surface) >= 4.5f &&
            contrastRatio(primary, base.bg) >= 4.5f &&
            contrastRatio(primary, container) >= 4.5f &&
            contrastRatio(onPrimary, primary) >= 4.5f
    }

    var effectivePrimary = hsvToColor(h, s, v)
    if (!meetsTargets(effectivePrimary)) {
        if (!base.isDark) {
            for (step in 0 until 40) {
                if (meetsTargets(effectivePrimary)) break
                v = (v - 0.03f).coerceAtLeast(0.05f)
                if (s < 0.25f && s > 0.02f) s = (s + 0.02f).coerceAtMost(0.45f)
                effectivePrimary = hsvToColor(h, s, v)
            }
        } else {
            for (step in 0 until 40) {
                if (meetsTargets(effectivePrimary)) break
                if (v < 0.96f) {
                    v = (v + 0.04f).coerceAtMost(0.96f)
                } else {
                    s = (s - 0.04f).coerceAtLeast(0.0f)
                }
                effectivePrimary = hsvToColor(h, s, v)
            }
        }
    }

    val onPrimary = resolveAccessibleOnColor(effectivePrimary)
    val primaryContainer = buildContainer(effectivePrimary)
    val bubbleSelf = lerpColor(base.surface, effectivePrimary, if (base.isDark) 0.25f else 0.15f)
    val companionAccent =
        hsvToColor(
            hue = (h + 22f) % 360f,
            saturation = s.coerceIn(0.20f, 0.86f),
            value = if (base.isDark) v.coerceAtLeast(0.68f) else v.coerceIn(0.42f, 0.82f),
        )

    return base.copy(
        primary = effectivePrimary,
        onPrimary = onPrimary,
        accent = companionAccent,
        primaryContainer = primaryContainer,
        bubbleSelf = bubbleSelf,
    )
}

fun resolveForHappyPalette(
    mode: AppThemeMode,
    uiStyle: AppUiStyle = AppUiStyle.MODERN,
    privacyConfig: PrivacyStealthConfig = PrivacyStealthConfig(),
    systemDark: Boolean = false,
    accentConfig: AccentColorConfig = AccentColorConfig(),
    dynamicSeedColor: Color? = null,
): ForHappyPalette {
    val useDark =
        when (mode) {
            AppThemeMode.WARM_PAPER_LIGHT -> false
            AppThemeMode.PINE_NIGHT_DARK -> true
            AppThemeMode.FOLLOW_SYSTEM -> systemDark
            AppThemeMode.FEISHU_WORK -> false
            AppThemeMode.LINUX_DO -> false
        }
    val effectiveDisguise =
        when {
            privacyConfig.disguiseMode != AppDisguiseMode.NONE -> privacyConfig.disguiseMode
            mode == AppThemeMode.FEISHU_WORK -> AppDisguiseMode.FEISHU
            mode == AppThemeMode.LINUX_DO -> AppDisguiseMode.LINUX_DO
            else -> AppDisguiseMode.NONE
        }
    if (effectiveDisguise == AppDisguiseMode.FEISHU) {
        return if (useDark) FeishuWorkDarkPalette else FeishuWorkPalette
    }
    if (effectiveDisguise == AppDisguiseMode.LINUX_DO) {
        return if (useDark) LinuxDoDarkPalette else LinuxDoPalette
    }
    val base =
        when (uiStyle) {
            AppUiStyle.MODERN -> if (useDark) ModernObsidianDarkPalette else ModernAiryLightPalette
            AppUiStyle.CLASSIC_WEB -> if (useDark) PineNightDarkPalette else WarmPaperLightPalette
        }
    val seedColor =
        when (accentConfig.mode) {
            AccentColorMode.DEFAULT -> null
            AccentColorMode.DYNAMIC -> dynamicSeedColor
            AccentColorMode.PRESET -> parseHexColorOrNull(accentConfig.resolvedPresetOrCustomHex())
            AccentColorMode.CUSTOM -> parseHexColorOrNull(accentConfig.customHex)
        }
    return if (seedColor != null) applyCustomAccentToPalette(base, seedColor) else base
}

@Composable
fun ForHappyTheme(
    mode: AppThemeMode,
    uiStyle: AppUiStyle = AppUiStyle.MODERN,
    accentConfig: AccentColorConfig = AccentColorConfig(),
    privacyConfig: PrivacyStealthConfig = PrivacyStealthConfig(),
    seenTracker: SeenTracker? = null,
    bossKeyActive: Boolean = false,
    pauseCosmeticAnimations: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val systemReducedMotion = rememberSystemReducedMotion()
    val effectivePauseCosmeticAnimations =
        shouldPauseCosmeticAnimations(
            systemReducedMotion = systemReducedMotion,
            userPauseCosmeticAnimations = pauseCosmeticAnimations,
        )
    val context = LocalContext.current
    val useDarkForDynamic =
        when (mode) {
            AppThemeMode.WARM_PAPER_LIGHT -> false
            AppThemeMode.PINE_NIGHT_DARK -> true
            else -> systemDark
        }
    val dynamicSeed =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (useDarkForDynamic) dynamicDarkColorScheme(context).primary else dynamicLightColorScheme(context).primary
        } else {
            null
        }
    val palette =
        resolveForHappyPalette(
            mode = mode,
            uiStyle = uiStyle,
            privacyConfig = privacyConfig,
            systemDark = systemDark,
            accentConfig = accentConfig,
            dynamicSeedColor = dynamicSeed,
        )
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            var ctx = view.context
            while (ctx is android.content.ContextWrapper && ctx !is Activity) {
                ctx = ctx.baseContext
            }
            val window = (ctx as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !palette.isDark
            controller.isAppearanceLightNavigationBars = !palette.isDark
        }
    }

    val onSecondarySafe = resolveAccessibleOnColor(palette.accent)
    val colorScheme =
        if (palette.isDark) {
            darkColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                primaryContainer = palette.primaryContainer,
                onPrimaryContainer = palette.primary,
                secondary = palette.accent,
                onSecondary = onSecondarySafe,
                secondaryContainer = palette.primaryContainer,
                onSecondaryContainer = palette.primary,
                background = palette.bg,
                onBackground = palette.text,
                surface = palette.surface,
                onSurface = palette.text,
                surfaceVariant = palette.surface2,
                onSurfaceVariant = palette.muted,
                surfaceContainer = palette.surface,
                surfaceContainerHigh = palette.surfaceRaised,
                surfaceContainerHighest = palette.surface2,
                outline = palette.line,
                outlineVariant = palette.line,
                error = palette.danger,
            )
        } else {
            lightColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                primaryContainer = palette.primaryContainer,
                onPrimaryContainer = palette.primary,
                secondary = palette.accent,
                onSecondary = onSecondarySafe,
                secondaryContainer = palette.primaryContainer,
                onSecondaryContainer = palette.primary,
                background = palette.bg,
                onBackground = palette.text,
                surface = palette.surface,
                onSurface = palette.text,
                surfaceVariant = palette.surface2,
                onSurfaceVariant = palette.muted,
                surfaceContainer = palette.surface,
                surfaceContainerHigh = palette.surfaceRaised,
                surfaceContainerHighest = palette.surface2,
                outline = palette.line,
                outlineVariant = palette.line,
                error = palette.danger,
            )
        }

    CompositionLocalProvider(
        LocalForHappyPalette provides palette,
        LocalAppUiStyle provides uiStyle,
        LocalAccentColorConfig provides accentConfig,
        LocalPrivacyStealthConfig provides privacyConfig,
        LocalSeenTracker provides seenTracker,
        LocalBossKeyActive provides bossKeyActive,
        LocalPauseCosmeticAnimations provides effectivePauseCosmeticAnimations,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ForHappyTypography,
            shapes = ForHappyShapes,
            content = content,
        )
    }
}
