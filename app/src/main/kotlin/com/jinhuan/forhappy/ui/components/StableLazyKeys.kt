package com.jinhuan.forhappy.ui.components

import com.jinhuan.forhappy.core.model.NotifItem
import com.jinhuan.forhappy.core.model.StickerEntry

/**
 * Wrapper pairing a list item with a deterministic, guaranteed-unique Lazy list key.
 */
data class StableKeyedItem<T>(
    val key: String,
    val item: T,
)

/**
 * Assigns stable business keys to [items]. Distinct items receive their pure [baseKey]
 * (independent of list position). If duplicate items share the same [baseKey], subsequent
 * occurrences receive a deterministic `#<occurrence>` suffix so Compose Lazy containers
 * never throw duplicate-key exceptions.
 */
fun <T> assignStableKeys(
    items: List<T>,
    baseKey: (T) -> String,
): List<StableKeyedItem<T>> {
    if (items.isEmpty()) return emptyList()
    val seenCounts = HashMap<String, Int>(items.size)
    return items.map { item ->
        val raw = baseKey(item)
        val count = seenCounts[raw] ?: 0
        seenCounts[raw] = count + 1
        val uniqueKey = if (count == 0) raw else "$raw#$count"
        StableKeyedItem(key = uniqueKey, item = item)
    }
}

/**
 * Stable, index-independent Lazy key for a [NotifItem].
 */
fun NotifItem.stableLazyKey(): String = "notif_$identityKey"

/**
 * Filters, sorts (unread first, then newest timestamp), and deduplicates notifications by
 * [NotifItem.identityKey] so marking an item read preserves stable keys and never triggers
 * duplicate-key crashes.
 */
fun prepareNotificationListItems(
    items: List<NotifItem>,
    activeKinds: Set<String>?,
    onlyUnread: Boolean,
): List<NotifItem> =
    items
        .asSequence()
        .filter { item ->
            val kindOk = activeKinds == null || item.kind in activeKinds
            val unreadOk = !onlyUnread || item.isUnread
            kindOk && unreadOk
        }.sortedWith(
            compareByDescending<NotifItem> { it.isUnread }
                .thenByDescending { it.effectiveAtSec },
        ).distinctBy { it.identityKey }
        .toList()

/**
 * Stable, index-independent Lazy key for a saved favorite [StickerEntry].
 */
fun StickerEntry.stableFavoriteKey(): String {
    val mediaToken =
        url?.trim().orEmpty().ifBlank {
            "${pack.trim()}:${name.trim()}:${ext.orEmpty().trim()}"
        }
    return "fav_${messageId}_${index}_$mediaToken"
}

/**
 * Deduplicates favorite stickers by [StickerEntry.stableFavoriteKey] while preserving order.
 */
fun deduplicateSavedStickers(stickers: List<StickerEntry>): List<StickerEntry> = stickers.distinctBy { it.stableFavoriteKey() }
