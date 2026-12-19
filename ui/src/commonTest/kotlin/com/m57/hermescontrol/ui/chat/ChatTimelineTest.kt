package com.m57.hermescontrol.ui.chat

import kotlin.test.Test
import kotlin.test.assertEquals

class ChatTimelineTest {
    private fun msg(content: String) = ChatMessage(role = MessageRole.USER, content = content)

    private val messages = listOf(msg("m0"), msg("m1"), msg("m2"))
    private val rowKeys = listOf("k0", "k1", "k2")

    @Test
    fun entries_areOrderedTailFirst() {
        val streaming = ChatMessage(role = MessageRole.ASSISTANT, content = "live", isStreaming = true)
        val entries =
            chatTimelineEntries(
                messages = messages,
                rowKeys = rowKeys,
                streamingMessage = streaming,
                isThinking = true,
                clarifyRequest = ClarifyUi(text = "q?", options = listOf("a", "b")),
                isLoadingOlder = false,
            )

        assertEquals(
            listOf(
                ChatTimelineEntry.Clarify,
                ChatTimelineEntry.Thinking,
                ChatTimelineEntry.Streaming(streaming, "streaming-${streaming.id}"),
                ChatTimelineEntry.Message(2, messages[2], "k2"),
                ChatTimelineEntry.Message(1, messages[1], "k1"),
                ChatTimelineEntry.Message(0, messages[0], "k0"),
            ),
            entries,
        )
        assertEquals(0, entries.indexOf(ChatTimelineEntry.Clarify))
    }

    @Test
    fun entries_putLoadingOlderAtTheFarEnd() {
        val entries =
            chatTimelineEntries(
                messages = messages,
                rowKeys = rowKeys,
                streamingMessage = null,
                isThinking = false,
                clarifyRequest = null,
                isLoadingOlder = true,
            )

        assertEquals(ChatTimelineEntry.Message(2, messages[2], "k2"), entries.first())
        assertEquals(ChatTimelineEntry.LoadingOlder, entries.last())
        assertEquals(4, entries.size)
    }

    @Test
    fun indexForMessage_countsTailRows() {
        assertEquals(
            2,
            chatTimelineIndexForMessage(
                0,
                3,
                hasStreamingMessage = false,
                isThinking = false,
                hasClarifyRequest = false,
            ),
        )
        assertEquals(
            0,
            chatTimelineIndexForMessage(
                2,
                3,
                hasStreamingMessage = false,
                isThinking = false,
                hasClarifyRequest = false,
            ),
        )
        assertEquals(
            2,
            chatTimelineIndexForMessage(2, 3, hasStreamingMessage = true, isThinking = true, hasClarifyRequest = false),
        )
        assertEquals(
            3,
            chatTimelineIndexForMessage(2, 3, hasStreamingMessage = true, isThinking = true, hasClarifyRequest = true),
        )
    }

    @Test
    fun indexForMessage_matchesEntriesIndex() {
        val streaming = ChatMessage(role = MessageRole.ASSISTANT, content = "live", isStreaming = true)
        val entries =
            chatTimelineEntries(
                messages = messages,
                rowKeys = rowKeys,
                streamingMessage = streaming,
                isThinking = true,
                clarifyRequest = ClarifyUi(text = "q?", options = listOf("a")),
                isLoadingOlder = true,
            )
        for (m in 0 until messages.size) {
            val expected = entries.indexOfFirst { it is ChatTimelineEntry.Message && it.messageIndex == m }
            val mapped =
                chatTimelineIndexForMessage(
                    messageIndex = m,
                    messageCount = messages.size,
                    hasStreamingMessage = true,
                    isThinking = true,
                    hasClarifyRequest = true,
                )
            assertEquals(expected, mapped)
        }
    }

    @Test
    fun forwardIndex_isDistanceFromTheEnd() {
        assertEquals(0, chatTimelineForwardIndex(reverseIndex = 9, totalItemsCount = 10))
        assertEquals(9, chatTimelineForwardIndex(reverseIndex = 0, totalItemsCount = 10))
        assertEquals(0, chatTimelineForwardIndex(reverseIndex = 0, totalItemsCount = 0))
    }

    @Test
    fun count_includesEveryTailRow() {
        assertEquals(3, chatTimelineCount(3, false, false, false, false))
        assertEquals(7, chatTimelineCount(3, true, true, true, true))
    }
}
