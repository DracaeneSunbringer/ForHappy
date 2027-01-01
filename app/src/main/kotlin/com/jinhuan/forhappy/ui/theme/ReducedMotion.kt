package com.jinhuan.forhappy.ui.theme

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

const val KV_PAUSE_COSMETIC_ANIMATIONS = "ui.pause_cosmetic_animations"

/**
 * Minimum cycle period (ms) for continuous cosmetic animations so peak flash/oscillation
 * rate stays at or below 2.5 Hz (safely below WCAG 2.2 SC 2.3.1's 3 Hz threshold).
 */
const val MIN_SAFE_FLASH_CYCLE_MS = 400
const val TITLE_SHAKE_CYCLE_MS = 400
const val CHICKENGUN_FX_CYCLE_MS = 420
const val CHICKENGUN_FIRE_FREQ_MULTIPLIER = 1f

fun isSystemReducedMotion(animatorDurationScale: Float): Boolean = !animatorDurationScale.isNaN() && animatorDurationScale <= 0f

fun shouldPauseCosmeticAnimations(
    systemReducedMotion: Boolean,
    userPauseCosmeticAnimations: Boolean,
    localPauseOverride: Boolean = false,
): Boolean = systemReducedMotion || userPauseCosmeticAnimations || localPauseOverride

fun parsePauseCosmeticAnimationsPref(raw: String?): Boolean = raw?.trim()?.toBooleanStrictOrNull() ?: false

fun clampSafeCosmeticCycleDurationMs(durationMs: Int): Int = durationMs.coerceAtLeast(MIN_SAFE_FLASH_CYCLE_MS)

private fun readSystemReducedMotion(contentResolver: ContentResolver): Boolean {
    val scale =
        runCatching {
            Settings.Global.getFloat(
                contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
    return isSystemReducedMotion(scale)
}

@Composable
fun rememberSystemReducedMotion(): Boolean {
    val context = LocalContext.current
    val contentResolver = context.contentResolver
    var systemReducedMotion by remember(contentResolver) {
        mutableStateOf(readSystemReducedMotion(contentResolver))
    }

    DisposableEffect(contentResolver) {
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    systemReducedMotion = readSystemReducedMotion(contentResolver)
                }
            }
        runCatching {
            if (uri != null) {
                contentResolver.registerContentObserver(uri, false, observer)
            }
        }
        systemReducedMotion = readSystemReducedMotion(contentResolver)
        onDispose {
            runCatching {
                contentResolver.unregisterContentObserver(observer)
            }
        }
    }

    return systemReducedMotion
}
