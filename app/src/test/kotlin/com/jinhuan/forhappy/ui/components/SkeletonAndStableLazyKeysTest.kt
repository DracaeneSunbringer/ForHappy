package com.jinhuan.forhappy.ui.components

import com.jinhuan.forhappy.core.model.NotifItem
import com.jinhuan.forhappy.core.model.StickerEntry
import com.jinhuan.forhappy.ui.theme.MIN_SAFE_FLASH_CYCLE_MS
import com.jinhuan.forhappy.ui.theme.ModernAiryLightPalette
import com.jinhuan.forhappy.ui.theme.ModernObsidianDarkPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkeletonAndStableLazyKeysTest {
    @Test
    fun notifications_markReadReorderPreservesEveryItemStableKey() {
        val n1 = NotifItem(id = 101L, kind = "like", memeId = 10L, userId = 1L, at = 1_700_000_300L, unread = true)
        val n2 = NotifItem(id = 102L, kind = "comment", memeId = 11L, userId = 2L, at = 1_700_000_200L, unread = true)
        val n3 = NotifItem(id = 103L, kind = "reply", memeId = 12L, userId = 3L, at = 1_700_000_100L, unread = false)

        val before = prepareNotificationListItems(listOf(n1, n2, n3), activeKinds = null, onlyUnread = false)
        assertEquals(listOf(101L, 102L, 103L), before.map { it.id })
        val keysBeforeById = before.associate { it.id to it.stableLazyKey() }

        // Mark n1 as read -> n1 moves after unread n2, changing indices of both n1 and n2.
        val after =
            prepareNotificationListItems(
                items = listOf(n1.copy(unread = false), n2, n3),
                activeKinds = null,
                onlyUnread = false,
            )
        assertEquals(listOf(102L, 101L, 103L), after.map { it.id })
        val keysAfterById = after.associate { it.id to it.stableLazyKey() }

        assertEquals(keysBeforeById, keysAfterById)
        assertEquals(after.size, after.map { it.stableLazyKey() }.toSet().size)
    }

    @Test
    fun notifications_deduplicatesIdenticalIdentityKeysAndPrefersUnread() {
        val readDup = NotifItem(id = 201L, kind = "mention", memeId = 20L, userId = 5L, at = 1_700_000_500L, unread = false)
        val unreadDup = readDup.copy(unread = true)
        val distinctItem = NotifItem(id = 202L, kind = "like", memeId = 21L, userId = 6L, at = 1_700_000_400L, unread = false)

        val prepared =
            prepareNotificationListItems(
                items = listOf(readDup, distinctItem, unreadDup),
                activeKinds = null,
                onlyUnread = false,
            )

        assertEquals(2, prepared.size)
        assertTrue(prepared.first().isUnread)
        assertEquals(201L, prepared.first().id)
        assertEquals(2, prepared.map { it.stableLazyKey() }.toSet().size)
    }

    @Test
    fun savedStickers_deduplicatesAndMaintainsIndexIndependentStableKeys() {
        val s1 = StickerEntry(pack = "cat", name = "happy", ext = "webp", messageId = 500L, index = 0)
        val s2 = StickerEntry(pack = "dog", name = "wow", ext = "png", messageId = 501L, index = 1)
        val s1Dup = StickerEntry(pack = "cat", name = "happy", ext = "webp", messageId = 500L, index = 0)
        val s3 = StickerEntry(pack = "custom", name = "wave", url = "https://cdn.example.com/wave.gif", messageId = 502L, index = 0)

        val initial = deduplicateSavedStickers(listOf(s1, s2, s1Dup, s3))
        assertEquals(3, initial.size)
        val initialKeys = initial.associateBy({ it.messageId }, { it.stableFavoriteKey() })
        assertEquals(3, initialKeys.values.toSet().size)

        // Remove first sticker and reorder remaining -> keys of surviving stickers stay identical.
        val afterReorder = deduplicateSavedStickers(listOf(s3, s2, s2.copy()))
        assertEquals(2, afterReorder.size)
        assertEquals(initialKeys[501L], afterReorder.first { it.messageId == 501L }.stableFavoriteKey())
        assertEquals(initialKeys[502L], afterReorder.first { it.messageId == 502L }.stableFavoriteKey())
        assertEquals(2, afterReorder.map { it.stableFavoriteKey() }.toSet().size)
    }

    @Test
    fun assignStableKeys_preservesPureBusinessKeysAndDisambiguatesDuplicates() {
        val items = listOf("alpha", "beta", "alpha", "gamma", "alpha")
        val keyed = assignStableKeys(items) { "item_$it" }

        assertEquals(listOf("item_alpha", "item_beta", "item_alpha#1", "item_gamma", "item_alpha#2"), keyed.map { it.key })
        assertEquals(items.size, keyed.map { it.key }.toSet().size)

        // Reordering unique items does not change their keys.
        val uniqueA = assignStableKeys(listOf("beta", "gamma")) { "item_$it" }.associate { it.item to it.key }
        val uniqueB = assignStableKeys(listOf("gamma", "beta")) { "item_$it" }.associate { it.item to it.key }
        assertEquals(uniqueA, uniqueB)
    }

    @Test
    fun skeletonAnimation_respectsReducedMotionAndSafeFlashCycle() {
        assertTrue(SKELETON_SHIMMER_CYCLE_MS >= MIN_SAFE_FLASH_CYCLE_MS)
        assertEquals(MIN_SAFE_FLASH_CYCLE_MS, resolveSkeletonCycleDurationMs(100))
        assertEquals(MIN_SAFE_FLASH_CYCLE_MS, resolveSkeletonCycleDurationMs(0))
        assertEquals(1200, resolveSkeletonCycleDurationMs(1200))

        assertTrue(resolveSkeletonShimmerEnabled(systemReducedMotion = false, pauseCosmeticAnimations = false))
        assertFalse(resolveSkeletonShimmerEnabled(systemReducedMotion = true, pauseCosmeticAnimations = false))
        assertFalse(resolveSkeletonShimmerEnabled(systemReducedMotion = false, pauseCosmeticAnimations = true))
        assertFalse(resolveSkeletonShimmerEnabled(systemReducedMotion = true, pauseCosmeticAnimations = true))
        assertFalse(resolveSkeletonShimmerEnabled(systemReducedMotion = false, pauseCosmeticAnimations = false, localPauseOverride = true))

        // Verify light and dark palettes produce distinct base & highlight tones.
        assertNotEquals(
            resolveSkeletonBaseColor(ModernAiryLightPalette),
            resolveSkeletonHighlightColor(ModernAiryLightPalette),
        )
        assertNotEquals(
            resolveSkeletonBaseColor(ModernObsidianDarkPalette),
            resolveSkeletonHighlightColor(ModernObsidianDarkPalette),
        )
    }
}
