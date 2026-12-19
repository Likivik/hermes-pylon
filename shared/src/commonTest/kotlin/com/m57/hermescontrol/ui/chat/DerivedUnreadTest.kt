package com.m57.hermescontrol.ui.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Unread derived from the last-seen key (D5).
 *
 * The badge used to be a count delta accumulated in `ChatScrollController.onTailChanged`, so loading an
 * older page (150 prepended rows) inflated it as if 150 unread messages had arrived. These cases pin the
 * derived rule: `badge = |{messages after lastSeenKey}|`, recomputed from state, never tallied.
 */
class DerivedUnreadTest {
    private fun msg(
        id: String,
        key: String = id,
        provisional: Boolean = false,
    ) = ChatMessage(id = id, key = key, provisional = provisional, role = MessageRole.USER, content = id)

    private fun window(
        startAt: Int,
        count: Int,
    ): List<ChatMessage> = (startAt until startAt + count).map { msg("m$it") }

    @Test
    fun anOlderPrependLeavesTheBadgeUnchanged() {
        // Regression for the FAB bug: at the bottom with m150..m299 seen, prepending m0..m149 must not
        // turn the badge into 150 unread rows.
        val seenTail = TranscriptState(messages = window(150, 150), lastSeenKey = "m299")
        assertEquals(0, seenTail.unreadCount)

        val afterPrepend =
            TranscriptReducer.reduce(
                seenTail,
                TranscriptIntent.OlderLoaded(
                    sessionId = "session-a",
                    overlap = 0,
                    older = window(0, 150),
                    useLatestPaging = true,
                    returned = 150,
                    effectiveOffset = 150,
                    limit = 150,
                    hasOlder = true,
                ),
            )

        assertEquals("m299", afterPrepend.lastSeenKey)
        assertEquals(0, afterPrepend.unreadCount, "older rows sit behind lastSeenKey by construction")
        assertEquals(300, afterPrepend.messages.size)
    }

    @Test
    fun aStreamedReplyCountsOnceAtItsKey() {
        val state = TranscriptState(messages = window(0, 3), lastSeenKey = "m2")

        val withReply =
            state.copy(
                messages =
                    state.messages +
                        ChatMessage(
                            id = "stream-1",
                            key = "ws-session-a-abc",
                            provisional = true,
                            role = MessageRole.ASSISTANT,
                            content = "the reply",
                        ),
            )
        assertEquals(1, withReply.unreadCount)

        // A later render or provisional re-delivery carries the same key: still one message.
        val redelivered =
            withReply.copy(
                messages = withReply.messages.dropLast(1) + withReply.messages.last().copy(content = "the reply!"),
            )
        assertEquals(1, redelivered.unreadCount, "a keyed row is one message however often it is written")
    }

    @Test
    fun twoNewMessagesCountAsTwo() {
        val state = TranscriptState(messages = window(0, 3), lastSeenKey = "m2")
        val grown = state.copy(messages = state.messages + msg("m3") + msg("m4"))

        assertEquals(2, grown.unreadCount)
    }

    @Test
    fun theBadgeClearsWhenTheReaderReachesTheBottom() {
        val state = TranscriptState(messages = window(0, 5), lastSeenKey = "m2")
        assertEquals(2, state.unreadCount)

        val seen = TranscriptReducer.reduce(state, TranscriptIntent.MarkedSeen("m4"))

        assertEquals("m4", seen.lastSeenKey)
        assertEquals(0, seen.unreadCount)
    }

    @Test
    fun anUnseenTranscriptWithNoAnchorShowsNoBadge() {
        assertEquals(0, deriveUnreadCount(window(0, 10), lastSeenKey = null))
    }

    @Test
    fun anAnchorThatIsNoLongerLoadedShowsNoBadge() {
        assertEquals(0, deriveUnreadCount(window(0, 10), lastSeenKey = "gone"))
    }

    @Test
    fun theBadgeLabelCapsAtNinetyNinePlus() {
        assertNull(unreadBadgeLabel(0), "no unread means no badge")
        assertNull(unreadBadgeLabel(-3))
        assertEquals("1", unreadBadgeLabel(1))
        assertEquals("99", unreadBadgeLabel(99))
        assertEquals("99+", unreadBadgeLabel(100))
        assertEquals("99+", unreadBadgeLabel(1_000))
        assertEquals(99, UNREAD_BADGE_CAP)
    }

    @Test
    fun aHundredUnreadMessagesCapTheBadgeLabel() {
        val state = TranscriptState(messages = window(0, 101), lastSeenKey = "m0")

        assertEquals(100, state.unreadCount)
        assertEquals("99+", unreadBadgeLabel(state.unreadCount))
    }

    @Test
    fun reanchoringKeepsTheSeenPositionWhenTheKeyIsSuperseded() {
        val old = listOf(msg("cache-0", key = "cache-0"), msg("cache-1", key = "cache-1"))
        val new = listOf(msg("uid-0", key = "uid-0"), msg("uid-1", key = "uid-1"))

        assertEquals("uid-1", reanchorLastSeenKey(old, new, lastSeenKey = "cache-1"))
    }

    @Test
    fun reanchoringKeepsALiteralKeyWhenItSurvives() {
        val old = listOf(msg("a"), msg("b"))
        val new = listOf(msg("a"), msg("b"), msg("c"))

        assertEquals("b", reanchorLastSeenKey(old, new, lastSeenKey = "b"))
    }

    @Test
    fun reanchoringLeavesANullAnchorAlone() {
        assertNull(reanchorLastSeenKey(listOf(msg("a")), listOf(msg("b")), lastSeenKey = null))
    }

    @Test
    fun aCacheRowSupersededByTheAuthoritativeReadKeepsUnreadDerivedAtTheSamePosition() {
        // The cache painted [c0, c1] and the reader had seen both (it was at the bottom). The
        // authoritative read replaces them with [uid-0, uid-1] plus one new row.
        val before =
            TranscriptState(
                messages =
                    listOf(
                        msg("c0", key = "cache-0", provisional = true),
                        msg("c1", key = "cache-1", provisional = true),
                    ),
                lastSeenKey = "cache-1",
            )
        val after =
            TranscriptReducer.reduce(
                before,
                TranscriptIntent.HistoryLoaded(
                    sessionId = "session-a",
                    authoritative =
                        listOf(
                            msg("u0", key = "uid-0"),
                            msg("u1", key = "uid-1"),
                            msg("u2", key = "uid-2"),
                        ),
                    baselineIds = emptySet(),
                    cachedIds = emptySet(),
                    hasResumeHistory = false,
                    useLatestPaging = true,
                    returned = 3,
                    offset = 0,
                    pageSize = 150,
                ),
            )

        assertEquals("uid-1", after.lastSeenKey, "the seen position follows the replacement row")
        assertEquals(1, after.unreadCount, "only the row that arrived after the seen position is unread")
    }
}
