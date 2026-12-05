package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.config.ChatItemVisibility
import com.m57.hermescontrol.data.config.ChatPrefs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The transcript's visibility rules, as a table.
 *
 * Two things are structural rather than incidental:
 *
 * - A suppressed message is suppressed **by the item**, not by filtering the list. The list keeps its
 *   length, so row keys, search match indices and the scroll controller's item count stay correct
 *   without any of them knowing this feature exists.
 * - `SYSTEM` is never suppressed. Approvals are `SystemBubble` on a `SYSTEM` message, so no setting
 *   can hide a question the agent is waiting on.
 */
class TranscriptPresentationTest {
    private fun prefs(
        reasoning: ChatItemVisibility = ChatItemVisibility.COLLAPSED,
        tool: ChatItemVisibility = ChatItemVisibility.COLLAPSED,
    ) = ChatPrefs(reasoningVisibility = reasoning, toolVisibility = tool)

    private fun assistant(
        content: String = "answer",
        reasoning: String = "",
        streaming: Boolean = false,
    ) = ChatMessage(role = MessageRole.ASSISTANT, content = content, reasoningText = reasoning, isStreaming = streaming)

    private fun tool(status: ToolStatus? = ToolStatus.COMPLETED) =
        ChatMessage(role = MessageRole.TOOL, content = "{}", toolStatus = status)

    @Test
    fun a_tool_call_is_hidden_when_finished_and_hidden_is_chosen() {
        val p = presentationFor(tool(), prefs(tool = ChatItemVisibility.HIDDEN))
        assertFalse(p.bubble, "a finished tool call must render nothing at all")
        assertEquals(ToolMode.NONE, p.tool)
    }

    @Test
    fun a_running_tool_keeps_one_line_when_hidden() {
        val p = presentationFor(tool(ToolStatus.RUNNING), prefs(tool = ChatItemVisibility.HIDDEN))
        assertTrue(p.bubble, "a running tool must not leave the user staring at silence")
        assertEquals(ToolMode.PROGRESS, p.tool)
    }

    @Test
    fun collapsed_keeps_the_tool_card_unexpanded() {
        val p = presentationFor(tool(), prefs(tool = ChatItemVisibility.COLLAPSED))
        assertEquals(ToolMode.CARD, p.tool)
        assertFalse(p.toolExpanded)
    }

    @Test
    fun shown_expands_the_tool_card_without_a_tap() {
        val p = presentationFor(tool(), prefs(tool = ChatItemVisibility.SHOWN))
        assertEquals(ToolMode.CARD, p.tool)
        assertTrue(p.toolExpanded)
    }

    @Test
    fun reasoning_maps_to_a_fold() {
        val message = assistant(reasoning = "thinking")
        assertEquals(Fold.OPEN, presentationFor(message, prefs(reasoning = ChatItemVisibility.SHOWN)).reasoning)
        assertEquals(Fold.FOLDED, presentationFor(message, prefs(reasoning = ChatItemVisibility.COLLAPSED)).reasoning)
        assertEquals(Fold.NONE, presentationFor(message, prefs(reasoning = ChatItemVisibility.HIDDEN)).reasoning)
    }

    @Test
    fun an_answer_with_only_hidden_reasoning_renders_nothing() {
        val onlyThinking = assistant(content = "", reasoning = "thinking")
        val p = presentationFor(onlyThinking, prefs(reasoning = ChatItemVisibility.HIDDEN))
        assertFalse(p.bubble, "a card with a timestamp, a copy button and no text is not an answer")
    }

    @Test
    fun a_streaming_answer_still_shows_while_reasoning_is_hidden() {
        val streaming = assistant(content = "", reasoning = "thinking", streaming = true)
        assertTrue(
            presentationFor(streaming, prefs(reasoning = ChatItemVisibility.HIDDEN)).bubble,
            "the typing indicator is the only sign that work is happening",
        )
    }

    @Test
    fun system_messages_are_never_suppressed() {
        // Approvals arrive as SYSTEM. A visibility setting that could hide this would leave the agent
        // waiting on an answer nobody can see.
        val approval = ChatMessage(role = MessageRole.SYSTEM, content = "approve?")
        val p =
            presentationFor(approval, prefs(tool = ChatItemVisibility.HIDDEN, reasoning = ChatItemVisibility.HIDDEN))
        assertTrue(p.bubble)
    }

    @Test
    fun user_messages_are_never_suppressed() {
        val user = ChatMessage(role = MessageRole.USER, content = "hi")
        assertTrue(presentationFor(user, prefs(tool = ChatItemVisibility.HIDDEN)).bubble)
    }
}
