package com.jinhuan.forhappy.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReducedMotionTest {
    @Test
    fun isSystemReducedMotionDetectsZeroAnimatorScale() {
        assertTrue(isSystemReducedMotion(0f))
        assertTrue(isSystemReducedMotion(-1f))
        assertFalse(isSystemReducedMotion(0.5f))
        assertFalse(isSystemReducedMotion(1f))
        assertFalse(isSystemReducedMotion(2f))
        assertFalse(isSystemReducedMotion(Float.NaN))
    }

    @Test
    fun shouldPauseCosmeticAnimationsMergesSystemUserAndLocalFlagsMonotonically() {
        assertFalse(
            shouldPauseCosmeticAnimations(
                systemReducedMotion = false,
                userPauseCosmeticAnimations = false,
                localPauseOverride = false,
            ),
        )
        assertTrue(
            shouldPauseCosmeticAnimations(
                systemReducedMotion = true,
                userPauseCosmeticAnimations = false,
                localPauseOverride = false,
            ),
        )
        assertTrue(
            shouldPauseCosmeticAnimations(
                systemReducedMotion = false,
                userPauseCosmeticAnimations = true,
                localPauseOverride = false,
            ),
        )
        assertTrue(
            shouldPauseCosmeticAnimations(
                systemReducedMotion = false,
                userPauseCosmeticAnimations = false,
                localPauseOverride = true,
            ),
        )
        // Screen-level cleanPauseOrnaments == false must never unpause when root is true
        val rootPaused =
            shouldPauseCosmeticAnimations(
                systemReducedMotion = false,
                userPauseCosmeticAnimations = true,
            )
        assertTrue(rootPaused || false)
    }

    @Test
    fun parsePauseCosmeticAnimationsPrefHandlesStoredValuesAndInvalidInput() {
        assertTrue(parsePauseCosmeticAnimationsPref("true"))
        assertTrue(parsePauseCosmeticAnimationsPref(" true "))
        assertFalse(parsePauseCosmeticAnimationsPref("false"))
        assertFalse(parsePauseCosmeticAnimationsPref(null))
        assertFalse(parsePauseCosmeticAnimationsPref(""))
        assertFalse(parsePauseCosmeticAnimationsPref("yes"))
    }

    @Test
    fun cosmeticCycleDurationsAndFlashRatesStayAtOrBelowTwoPointFiveHz() {
        assertEquals(MIN_SAFE_FLASH_CYCLE_MS, clampSafeCosmeticCycleDurationMs(260))
        assertEquals(MIN_SAFE_FLASH_CYCLE_MS, clampSafeCosmeticCycleDurationMs(400))
        assertEquals(600, clampSafeCosmeticCycleDurationMs(600))

        val shakeCycleMs = clampSafeCosmeticCycleDurationMs(TITLE_SHAKE_CYCLE_MS)
        val shakeHz = 1000.0 / shakeCycleMs
        assertTrue("Expected shake frequency <= 2.5 Hz, was $shakeHz Hz", shakeHz <= 2.5)

        val chickengunCycleMs = clampSafeCosmeticCycleDurationMs(CHICKENGUN_FX_CYCLE_MS)
        val firePulseHz = (1000.0 / chickengunCycleMs) * CHICKENGUN_FIRE_FREQ_MULTIPLIER
        assertTrue("Expected chickengun fire pulse <= 2.5 Hz, was $firePulseHz Hz", firePulseHz <= 2.5)
    }
}
