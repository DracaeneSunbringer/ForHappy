package com.jinhuan.forhappy.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaAccessibilityLabelsTest {

    @Test
    fun formatGalleryTileUsesOneBasedIndexAndIndicatesBlurredState() {
        assertEquals(
            "第 1 张图片（共 4 张）",
            MediaAccessibilityLabels.formatGalleryTile(index = 0, totalCount = 4, isBlurred = false),
        )
        assertEquals(
            "第 3 张已模糊图片（共 4 张）",
            MediaAccessibilityLabels.formatGalleryTile(index = 2, totalCount = 4, isBlurred = true),
        )
        // Clamps out-of-range bounds defensively
        assertEquals(
            "第 1 张图片（共 1 张）",
            MediaAccessibilityLabels.formatGalleryTile(index = -2, totalCount = 0, isBlurred = false),
        )
    }

    @Test
    fun formatFullscreenImageHandlesSingleMultiAndBlankTitle() {
        assertEquals(
            "全屏图片",
            MediaAccessibilityLabels.formatFullscreenImage(index = 0, totalCount = 1, titleOrCaption = null),
        )
        assertEquals(
            "全屏图片",
            MediaAccessibilityLabels.formatFullscreenImage(index = 0, totalCount = 1, titleOrCaption = "   \n\t "),
        )
        assertEquals(
            "「周末猫猫」全屏图片",
            MediaAccessibilityLabels.formatFullscreenImage(index = 0, totalCount = 1, titleOrCaption = " 周末猫猫 "),
        )
        assertEquals(
            "第 2 张全屏图片（共 5 张）",
            MediaAccessibilityLabels.formatFullscreenImage(index = 1, totalCount = 5, titleOrCaption = null),
        )
        assertEquals(
            "「旅行合集」第 2 张全屏图片（共 5 张）",
            MediaAccessibilityLabels.formatFullscreenImage(index = 1, totalCount = 5, titleOrCaption = "旅行合集"),
        )
    }

    @Test
    fun formatQuotedReplyCardCoverAndMessagePreviewFallbackWhenBlank() {
        assertEquals("引用回复缩略图", MediaAccessibilityLabels.formatQuotedReplyThumbnail(null))
        assertEquals("引用回复缩略图", MediaAccessibilityLabels.formatQuotedReplyThumbnail("   "))
        assertEquals("阿欢 的引用回复缩略图", MediaAccessibilityLabels.formatQuotedReplyThumbnail("阿欢"))

        assertEquals("卡片封面", MediaAccessibilityLabels.formatCardCover(null))
        assertEquals("卡片封面", MediaAccessibilityLabels.formatCardCover(""))
        assertEquals("每日一猜 封面", MediaAccessibilityLabels.formatCardCover("每日一猜"))

        assertEquals("消息图片缩略图", MediaAccessibilityLabels.formatMessagePreviewThumbnail(null))
        assertEquals("小橘 的消息图片缩略图", MediaAccessibilityLabels.formatMessagePreviewThumbnail("小橘"))
    }

    @Test
    fun formatLinkPreviewImageHandlesSingleAndCarousel() {
        assertEquals("链接预览图片", MediaAccessibilityLabels.formatLinkPreviewImage(index = 0, totalCount = 1))
        assertEquals("链接预览第 2 张图片（共 3 张）", MediaAccessibilityLabels.formatLinkPreviewImage(index = 1, totalCount = 3))
    }

    @Test
    fun formatProfileCardImageHandlesMultiCountAndBlurWithoutLeakingContent() {
        assertEquals("内容封面", MediaAccessibilityLabels.formatProfileCardImage(imageCount = 1, isBlurred = false))
        assertEquals("内容封面（共 3 张图片）", MediaAccessibilityLabels.formatProfileCardImage(imageCount = 3, isBlurred = false))
        assertEquals("已模糊内容封面", MediaAccessibilityLabels.formatProfileCardImage(imageCount = 1, isBlurred = true))
        val blurredMulti = MediaAccessibilityLabels.formatProfileCardImage(imageCount = 4, isBlurred = true)
        assertEquals("已模糊内容封面（共 4 张图片）", blurredMulti)
        assertTrue(blurredMulti.contains("已模糊"))
    }

    @Test
    fun sanitizeSnippetCollapsesWhitespaceAndTruncatesLongStrings() {
        assertNull(MediaAccessibilityLabels.sanitizeSnippet("  \n  "))
        assertEquals("hello world", MediaAccessibilityLabels.sanitizeSnippet("  hello\n\t world  "))
        val longText = "这是一段非常长的标题内容用于测试无障碍朗读文本会被自动截断避免冗长播报"
        val truncated = MediaAccessibilityLabels.sanitizeSnippet(longText, maxLength = 12)!!
        assertTrue(truncated.endsWith("…"))
        assertFalse(truncated.length > 13)
    }
}
