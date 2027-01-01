package com.jinhuan.forhappy.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jinhuan.forhappy.ui.theme.ForHappyDimens

const val DEFAULT_TEXT_FIELD_ERROR_MESSAGE = "输入有误"

/**
 * Formats an accessible state description for bottom navigation / dock tabs combining
 * unread badge counts, @mention alerts, and unread dot indicators.
 */
fun formatTabUnreadStateDescription(
    badgeCount: Int = 0,
    badgeIsMention: Boolean = false,
    showDot: Boolean = false,
): String =
    when {
        badgeIsMention && badgeCount > 0 -> "有 @提及，${formatUnreadBadgeCount(badgeCount)} 条未读"
        badgeIsMention -> "有 @提及"
        badgeCount > 0 -> "${formatUnreadBadgeCount(badgeCount)} 条未读"
        showDot -> "有新动态"
        else -> ""
    }

/**
 * Formats an accessible state description for notification bell buttons.
 */
fun formatBellUnreadStateDescription(unreadCount: Int): String = if (unreadCount > 0) "${formatUnreadBadgeCount(unreadCount)} 条未读通知" else "暂无未读通知"

/**
 * Maps a raw emoji key (Unicode emoji, "+1", or colon-delimited sticker key like "pack:name")
 * into a human-readable label for assistive technologies.
 */
fun formatReactionEmojiLabel(emojiKey: String): String {
    val trimmed = emojiKey.trim()
    if (trimmed.isEmpty()) return "表情回应"
    if (trimmed == "+1") return "赞同"
    val colonIdx = trimmed.indexOf(':')
    if (colonIdx > 0 && colonIdx < trimmed.lastIndex) {
        val name = trimmed.substring(colonIdx + 1).replace('_', ' ')
        return "表情 $name"
    }
    return trimmed
}

/**
 * Returns (contentDescription, stateDescription) for a toggleable [ReactionChip].
 */
fun formatReactionChipAccessibility(
    emojiKey: String,
    count: Int,
    mine: Boolean,
): Pair<String, String> {
    val label = formatReactionEmojiLabel(emojiKey)
    val contentDesc = if (count > 0) "$label，$count 人回应" else label
    val stateDesc = if (mine) "已回应" else "未回应"
    return contentDesc to stateDesc
}

/**
 * Resolves the programmatic error announcement string for [ForHappyTextField].
 */
fun resolveTextFieldErrorMessage(errorText: String?): String = errorText?.trim().takeUnless { it.isNullOrEmpty() } ?: DEFAULT_TEXT_FIELD_ERROR_MESSAGE

/**
 * Resolves the effective touch-target minimum size for [ForHappyIconAction], enforcing
 * WCAG 2.2 SC 2.5.8 (24dp minimum floor in compact mode, 48dp default otherwise).
 */
fun resolveIconActionTargetSize(
    compact: Boolean,
    minTargetSize: Dp? = null,
): Dp {
    val floor = 24.dp
    val requested = minTargetSize ?: if (compact) 28.dp else ForHappyDimens.minTouchTarget
    return if (requested < floor) floor else requested
}

/**
 * Applies merged tab semantics (WCAG 2.2 SC 4.1.2) including label, selected state,
 * and optional unread/mention state description.
 */
fun Modifier.forHappyTabSemantics(
    label: String,
    selected: Boolean,
    badgeCount: Int = 0,
    badgeIsMention: Boolean = false,
    showDot: Boolean = false,
): Modifier =
    this.semantics(mergeDescendants = true) {
        this.role = Role.Tab
        this.selected = selected
        this.contentDescription = label
        val unreadDesc =
            formatTabUnreadStateDescription(
                badgeCount = badgeCount,
                badgeIsMention = badgeIsMention,
                showDot = showDot,
            )
        if (unreadDesc.isNotEmpty()) {
            this.stateDescription = unreadDesc
        }
    }

/**
 * Applies merged button semantics with optional state description (e.g., unread count).
 */
fun Modifier.forHappyMergedButtonSemantics(
    contentDescription: String,
    stateDescription: String? = null,
): Modifier =
    this.semantics(mergeDescendants = true) {
        this.role = Role.Button
        this.contentDescription = contentDescription
        if (!stateDescription.isNullOrBlank()) {
            this.stateDescription = stateDescription
        }
    }

/**
 * Applies toggle chip semantics for reaction / filter chips.
 */
fun Modifier.forHappyToggleChipSemantics(
    contentDescription: String,
    stateDescription: String,
): Modifier =
    this.semantics(mergeDescendants = true) {
        this.contentDescription = contentDescription
        this.stateDescription = stateDescription
    }

/**
 * Marks a screen or section title as a heading for TalkBack heading navigation (WCAG 2.2 SC 1.3.1).
 */
fun Modifier.forHappyHeading(): Modifier =
    this.semantics {
        heading()
    }

/**
 * Marks a transient status banner or toast as an accessible live region (WCAG 2.2 SC 4.1.3).
 */
fun Modifier.forHappyLiveRegion(
    mode: LiveRegionMode = LiveRegionMode.Polite,
): Modifier =
    this.semantics {
        liveRegion = mode
    }

/**
 * Associates a form label and programmatic error state with a BasicTextField (WCAG 2.2 SC 1.3.1 & SC 3.3.1).
 */
fun Modifier.forHappyTextFieldSemantics(
    label: String?,
    isError: Boolean,
    errorText: String? = null,
): Modifier =
    this.semantics {
        if (!label.isNullOrBlank()) {
            contentDescription = label
        }
        if (isError) {
            error(resolveTextFieldErrorMessage(errorText))
        }
    }
