package com.m57.hermescontrol.ui.chat

import kotlin.test.assertEquals

/**
 * Builders and invariants shared by the paging tests.
 *
 * Ids are numeric on purpose (`m17`): contiguity is then checkable, and a gap from a bad merge shows
 * up as `17 -> 19` instead of hiding behind opaque strings.
 */
fun msg(
    id: String,
    role: MessageRole = MessageRole.USER,
    content: String = "content-$id",
): ChatMessage = ChatMessage(id = id, role = role, content = content)

/** A contiguous run of [count] messages starting at [startAt], oldest first. */
fun window(
    startAt: Int,
    count: Int,
): List<ChatMessage> = (startAt until startAt + count).map { msg("m$it") }

/** The ids of [state], newest-last. */
fun idsOf(state: TranscriptState): List<String> = state.messages.map { it.id }

/**
 * The transcript holds one ordered, gap-free run of ids.
 *
 * A duplicate means the merge failed to drop an overlap; a gap means a page landed next to the wrong
 * neighbour — the Room's symptom.
 */
fun assertContiguous(
    ids: List<String>,
    because: String = "",
) {
    assertEquals(ids.distinct(), ids, "duplicate ids $because: $ids")
    val numbers = ids.map { it.removePrefix("m").toInt() }
    numbers.zipWithNext().forEach { (left, right) ->
        assertEquals(left + 1, right, "gap in the transcript $because: $ids")
    }
}

/** Convenience: contiguity of whatever the state currently holds. */
fun assertContiguous(
    state: TranscriptState,
    because: String = "",
) = assertContiguous(idsOf(state), because)

/**
 * The paging flag's one rule, asserted at the call site instead of restated per test:
 * older rows exist iff the server holds more than the transcript already shows.
 */
fun assertHasOlderIs(
    expected: Boolean,
    state: TranscriptState,
    because: String = "",
) {
    assertEquals(expected, state.hasOlderMessages, "hasOlderMessages $because")
}
