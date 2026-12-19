package com.m57.hermescontrol.ui.chat

/**
 * Unread count derived from a last-seen key, never from a count delta.
 *
 * Older prepends land in front of [lastSeenKey] by construction, so they cannot change this number; a
 * streamed reply enters the message list once, at its key, and counts once. The count is a function of
 * state — `badge = messages after lastSeenKey` — so every writer recomputes it instead of tallying.
 */
fun deriveUnreadCount(
    messages: List<ChatMessage>,
    lastSeenKey: String?,
): Int {
    if (lastSeenKey == null) return 0
    val index = messages.indexOfLast { it.key == lastSeenKey }
    if (index < 0) return 0
    return (messages.size - index - 1).coerceAtLeast(0)
}

/**
 * Keeps [lastSeenKey] anchored when the transcript is replaced under it.
 *
 * A cache or resume key is superseded by the authoritative read, so the literal key can vanish. The
 * reader's position is what "seen" meant, so the replacement row at that position becomes the new anchor.
 */
fun reanchorLastSeenKey(
    oldMessages: List<ChatMessage>,
    newMessages: List<ChatMessage>,
    lastSeenKey: String?,
): String? {
    if (lastSeenKey == null) return null
    if (newMessages.any { it.key == lastSeenKey }) return lastSeenKey
    if (newMessages.isEmpty()) return null
    val oldIndex = oldMessages.indexOfLast { it.key == lastSeenKey }
    if (oldIndex < 0) return newMessages.lastOrNull()?.key
    val anchored = oldIndex.coerceIn(0, newMessages.lastIndex)
    return newMessages[anchored].key
}

/**
 * The FAB badge label: the count, or `99+` above the cap. `null` means no badge.
 */
fun unreadBadgeLabel(count: Int): String? =
    when {
        count <= 0 -> null
        count > UNREAD_BADGE_CAP -> "$UNREAD_BADGE_CAP+"
        else -> count.toString()
    }

const val UNREAD_BADGE_CAP: Int = 99
