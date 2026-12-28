package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.config.ChatItemVisibility
import com.m57.hermescontrol.data.config.ChatPrefs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatActivityTest {
    private fun user(
        key: String = "u1",
        timestamp: Long = 1_000L,
    ) = ChatMessage(
        id = key,
        key = key,
        role = MessageRole.USER,
        content = "prompt",
        timestamp = timestamp,
    )

    private fun assistant(
        key: String = "a1",
        content: String = "answer",
        reasoning: String = "",
        streaming: Boolean = false,
        timestamp: Long = 2_000L,
    ) = ChatMessage(
        id = key,
        key = key,
        role = MessageRole.ASSISTANT,
        content = content,
        reasoningText = reasoning,
        isStreaming = streaming,
        timestamp = timestamp,
    )

    private fun tool(
        key: String,
        name: String = "terminal",
        status: ToolStatus = ToolStatus.RUNNING,
        progress: String? = null,
        timestamp: Long = 1_500L,
        content: String = "{}",
    ) = ChatMessage(
        id = key,
        key = key,
        role = MessageRole.TOOL,
        content = content,
        toolName = name,
        toolStatus = status,
        progressPreview = progress,
        timestamp = timestamp,
    )

    private fun prefs(
        reasoning: ChatItemVisibility = ChatItemVisibility.COLLAPSED,
        tool: ChatItemVisibility = ChatItemVisibility.COLLAPSED,
    ) = ChatPrefs(reasoningVisibility = reasoning, toolVisibility = tool)

    @Test
    fun `thinking only produces a thinking activity rooted at the user message`() {
        val activities =
            turnActivities(
                messages = listOf(user()),
                streamingMessage = null,
                isThinking = true,
                prefs = prefs(),
            )
        val activity = activities.single()
        assertEquals("u1", activity.key)
        assertNull(activity.anchorKey)
        assertEquals(ActivityPhase.THINKING, activity.phase)
        assertEquals(0, activity.stepCount)
    }

    @Test
    fun `a running tool anchors the strip on that tool row`() {
        val activity =
            turnActivities(
                messages = listOf(user(), tool("t1", progress = "building")),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(),
            ).single()
        assertEquals("t1", activity.anchorKey)
        assertEquals(ActivityPhase.TOOL_RUNNING, activity.phase)
        assertEquals(1, activity.stepCount)
        assertEquals(1, activity.runningCount)
        assertEquals("terminal", activity.toolName)
        assertEquals("building", activity.steps.single().progressPreview)
    }

    @Test
    fun `parallel tools report a running count`() {
        val activity =
            turnActivities(
                messages = listOf(user(), tool("t1"), tool("t2", name = "web_search")),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(),
            ).single()
        assertEquals(ActivityPhase.TOOL_RUNNING, activity.phase)
        assertEquals(2, activity.runningCount)
        assertEquals(2, activity.stepCount)
    }

    @Test
    fun `completed tool with a final assistant row becomes done`() {
        val activity =
            turnActivities(
                messages =
                    listOf(
                        user(),
                        tool("t1", status = ToolStatus.COMPLETED, timestamp = 1_500L),
                        assistant(timestamp = 2_000L),
                    ),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(),
            ).single()
        assertEquals(ActivityPhase.DONE, activity.phase)
        assertEquals(1, activity.stepCount)
        assertEquals(2_000L, activity.completedAt)
        assertEquals(1_000L, activity.turnStart)
    }

    @Test
    fun `failed tool without a final answer still produces a done failure`() {
        val activity =
            turnActivities(
                messages = listOf(user(), tool("t1", status = ToolStatus.FAILED, timestamp = 1_500L)),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(),
            ).single()
        assertEquals(ActivityPhase.DONE, activity.phase)
        assertTrue(activity.hasFailure)
        assertEquals(1, activity.stepCount)
    }

    @Test
    fun `streaming answer after a tool reports streaming answer`() {
        val activity =
            turnActivities(
                messages = listOf(user(), tool("t1", status = ToolStatus.COMPLETED, timestamp = 1_500L)),
                streamingMessage = assistant(key = "s1", content = "partial", streaming = true, timestamp = 1_800L),
                isThinking = false,
                prefs = prefs(),
            ).single()
        assertEquals(ActivityPhase.STREAMING_ANSWER, activity.phase)
        assertEquals("t1", activity.anchorKey)
    }

    @Test
    fun `reasoning only anchors on the assistant message`() {
        val activity =
            turnActivities(
                messages =
                    listOf(
                        user(),
                        assistant(key = "a1", reasoning = "thought", timestamp = 2_000L, content = ""),
                    ),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(),
            ).single()
        assertEquals("a1", activity.anchorKey)
        assertEquals("thought", activity.reasoningText)
        assertEquals(ActivityPhase.DONE, activity.phase)
    }

    @Test
    fun `plain answer produces no activity`() {
        val activities =
            turnActivities(
                messages = listOf(user(), assistant()),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(),
            )
        assertTrue(activities.isEmpty())
    }

    @Test
    fun `turn activity includes parsed file changes`() {
        val payload =
            """
            {"name":"patch","result":{"success":true,"files_modified":["src/A.kt"],"diff":"--- a/src/A.kt\n+++ b/src/A.kt\n@@ -1 +1 @@\n-old\n+new\n"}}
            """.trimIndent()
        val activity =
            turnActivities(
                messages =
                    listOf(
                        user(),
                        tool("t1", name = "patch", status = ToolStatus.COMPLETED, content = payload),
                        assistant(),
                    ),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(),
            ).single()

        val change = activity.changes.single()
        assertEquals("src/A.kt", change.path)
        assertEquals(1, change.added)
        assertEquals(1, change.removed)
    }

    @Test
    fun `turn activity coalesces repeated edits to the same path`() {
        fun payload(diff: String) =
            """
            {"name":"patch","result":{"success":true,"files_modified":["src/A.kt"],"diff":"$diff"}}
            """.trimIndent()

        val first =
            tool(
                "t1",
                name = "patch",
                status = ToolStatus.COMPLETED,
                timestamp = 1_500L,
                content = payload("--- a/src/A.kt\\n+++ b/src/A.kt\\n@@ -1 +1 @@\\n-old\\n+new\\n"),
            )
        val second =
            tool(
                "t2",
                name = "patch",
                status = ToolStatus.COMPLETED,
                timestamp = 1_600L,
                content = payload("--- a/src/A.kt\\n+++ b/src/A.kt\\n@@ -1 +1 @@\\n-old\\n+new\\n+more\\n"),
            )
        val activity =
            turnActivities(
                messages = listOf(user(), first, second, assistant()),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(),
            ).single()

        val change = activity.changes.single()
        assertEquals(2, change.editCount)
        assertEquals(2, change.added)
        assertEquals(1, change.removed)
    }

    @Test
    fun `turn activity without file mutations has no changes`() {
        val activity =
            turnActivities(
                messages = listOf(user(), tool("t1", status = ToolStatus.COMPLETED), assistant()),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(),
            ).single()

        assertTrue(activity.changes.isEmpty())
    }

    @Test
    fun `activity policy shows live line and summary for visible tools`() {
        val activity =
            turnActivities(
                messages = listOf(user(), tool("t1", status = ToolStatus.COMPLETED, timestamp = 1_500L), assistant()),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(),
            ).single()
        val p = activityPresentationFor(activity, prefs())
        assertTrue(p.showSummary)
        assertFalse(p.defaultExpanded)
        assertTrue(p.showTools)
        assertFalse(p.showReasoning)
    }

    @Test
    fun `activity policy hides completed summary when both settings are hidden`() {
        val activity =
            turnActivities(
                messages = listOf(user(), tool("t1", status = ToolStatus.COMPLETED, timestamp = 1_500L), assistant()),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(ChatItemVisibility.HIDDEN, ChatItemVisibility.HIDDEN),
            ).single()
        val p = activityPresentationFor(activity, prefs(ChatItemVisibility.HIDDEN, ChatItemVisibility.HIDDEN))
        assertFalse(p.showSummary)
        assertFalse(p.defaultExpanded)
    }

    @Test
    fun `activity policy expands by default when a section is shown`() {
        val activity =
            turnActivities(
                messages = listOf(user(), tool("t1", status = ToolStatus.COMPLETED, timestamp = 1_500L), assistant()),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(tool = ChatItemVisibility.SHOWN),
            ).single()
        val p = activityPresentationFor(activity, prefs(tool = ChatItemVisibility.SHOWN))
        assertTrue(p.showSummary)
        assertTrue(p.defaultExpanded)
    }

    @Test
    fun `timeline marker does not start a turn or become a step`() {
        val marker =
            ChatMessage(
                id = "marker",
                key = "marker",
                role = MessageRole.USER,
                content = "[IMPORTANT: Background process proc_1 finished]",
                timestamp = 1_200L,
            )
        val activities =
            turnActivities(
                messages = listOf(user(), marker, tool("t1", status = ToolStatus.COMPLETED), assistant()),
                streamingMessage = null,
                isThinking = false,
                prefs = prefs(),
            )

        val activity = activities.single()
        assertEquals("u1", activity.key)
        assertEquals(1, activity.stepCount)
    }
}
