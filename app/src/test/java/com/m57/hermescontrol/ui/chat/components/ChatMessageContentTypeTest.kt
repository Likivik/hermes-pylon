package com.m57.hermescontrol.ui.chat.components

import com.m57.hermescontrol.ui.chat.ChatMessage
import com.m57.hermescontrol.ui.chat.MessageRole
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class ChatMessageContentTypeTest {
    @Test
    fun `different message roles use distinct reusable layouts`() {
        val types =
            MessageRole.entries.map { role ->
                chatMessageContentType(ChatMessage(role = role, content = "text"))
            }
        assertEquals(MessageRole.entries.size, types.toSet().size)
    }

    @Test
    fun `content and streaming updates retain the layout type`() {
        val message = ChatMessage(role = MessageRole.ASSISTANT, content = "first")
        assertEquals(
            chatMessageContentType(message),
            chatMessageContentType(message.copy(content = "second", isStreaming = true)),
        )
    }

    @Test
    fun `timeline notices do not reuse ordinary message layouts`() {
        val message = ChatMessage(role = MessageRole.ASSISTANT, content = "notice")
        assertEquals("system_event", chatMessageContentType(message.copy(displayKind = "notice")))
        assertNotEquals(
            chatMessageContentType(message),
            chatMessageContentType(message.copy(displayKind = "notice")),
        )
    }

    @Test
    fun `untagged background notifications use the timeline layout type`() {
        val marker =
            ChatMessage(
                role = MessageRole.USER,
                content = "[IMPORTANT: Background process proc_1 finished]",
            )
        assertEquals("system_event", chatMessageContentType(marker))
        assertNotEquals(
            chatMessageContentType(ChatMessage(role = MessageRole.USER, content = "hello")),
            chatMessageContentType(marker),
        )
    }

    @Test
    fun `hidden tool rows use a distinct layout type`() {
        val tool = ChatMessage(role = MessageRole.TOOL, content = "{}")
        assertEquals("tool_activity_hidden", chatMessageContentType(tool, hiddenTool = true))
        assertNotEquals(
            chatMessageContentType(tool),
            chatMessageContentType(tool, hiddenTool = true),
        )
    }
}
