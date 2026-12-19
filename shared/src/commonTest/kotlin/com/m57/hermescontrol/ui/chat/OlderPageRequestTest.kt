package com.m57.hermescontrol.ui.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The older-page request, key-addressed at the API boundary.
 *
 * `planOlderPage` asks for "rows before the current oldest key". The offsets below are the reader's
 * private translation to the gateway's `order=latest&offset=` shape; there is no seam overlap any more —
 * keys are checked, not positions, so a page never re-requests rows already held.
 */
class OlderPageRequestTest {
    private fun plan(
        hasOlder: Boolean = true,
        loading: Boolean = false,
        oldestKey: String? = "m150",
        useLatestPaging: Boolean = true,
        loadedSpan: Int = 150,
        windowStartOffset: Int = 0,
        pageSize: Int = 150,
    ) = planOlderPage(
        hasOlderMessages = hasOlder,
        isLoadingOlder = loading,
        oldestKey = oldestKey,
        useLatestPaging = useLatestPaging,
        loadedSpan = loadedSpan,
        windowStartOffset = windowStartOffset,
        pageSize = pageSize,
    )

    @Test
    fun latestPagingAsksForThePageImmediatelyBeforeTheLoadedSpan() {
        val request = plan(loadedSpan = 150, pageSize = 150)!!

        assertEquals(150, request.offset, "rows before the oldest loaded key start where the span ends")
        assertEquals(150, request.limit)
        assertEquals(true, request.useLatestPaging)
    }

    @Test
    fun latestPagingKeepsSteppingForwardByTheLoadedSpan() {
        val request = plan(loadedSpan = 300, pageSize = 150)!!

        assertEquals(300, request.offset)
        assertEquals(150, request.limit)
    }

    @Test
    fun latestPagingWithNoLoadedSpanHasNoOlderEdgeToAskAfter() {
        assertNull(plan(loadedSpan = 0), "an empty span has no oldest key to page before")
    }

    @Test
    fun aMissingOldestKeyAsksForNothing() {
        assertNull(plan(oldestKey = null))
        assertNull(plan(oldestKey = null, useLatestPaging = false, windowStartOffset = 300))
    }

    @Test
    fun absolutePagingStepsBackwardsByOnePage() {
        val request =
            plan(
                useLatestPaging = false,
                windowStartOffset = 450,
                pageSize = 150,
            )!!

        assertEquals(300, request.offset)
        assertEquals(150, request.limit)
        assertEquals(false, request.useLatestPaging)
    }

    @Test
    fun theLastShortPageAsksOnlyForWhatIsLeft() {
        val request =
            plan(
                useLatestPaging = false,
                windowStartOffset = 100,
                pageSize = 150,
            )!!

        assertEquals(0, request.offset)
        assertEquals(100, request.limit, "asking for 150 below zero would be a page the gateway cannot serve")
    }

    @Test
    fun absolutePagingAtTheTopLoadsNothing() {
        assertNull(plan(useLatestPaging = false, windowStartOffset = 0))
    }

    @Test
    fun aSessionWithNoOlderMessagesLoadsNothing() {
        assertNull(plan(hasOlder = false))
    }

    @Test
    fun anInFlightLoadIsNotDuplicated() {
        assertNull(plan(loading = true))
    }

    @Test
    fun aCustomPageSizeIsHonoured() {
        val latest = plan(loadedSpan = 20, pageSize = 20)!!
        val absolute = plan(useLatestPaging = false, windowStartOffset = 60, pageSize = 20)!!

        assertEquals(20, latest.offset)
        assertEquals(20, latest.limit)
        assertEquals(40, absolute.offset)
        assertEquals(20, absolute.limit)
    }
}
