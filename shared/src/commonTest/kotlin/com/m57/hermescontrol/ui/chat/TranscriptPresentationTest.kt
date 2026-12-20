package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.config.ChatItemVisibility
import com.m57.hermescontrol.data.config.ChatPrefs
import kotlin.test.Test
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

    @Test
    fun `tools are never rendered as message bubbles`() {
        val tool = ChatMessage(role = MessageRole.TOOL, content = "{}", toolStatus = ToolStatus.COMPLETED)
        assertFalse(presentationFor(tool, prefs()).bubble)
    }

    @Test
    fun `an answer with content renders a bubble`() {
        assertTrue(presentationFor(assistant(), prefs()).bubble)
    }

    @Test
    fun `reasoning without answer text does not create an empty bubble`() {
        val onlyThinking = assistant(content = "", reasoning = "thinking")
        assertFalse(
            presentationFor(onlyThinking, prefs(reasoning = ChatItemVisibility.SHOWN)).bubble,
            "the activity strip owns reasoning; an empty answer bubble is not an answer",
        )
    }

    @Test
    fun `a streaming answer still shows while reasoning is hidden`() {
        val streaming = assistant(content = "", reasoning = "thinking", streaming = true)
        assertTrue(
            presentationFor(streaming, prefs(reasoning = ChatItemVisibility.HIDDEN)).bubble,
            "the streaming bubble is still the live answer surface",
        )
    }

    @Test
    fun `system messages are never suppressed`() {
        // Approvals arrive as SYSTEM. A visibility setting that could hide this would leave the agent
        // waiting on an answer nobody can see.
        val approval = ChatMessage(role = MessageRole.SYSTEM, content = "approve?")
        val p =
            presentationFor(approval, prefs(tool = ChatItemVisibility.HIDDEN, reasoning = ChatItemVisibility.HIDDEN))
        assertTrue(p.bubble)
    }

    @Test
    fun `user messages are never suppressed`() {
        val user = ChatMessage(role = MessageRole.USER, content = "hi")
        assertTrue(presentationFor(user, prefs(tool = ChatItemVisibility.HIDDEN)).bubble)
    }

    @Test
    fun `completed file changes survive hidden tools`() {
        val activity =
            TurnActivity(
                key = "u1",
                anchorKey = "t1",
                phase = ActivityPhase.DONE,
                turnStart = 0L,
                steps = listOf(ActivityStep("t1", "patch", ToolStatus.COMPLETED, 1L)),
                changes =
                    listOf(
                        FileChange(
                            path = "src/A.kt",
                            kind = FileChangeKind.MODIFIED,
                            added = 1,
                            removed = 1,
                            stepKey = "t1",
                            status = ToolStatus.COMPLETED,
                        ),
                    ),
            )

        val p = activityPresentationFor(activity, prefs(tool = ChatItemVisibility.HIDDEN))

        assertTrue(p.showChanges)
        assertTrue(p.showSummary)
        assertFalse(p.defaultExpanded)
    }

    @Test
    fun `failed-only file changes do not show a change summary`() {
        val activity =
            TurnActivity(
                key = "u1",
                anchorKey = "t1",
                phase = ActivityPhase.DONE,
                turnStart = 0L,
                hasFailure = true,
                steps = listOf(ActivityStep("t1", "patch", ToolStatus.FAILED, 1L)),
                changes =
                    listOf(
                        FileChange(
                            path = "src/A.kt",
                            kind = FileChangeKind.MODIFIED,
                            stepKey = "t1",
                            status = ToolStatus.FAILED,
                        ),
                    ),
            )

        val p = activityPresentationFor(activity, prefs(tool = ChatItemVisibility.HIDDEN))

        assertFalse(p.showChanges)
    }

    @Test
    fun `running-only file changes do not count as completed changes`() {
        val activity =
            TurnActivity(
                key = "u1",
                anchorKey = "t1",
                phase = ActivityPhase.TOOL_RUNNING,
                turnStart = 0L,
                steps = listOf(ActivityStep("t1", "patch", ToolStatus.RUNNING, 1L)),
                changes =
                    listOf(
                        FileChange(
                            path = "src/A.kt",
                            kind = FileChangeKind.MODIFIED,
                            stepKey = "t1",
                            status = ToolStatus.RUNNING,
                        ),
                    ),
            )

        val p = activityPresentationFor(activity, prefs(tool = ChatItemVisibility.HIDDEN))

        assertFalse(p.showChanges)
    }
}
