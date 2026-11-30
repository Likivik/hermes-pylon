package com.m57.hermescontrol.ui.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The one merge rule, exercised from the outside.
 *
 * These cases are the ones the five old rules disagreed about, so they are the ones worth pinning: two
 * identical messages are two, a row re-read at a seam is one, an optimistic send meets its stored copy,
 * and a card that appears is a change.
 */
class TranscriptMergeTest {
    private val session = "session-a"

    private fun row(
        id: String,
        content: String = "hi",
        role: MessageRole = MessageRole.USER,
        origin: MessageOrigin = MessageOrigin.Rest(0),
        toolName: String? = null,
        toolCallId: String? = null,
        toolStatus: ToolStatus? = null,
    ) = ChatMessage(
        id = id,
        origin = origin,
        role = role,
        content = content,
        toolName = toolName,
        toolCallId = toolCallId,
        toolStatus = toolStatus,
    )

    @Test
    fun twoIdenticalMessagesStayTwo() {
        val held = listOf(row("a"))
        val incoming = listOf(row("b"))

        val merged = TranscriptMerge.join(session, held, incoming, MergePlacement.AppendNewer)

        assertEquals(listOf("a", "b"), merged.map { it.id })
    }

    @Test
    fun aRowReReadAtTheSeamIsDropped() {
        val held = listOf(row("m1", "one"), row("m2", "two"))
        val incoming = listOf(row("m0", "zero"), row("m2-rest", "two"))

        val merged =
            TranscriptMerge.join(
                sessionId = session,
                held = held,
                incoming = incoming,
                placement = MergePlacement.PrependOlder,
                overlap = 1,
            )

        assertEquals(listOf("m0", "m1", "m2-rest"), merged.map { it.id })
    }

    @Test
    fun outsideTheSeamTheSameRowIsNotJoinedByContent() {
        val held = listOf(row("m1", "one"))
        val incoming = listOf(row("m1-rest", "one"))

        val merged =
            TranscriptMerge.join(
                sessionId = session,
                held = held,
                incoming = incoming,
                placement = MergePlacement.PrependOlder,
                overlap = 0,
            )

        assertEquals(listOf("m1-rest", "m1"), merged.map { it.id })
    }

    @Test
    fun anOptimisticSendMeetsItsStoredCopy() {
        val held = listOf(row("local-1", "hello", origin = MessageOrigin.Local))
        val incoming = listOf(row("rest-1", "hello"))

        val merged = TranscriptMerge.join(session, held, incoming, MergePlacement.AppendNewer)

        assertEquals(listOf("rest-1"), merged.map { it.id })
    }

    @Test
    fun theStoredCopyKeepsTheReaderPosition() {
        val held = listOf(row("local-1", "hello", origin = MessageOrigin.Local), row("after", "later"))
        val incoming = listOf(row("rest-1", "hello"))

        val merged = TranscriptMerge.join(session, held, incoming, MergePlacement.AppendNewer)

        assertEquals(listOf("rest-1", "after"), merged.map { it.id })
    }

    @Test
    fun aRefreshKeepsWhatArrivedWhileItWasInFlight() {
        val held = listOf(row("old", "first"), row("fresh", "just now", origin = MessageOrigin.Local))
        val incoming = listOf(row("old", "first"))

        val merged =
            TranscriptMerge.join(
                sessionId = session,
                held = held,
                incoming = incoming,
                placement = MergePlacement.Replace,
                retainUnmatchedHeld = { it.id !in setOf("old") },
            )

        assertEquals(listOf("old", "fresh"), merged.map { it.id })
    }

    @Test
    fun aToolRowJoinsOnItsCallIdEvenWhenTheContentChanged() {
        val held =
            listOf(
                row(
                    "t1",
                    "running…",
                    role = MessageRole.TOOL,
                    toolName = "shell",
                    toolCallId = "call-a",
                    toolStatus = ToolStatus.RUNNING,
                ),
            )
        val incoming =
            listOf(
                row(
                    "t1-rest",
                    "done",
                    role = MessageRole.TOOL,
                    toolName = "shell",
                    toolCallId = "call-a",
                    toolStatus = ToolStatus.COMPLETED,
                ),
            )

        val merged = TranscriptMerge.join(session, held, incoming, MergePlacement.AppendNewer)

        assertEquals(listOf("t1-rest"), merged.map { it.id })
        assertEquals(ToolStatus.COMPLETED, merged.single().toolStatus)
    }

    @Test
    fun aRowThatStopsStreamingCountsAsAChange() {
        // The old comparison missed this: a finished row and a streaming one draw differently.
        val streaming = row("m1", "half a sent").copy(isStreaming = true)
        val finished = streaming.copy(isStreaming = false)

        assertFalse(sameTranscript(listOf(streaming), listOf(finished)))
    }

    @Test
    fun aSynthesisedTimestampDoesNotCountAsAChange() {
        val first = row("m1", "hi").copy(timestamp = 1L)
        val reread = row("m1", "hi").copy(timestamp = 99L)

        assertTrue(sameTranscript(listOf(first), listOf(reread)))
    }

    @Test
    fun aSyncDropsTheRowsItAskedTheServerToRepeat() {
        val held = listOf(row("m1", "one"), row("m2", "two"))
        val incoming = listOf(row("m2-rest", "two"), row("m3-rest", "three"))

        val merged =
            TranscriptMerge.join(
                sessionId = session,
                held = held,
                incoming = incoming,
                placement = MergePlacement.AppendNewer,
                overlap = 1,
            )

        assertEquals(listOf("m1", "m2-rest", "m3-rest"), merged.map { it.id })
    }

    @Test
    fun aRefreshKeepsThePositionAndTakesTheNewText() {
        val held = listOf(row("m1", "draft"), row("m2", "second"))
        val incoming = listOf(row("m1", "final"))

        val merged = TranscriptMerge.join(session, held, incoming, MergePlacement.Replace)

        assertEquals(listOf("m1", "m2"), merged.map { it.id })
        assertEquals("final", merged.first().content)
    }

    @Test
    fun aStrictRefreshDropsEveryUnmatchedRow() {
        val held = listOf(row("gone", "left behind"))
        val incoming = listOf(row("kept", "authoritative"))

        val merged =
            TranscriptMerge.join(
                sessionId = session,
                held = held,
                incoming = incoming,
                placement = MergePlacement.Replace,
                retainUnmatchedHeld = { false },
            )

        assertEquals(listOf("kept"), merged.map { it.id })
    }

    @Test
    fun aToolNameRepeatedOnBothSidesIsNotEnoughToJoin() {
        val held =
            listOf(
                row("t1", "running…", role = MessageRole.TOOL, toolName = "shell"),
                row("t2", "running…", role = MessageRole.TOOL, toolName = "shell"),
            )
        val incoming =
            listOf(
                row("t1-rest", "done", role = MessageRole.TOOL, toolName = "shell"),
                row("t2-rest", "done", role = MessageRole.TOOL, toolName = "shell"),
            )

        val merged = TranscriptMerge.join(session, held, incoming, MergePlacement.AppendNewer)

        assertEquals(4, merged.size)
    }

    @Test
    fun aCallIdDoesNotJoinRowsOfDifferentRoles() {
        val held = listOf(row("t1", "running…", role = MessageRole.TOOL, toolName = "shell", toolCallId = "call-a"))
        val incoming = listOf(row("u1", "say hi", role = MessageRole.USER, toolCallId = "call-a"))

        val merged = TranscriptMerge.join(session, held, incoming, MergePlacement.AppendNewer)

        assertEquals(listOf("t1", "u1"), merged.map { it.id })
    }

    @Test
    fun reasoningTextCountsAsAChange() {
        val plain = row("m1", "answer")
        val withReasoning = plain.copy(reasoningText = "because")

        assertFalse(sameTranscript(listOf(plain), listOf(withReasoning)))
    }

    @Test
    fun anEmptyIncomingKeepsWhatIsHeld() {
        val held = listOf(row("m1", "one"))

        assertEquals(held, TranscriptMerge.join(session, held, emptyList(), MergePlacement.AppendNewer))
    }
}
