package com.jinhuan.forhappy.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.jinhuan.forhappy.R

/**
 * Pure formatting helpers for concise, localized image content descriptions.
 * Keeps TalkBack labels predictable when post titles, authors, or captions are blank,
 * and avoids leaking hidden content when blur privacy is enabled.
 */
object MediaAccessibilityLabels {
    private const val MAX_SNIPPET_LENGTH = 32

    fun sanitizeSnippet(
        raw: String?,
        maxLength: Int = MAX_SNIPPET_LENGTH,
    ): String? {
        val collapsed =
            raw
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                .orEmpty()
        if (collapsed.isEmpty()) return null
        return if (collapsed.length <= maxLength) {
            collapsed
        } else {
            collapsed.take(maxLength).trimEnd() + "…"
        }
    }

    fun formatGalleryTile(
        index: Int,
        totalCount: Int,
        isBlurred: Boolean,
        normalTemplate: String = "第 %1\$d 张图片（共 %2\$d 张）",
        blurredTemplate: String = "第 %1\$d 张已模糊图片（共 %2\$d 张）",
    ): String {
        val safeTotal = totalCount.coerceAtLeast(1)
        val safeOneBased = (index + 1).coerceIn(1, safeTotal)
        val template = if (isBlurred) blurredTemplate else normalTemplate
        return String.format(template, safeOneBased, safeTotal)
    }

    fun formatFullscreenImage(
        index: Int,
        totalCount: Int,
        titleOrCaption: String? = null,
        singleFallback: String = "全屏图片",
        singleWithTitleTemplate: String = "「%1\$s」全屏图片",
        indexedFallbackTemplate: String = "第 %1\$d 张全屏图片（共 %2\$d 张）",
        indexedWithTitleTemplate: String = "「%1\$s」第 %2\$d 张全屏图片（共 %3\$d 张）",
    ): String {
        val safeTotal = totalCount.coerceAtLeast(1)
        val safeOneBased = (index + 1).coerceIn(1, safeTotal)
        val cleanTitle = sanitizeSnippet(titleOrCaption)
        return when {
            safeTotal > 1 && cleanTitle != null ->
                String.format(indexedWithTitleTemplate, cleanTitle, safeOneBased, safeTotal)
            safeTotal > 1 ->
                String.format(indexedFallbackTemplate, safeOneBased, safeTotal)
            cleanTitle != null ->
                String.format(singleWithTitleTemplate, cleanTitle)
            else -> singleFallback
        }
    }

    fun formatQuotedReplyThumbnail(
        authorLabel: String?,
        fallback: String = "引用回复缩略图",
        byAuthorTemplate: String = "%1\$s 的引用回复缩略图",
    ): String {
        val cleanAuthor = sanitizeSnippet(authorLabel, maxLength = 20)
        return if (cleanAuthor != null) String.format(byAuthorTemplate, cleanAuthor) else fallback
    }

    fun formatCardCover(
        headline: String?,
        fallback: String = "卡片封面",
        withTitleTemplate: String = "%1\$s 封面",
    ): String {
        val cleanHeadline = sanitizeSnippet(headline, maxLength = 24)
        return if (cleanHeadline != null) String.format(withTitleTemplate, cleanHeadline) else fallback
    }

    fun formatMessagePreviewThumbnail(
        authorLabel: String?,
        fallback: String = "消息图片缩略图",
        byAuthorTemplate: String = "%1\$s 的消息图片缩略图",
    ): String {
        val cleanAuthor = sanitizeSnippet(authorLabel, maxLength = 20)
        return if (cleanAuthor != null) String.format(byAuthorTemplate, cleanAuthor) else fallback
    }

    fun formatLinkPreviewImage(
        index: Int,
        totalCount: Int,
        singleFallback: String = "链接预览图片",
        indexedTemplate: String = "链接预览第 %1\$d 张图片（共 %2\$d 张）",
    ): String {
        val safeTotal = totalCount.coerceAtLeast(1)
        if (safeTotal <= 1) return singleFallback
        val safeOneBased = (index + 1).coerceIn(1, safeTotal)
        return String.format(indexedTemplate, safeOneBased, safeTotal)
    }

    fun formatProfileCardImage(
        imageCount: Int,
        isBlurred: Boolean,
        singleLabel: String = "内容封面",
        multiTemplate: String = "内容封面（共 %1\$d 张图片）",
        blurredSingleLabel: String = "已模糊内容封面",
        blurredMultiTemplate: String = "已模糊内容封面（共 %1\$d 张图片）",
    ): String {
        val safeCount = imageCount.coerceAtLeast(1)
        return when {
            isBlurred && safeCount > 1 -> String.format(blurredMultiTemplate, safeCount)
            isBlurred -> blurredSingleLabel
            safeCount > 1 -> String.format(multiTemplate, safeCount)
            else -> singleLabel
        }
    }
}

@Composable
fun galleryTileContentDescription(
    index: Int,
    totalCount: Int,
    isBlurred: Boolean,
): String {
    val safeTotal = totalCount.coerceAtLeast(1)
    val safeOneBased = (index + 1).coerceIn(1, safeTotal)
    return if (isBlurred) {
        stringResource(R.string.cd_gallery_tile_blurred, safeOneBased, safeTotal)
    } else {
        stringResource(R.string.cd_gallery_tile, safeOneBased, safeTotal)
    }
}

@Composable
fun fullscreenImageContentDescription(
    index: Int,
    totalCount: Int,
    titleOrCaption: String?,
): String {
    val safeTotal = totalCount.coerceAtLeast(1)
    val safeOneBased = (index + 1).coerceIn(1, safeTotal)
    val cleanTitle = MediaAccessibilityLabels.sanitizeSnippet(titleOrCaption)
    return when {
        safeTotal > 1 && cleanTitle != null ->
            stringResource(R.string.cd_fullscreen_image_indexed_with_title, cleanTitle, safeOneBased, safeTotal)
        safeTotal > 1 ->
            stringResource(R.string.cd_fullscreen_image_indexed, safeOneBased, safeTotal)
        cleanTitle != null ->
            stringResource(R.string.cd_fullscreen_image_single_with_title, cleanTitle)
        else ->
            stringResource(R.string.cd_fullscreen_image_single)
    }
}

@Composable
fun quotedReplyThumbnailContentDescription(authorLabel: String?): String {
    val cleanAuthor = MediaAccessibilityLabels.sanitizeSnippet(authorLabel, maxLength = 20)
    return if (cleanAuthor != null) {
        stringResource(R.string.cd_quoted_reply_thumbnail_by_author, cleanAuthor)
    } else {
        stringResource(R.string.cd_quoted_reply_thumbnail)
    }
}

@Composable
fun cardCoverContentDescription(headline: String?): String {
    val cleanHeadline = MediaAccessibilityLabels.sanitizeSnippet(headline, maxLength = 24)
    return if (cleanHeadline != null) {
        stringResource(R.string.cd_card_cover_with_title, cleanHeadline)
    } else {
        stringResource(R.string.cd_card_cover)
    }
}

@Composable
fun messagePreviewThumbnailContentDescription(authorLabel: String?): String {
    val cleanAuthor = MediaAccessibilityLabels.sanitizeSnippet(authorLabel, maxLength = 20)
    return if (cleanAuthor != null) {
        stringResource(R.string.cd_message_preview_thumbnail_by_author, cleanAuthor)
    } else {
        stringResource(R.string.cd_message_preview_thumbnail)
    }
}

@Composable
fun linkPreviewImageContentDescription(
    index: Int,
    totalCount: Int,
): String {
    val safeTotal = totalCount.coerceAtLeast(1)
    if (safeTotal <= 1) return stringResource(R.string.cd_link_preview_image)
    val safeOneBased = (index + 1).coerceIn(1, safeTotal)
    return stringResource(R.string.cd_link_preview_image_indexed, safeOneBased, safeTotal)
}

@Composable
fun profileCardImageContentDescription(
    imageCount: Int,
    isBlurred: Boolean,
): String {
    val safeCount = imageCount.coerceAtLeast(1)
    return when {
        isBlurred && safeCount > 1 -> stringResource(R.string.cd_profile_card_image_blurred_multi, safeCount)
        isBlurred -> stringResource(R.string.cd_profile_card_image_blurred)
        safeCount > 1 -> stringResource(R.string.cd_profile_card_image_multi, safeCount)
        else -> stringResource(R.string.cd_profile_card_image)
    }
}
