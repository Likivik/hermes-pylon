package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.ws.PrivilegedRequestBinding
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatItemTest {
    private fun binding() =
        PrivilegedRequestBinding(
            requestId = "r1",
            runtimeSessionId = "s1",
            profileId = "p1",
            connectionGeneration = 1,
        )

    private fun approvalMessage() =
        ChatMessage(
            role = MessageRole.SYSTEM,
            content = "approve",
            approvalInfo =
                ApprovalInfo(
                    command = "rm -rf /tmp/x",
                    description = null,
                    patternKeys = null,
                    privilegedBinding = binding(),
                ),
            clarifyInfo = ClarifyUi(text = "clarify", options = emptyList()),
            displayKind = "process_complete",
        )

    @Test
    fun `user assistant and tool roles map to their row variants`() {
        val user = resolveTranscriptRow(ChatMessage(role = MessageRole.USER, content = "hi"))
        assertTrue(user is TranscriptRow.User)
        assertEquals(ChatItemKind.USER_MESSAGE, user.kind)
        assertTrue(user.bubble)

        val assistant = resolveTranscriptRow(ChatMessage(role = MessageRole.ASSISTANT, content = "hello"))
        assertTrue(assistant is TranscriptRow.Assistant)
        assertEquals(ChatItemKind.ASSISTANT_MESSAGE, assistant.kind)
        assertTrue(assistant.bubble)

        val tool = resolveTranscriptRow(ChatMessage(role = MessageRole.TOOL, content = "{}"))
        assertTrue(tool is TranscriptRow.ToolActivity)
        assertEquals(ChatItemKind.TOOL_ACTIVITY, tool.kind)
        assertFalse(tool.bubble)
    }

    @Test
    fun `approval keeps precedence over clarify display kind and role`() {
        val row = resolveTranscriptRow(approvalMessage())
        assertTrue(row is TranscriptRow.Approval)
        assertEquals(ChatItemKind.APPROVAL, row.kind)
        assertTrue(row.bubble)
    }

    @Test
    fun `clarify keeps precedence over display kind and role`() {
        val message =
            ChatMessage(
                role = MessageRole.SYSTEM,
                content = "clarify",
                clarifyInfo = ClarifyUi(text = "clarify", options = emptyList()),
                displayKind = "process_complete",
            )
        val row = resolveTranscriptRow(message)
        assertTrue(row is TranscriptRow.Clarify)
        assertEquals(ChatItemKind.CLARIFY, row.kind)
    }

    @Test
    fun `display kind keeps precedence over role and becomes timeline`() {
        val message =
            ChatMessage(
                role = MessageRole.ASSISTANT,
                content = "system event",
                displayKind = "future_kind",
            )
        val row = resolveTranscriptRow(message)
        assertTrue(row is TranscriptRow.Timeline)
        assertEquals(ChatItemKind.SYSTEM_EVENT, row.kind)
        assertEquals(TimelineKind.UNKNOWN, row.event.kind)
        assertEquals("future_kind", row.event.rawKind)
        assertTrue(row.bubble)
    }

    @Test
    fun `untagged background notification becomes timeline instead of user`() {
        val content = "[IMPORTANT: Background process proc_1 finished (exit code 0).\nOutput:\n]"
        val row = resolveTranscriptRow(ChatMessage(role = MessageRole.USER, content = content))
        assertTrue(row is TranscriptRow.Timeline)
        assertEquals(TimelineKind.PROCESS_COMPLETE, row.event.kind)
        assertEquals("process_complete", row.event.rawKind)
        assertNull(row.event.displayText)
        assertEquals(ChatItemKind.SYSTEM_EVENT, row.kind)
    }

    @Test
    fun `partial bracket text remains a user message`() {
        val row =
            resolveTranscriptRow(
                ChatMessage(
                    role = MessageRole.USER,
                    content = "[IMPORTANT: Background process proc_1 finished] trailing",
                ),
            )
        assertTrue(row is TranscriptRow.User)
    }

    @Test
    fun `max iterations nudge becomes timeline only for user rows`() {
        val content =
            "You've reached the maximum number of tool-calling iterations allowed. Please provide a final response."
        val user = resolveTranscriptRow(ChatMessage(role = MessageRole.USER, content = content))
        assertTrue(user is TranscriptRow.Timeline)
        assertEquals(TimelineKind.MAX_ITERATIONS_REACHED, user.event.kind)

        val assistant = resolveTranscriptRow(ChatMessage(role = MessageRole.ASSISTANT, content = content))
        assertTrue(assistant is TranscriptRow.Assistant)
    }

    @Test
    fun `blank assistant row does not render a bubble while streaming row does`() {
        val blank = resolveTranscriptRow(ChatMessage(role = MessageRole.ASSISTANT, content = ""))
        assertFalse(blank.bubble)

        val streaming =
            resolveTranscriptRow(
                ChatMessage(role = MessageRole.ASSISTANT, content = "", isStreaming = true),
            )
        assertTrue(streaming.bubble)
    }

    @Test
    fun `plain system role maps to system row`() {
        val row = resolveTranscriptRow(ChatMessage(role = MessageRole.SYSTEM, content = "status"))
        assertTrue(row is TranscriptRow.System)
        assertEquals(ChatItemKind.SYSTEM_EVENT, row.kind)
        assertTrue(row.bubble)
    }

    @Test
    fun `timeline marker between user rows does not join their group`() {
        val first = ChatMessage(role = MessageRole.USER, content = "first")
        val marker =
            ChatMessage(
                role = MessageRole.USER,
                content = "[IMPORTANT: Background process proc_1 finished]",
            )
        val second = ChatMessage(role = MessageRole.USER, content = "second")

        assertTrue(sameTranscriptGroup(first, second))
        assertFalse(sameTranscriptGroup(first, marker))
        assertFalse(sameTranscriptGroup(marker, second))
    }

    @Test
    fun `notification only transcript does not block resume`() {
        val marker =
            ChatMessage(
                role = MessageRole.USER,
                content = "[IMPORTANT: Background process proc_1 finished]",
            )
        assertFalse(hasEstablishedTranscript(listOf(marker)))
        assertTrue(hasEstablishedTranscript(listOf(ChatMessage(role = MessageRole.USER, content = "hello"))))
    }
}
