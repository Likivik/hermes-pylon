package com.m57.hermescontrol.ui.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The paging flag as a state machine, not as three gates.
 *
 * `hasOlderMessages` used to be written wherever a load landed: the cold page, the older page, the
 * resume hydrate — and each writer decided on its own evidence. The defect was structural, so the
 * tests here are about *which* evidence wins and what happens when intents repeat or interleave,
 * not about one happy path.
 *
 * Order independence is asserted only where the intents really commute. A full refresh after an
 * older page legitimately replaces the window; `older -> refresh` must not equal `refresh -> older`,
 * and asserting that would pin a bug rather than a rule.
 */
class TranscriptPagingInvariantTest {
    private fun loaded(
        authoritative: List<ChatMessage>,
        baselineIds: Set<String> = emptySet(),
        cachedIds: Set<String> = emptySet(),
        hasResumeHistory: Boolean = false,
        useLatestPaging: Boolean = true,
        returned: Int = authoritative.size,
        offset: Int = 0,
        pageSize: Int = 150,
    ) = TranscriptIntent.HistoryLoaded(
        sessionId = "session-a",
        authoritative = authoritative,
        baselineIds = baselineIds,
        cachedIds = cachedIds,
        hasResumeHistory = hasResumeHistory,
        useLatestPaging = useLatestPaging,
        returned = returned,
        offset = offset,
        pageSize = pageSize,
    )

    private fun older(
        older: List<ChatMessage>,
        returned: Int = older.size,
        effectiveOffset: Int = 0,
        limit: Int = 150,
        useLatestPaging: Boolean = true,
    ) = TranscriptIntent.OlderLoaded(
        sessionId = "session-a",
        overlap = 0,
        older = older,
        useLatestPaging = useLatestPaging,
        returned = returned,
        effectiveOffset = effectiveOffset,
        limit = limit,
    )

    // ── Ordering: repeated and superseding intents ───────────────────────────

    @Test
    fun aRepeatedPageIsIdempotent() {
        val first = TranscriptReducer.reduce(TranscriptState(), loaded(window(150, 150)))
        val second = TranscriptReducer.reduce(first, loaded(window(150, 150)))

        assertEquals(idsOf(first), idsOf(second))
        assertEquals(first.hasOlderMessages, second.hasOlderMessages)
        assertContiguous(second)
    }

    @Test
    fun aRepeatedOlderPageIsIdempotent() {
        val base = TranscriptReducer.reduce(TranscriptState(), loaded(window(150, 150)))
        val first = TranscriptReducer.reduce(base, older(window(0, 150)))
        val second = TranscriptReducer.reduce(first, older(window(0, 150)))

        assertEquals(idsOf(first), idsOf(second), "the same older window must not be prepended twice")
        assertHasOlderIs(
            false,
            second,
            "a page that adds no row is the top of the history, however it was requested",
        )
        assertContiguous(second)
    }

    @Test
    fun aPageLandingAfterAFailureClearsTheFailure() {
        val failed =
            TranscriptReducer.reduce(
                TranscriptState(messages = window(150, 10), isLoading = true),
                TranscriptIntent.HistoryFailed(reason = "offline", nowMs = 1_000L),
            )
        val recovered = TranscriptReducer.reduce(failed, loaded(window(150, 150)))

        assertTrue(recovered.hasOlderMessages)
        assertEquals(null, recovered.staleSince)
        assertEquals(null, recovered.errorMessage)
    }

    @Test
    fun aPageLandingWhileAnOlderRequestIsInFlightDisarmsTheOlderSpinner() {
        val loading =
            TranscriptReducer.reduce(
                TranscriptReducer.reduce(TranscriptState(), loaded(window(150, 150))),
                TranscriptIntent.OlderLoadStarted,
            )
        assertTrue(loading.isLoadingOlder)

        val landed = TranscriptReducer.reduce(loading, loaded(window(150, 150)))

        assertFalse(landed.isLoadingOlder, "the refresh answered for the screen; the older spinner is stale")
        assertTrue(landed.hasOlderMessages)
    }

    @Test
    fun duplicateColdLoadsConvergeOnOneWindow() {
        val once = TranscriptReducer.reduce(TranscriptState(), loaded(window(150, 150)))
        val thrice =
            (1..3).fold(TranscriptState()) { state, _ ->
                TranscriptReducer.reduce(state, loaded(window(150, 150)))
            }

        assertEquals(idsOf(once), idsOf(thrice))
        assertContiguous(thrice)
    }

    // ── Hydrate edges: the window, the count, the placeholder ────────────────

    @Test
    fun aFullHydratedWindowKeepsPagingArmed() {
        val after = TranscriptReducer.reduce(TranscriptState(), loaded(window(150, 150), returned = 150))

        assertHasOlderIs(true, after, "a full window is the only evidence there is more")
        assertContiguous(after)
    }

    @Test
    fun aHydratedWindowBelowThePageSizeDisarmsPaging() {
        val after = TranscriptReducer.reduce(TranscriptState(), loaded(window(0, 149), returned = 149))

        assertHasOlderIs(false, after, "the gateway gave everything it had")
        assertContiguous(after)
    }

    @Test
    fun anEmptyPageKeepsAResumePlaceholderAndItsFlag() {
        val before =
            TranscriptState(
                messages = listOf(msg("resume-1")),
                hasOlderMessages = true,
                isLoading = true,
            )

        val after = TranscriptReducer.reduce(before, loaded(emptyList(), hasResumeHistory = true))

        assertEquals(listOf("resume-1"), idsOf(after))
        assertHasOlderIs(true, after, "an empty answer with a placeholder says nothing about older rows")
        assertFalse(after.isLoading)
    }

    @Test
    fun anEmptyPageWithoutAPlaceholderDisarmsPaging() {
        val after =
            TranscriptReducer.reduce(
                TranscriptState(hasOlderMessages = true),
                loaded(emptyList(), returned = 0),
            )

        assertHasOlderIs(false, after, "nothing on screen and nothing returned: there is no older page to ask for")
    }

    @Test
    fun aRefreshThatOverlapsTheHeldWindowLeavesNoDuplicateOrGap() {
        // Held: m0..m2. The refresh answers m1..m3 — one page further, overlapping twice.
        val before = TranscriptState(messages = window(0, 3))
        val after =
            TranscriptReducer.reduce(
                before,
                loaded(window(1, 3), baselineIds = setOf("m0", "m1", "m2")),
            )

        assertEquals(listOf("m1", "m2", "m3"), idsOf(after))
        assertContiguous(after, because = "after replace-by-window")
    }

    // ── Boundaries against the page size ────────────────────────────────────

    @Test
    fun oneRowBelowThePageSizeIsNotEvidenceOfMore() {
        val after = TranscriptReducer.reduce(TranscriptState(), loaded(window(0, 149), returned = 149))

        assertHasOlderIs(false, after, "N-1")
    }

    @Test
    fun exactlyOnePageArmsPaging() {
        val after = TranscriptReducer.reduce(TranscriptState(), loaded(window(0, 150), returned = 150))

        assertHasOlderIs(true, after, "N")
        assertContiguous(after)
    }

    @Test
    fun oneRowAboveThePageSizeStillAsksForExactlyOnePage() {
        val after = TranscriptReducer.reduce(TranscriptState(), loaded(window(0, 151), returned = 151))

        assertHasOlderIs(true, after, "N+1")
        assertContiguous(after)
        val request =
            planOlderLoad(
                hasOlderMessages = after.hasOlderMessages,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 150,
            )
        assertEquals(150, request?.offset, "the request steps by the page size, not by what arrived")
        assertEquals(150, request?.limit)
    }

    @Test
    fun theWindowedModeUsesTheOffsetNotThePageLength() {
        val atTop =
            TranscriptReducer.reduce(
                TranscriptState(),
                loaded(window(0, 150), useLatestPaging = false, offset = 0),
            )
        val belowTop =
            TranscriptReducer.reduce(
                TranscriptState(),
                loaded(window(50, 150), useLatestPaging = false, offset = 50),
            )

        assertHasOlderIs(false, atTop, "offset 0 in windowed mode is the oldest row")
        assertHasOlderIs(true, belowTop, "anything above offset 0 has an older side")
    }
}
