package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.ui.chat.components.chatMessageContentType

/**
 * One row of the transcript, ordered tail-first: index 0 sits on the bottom edge of the reverse
 * [`LazyColumn`] and every index above it is older / earlier in the visual stack.
 *
 * [ChatMessageList] renders these entries with `reverseLayout = true`, so "the bottom" is always
 * index 0, offset 0 — no viewport math, and prepending older history appends at the far end without
 * moving any visible row.
 */
sealed interface ChatTimelineEntry {
    val key: String

    data class Message(
        val messageIndex: Int,
        val message: ChatMessage,
        override val key: String,
    ) : ChatTimelineEntry

    data class Streaming(
        val message: ChatMessage,
        override val key: String,
    ) : ChatTimelineEntry

    data object Thinking : ChatTimelineEntry {
        override val key: String = "typing_indicator"
    }

    data object Clarify : ChatTimelineEntry {
        override val key: String = "clarify_bubble"
    }

    data object LoadingOlder : ChatTimelineEntry {
        override val key: String = "loading-older"
    }
}

fun ChatTimelineEntry.contentType(hiddenToolKeys: Set<String> = emptySet()): String =
    when (this) {
        is ChatTimelineEntry.Message ->
            chatMessageContentType(message, hiddenTool = message.key in hiddenToolKeys)
        is ChatTimelineEntry.Streaming -> chatMessageContentType(message)
        ChatTimelineEntry.Thinking -> "typing_indicator"
        ChatTimelineEntry.Clarify -> "clarify"
        ChatTimelineEntry.LoadingOlder -> "loading-older"
    }

/**
 * Builds the transcript tail-first: index 0 is the bottom edge (clarify bubble, typing indicator,
 * streaming row, newest message), older messages follow, and the loading-older spinner sits at the
 * far end (visual top).
 */
fun chatTimelineEntries(
    messages: List<ChatMessage>,
    rowKeys: List<String>,
    streamingMessage: ChatMessage?,
    isThinking: Boolean,
    clarifyRequest: ClarifyUi?,
    isLoadingOlder: Boolean,
): List<ChatTimelineEntry> {
    val forward =
        buildList(messages.size + 5) {
            if (isLoadingOlder) add(ChatTimelineEntry.LoadingOlder)
            messages.forEachIndexed { index, message ->
                add(ChatTimelineEntry.Message(index, message, rowKeys[index]))
            }
            streamingMessage?.let { add(ChatTimelineEntry.Streaming(it, "streaming-${it.id}")) }
            if (isThinking) add(ChatTimelineEntry.Thinking)
            if (clarifyRequest != null) add(ChatTimelineEntry.Clarify)
        }
    return forward.asReversed()
}

/** Number of rows in the reverse timeline for the given tail flags. */
fun chatTimelineCount(
    messageCount: Int,
    hasStreamingMessage: Boolean,
    isThinking: Boolean,
    hasClarifyRequest: Boolean,
    isLoadingOlder: Boolean,
): Int =
    messageCount +
        listOf(hasStreamingMessage, isThinking, hasClarifyRequest, isLoadingOlder).count { it }

/**
 * Reverse-timeline index for a message index (the mapping search jumps and anchors use).
 * Tail rows (clarify, thinking, streaming) occupy the first slots; message rows follow in reverse
 * message order. The loading-older row sits past the last message and never shifts these indices.
 */
fun chatTimelineIndexForMessage(
    messageIndex: Int,
    messageCount: Int,
    hasStreamingMessage: Boolean,
    isThinking: Boolean,
    hasClarifyRequest: Boolean,
): Int {
    val tailRows = listOf(hasClarifyRequest, isThinking, hasStreamingMessage).count { it }
    return tailRows + (messageCount - 1 - messageIndex)
}

/**
 * Forward-list index (distance from the visual top, where older paging triggers) for a reverse
 * layout position with [totalItemsCount] rows.
 */
fun chatTimelineForwardIndex(
    reverseIndex: Int,
    totalItemsCount: Int,
): Int = (totalItemsCount - 1 - reverseIndex).coerceAtLeast(0)
