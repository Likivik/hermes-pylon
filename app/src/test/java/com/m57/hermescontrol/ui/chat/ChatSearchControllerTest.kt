package com.m57.hermescontrol.ui.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ChatSearchControllerTest {
    private val controller = ChatSearchController()

    @Test
    fun `search includes visible prose occurrences and excludes hidden payloads`() {
        val messages =
            listOf(
                ChatMessage(role = MessageRole.USER, content = "Deploy deploy"),
                ChatMessage(role = MessageRole.TOOL, content = "deploy secret payload"),
                ChatMessage(role = MessageRole.SYSTEM, content = "deploy status"),
                ChatMessage(
                    role = MessageRole.USER,
                    content = "[IMPORTANT: Background process deploy finished]",
                ),
                ChatMessage(
                    role = MessageRole.ASSISTANT,
                    content = "Done",
                    reasoningText = "deploy reasoning",
                ),
            )

        assertEquals(listOf(0), controller.findMatches(messages, "deploy"))
        assertEquals(listOf(4), controller.findMatches(messages, "done"))
    }

    @Test
    fun `search caps degenerate message lists`() {
        val messages =
            List(2_000) {
                ChatMessage(role = MessageRole.USER, content = "a")
            }

        assertEquals(
            ChatSearchController.MAX_SEARCH_MATCHES,
            controller.findMatches(messages, "a").size,
        )
    }
}
