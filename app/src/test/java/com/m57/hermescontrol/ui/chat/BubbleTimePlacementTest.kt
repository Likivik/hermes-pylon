package com.m57.hermescontrol.ui.chat

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Telegram-style timestamp placement: the clock sits inline at the end of the last text line
 * when there is room for it; otherwise it takes its own line below the text.
 */
class BubbleTimePlacementTest {
    @Test
    fun fitsInlineWhenLastLineLeavesEnoughRoom() {
        assertTrue(
            shouldPlaceTimeInline(
                lastLineWidth = 100f,
                contentWidth = 300f,
                timeWidth = 60f,
                gap = 8f,
                trailingPadding = 8f,
            ),
        )
    }

    @Test
    fun goesBelowWhenLastLineIsFull() {
        assertFalse(
            shouldPlaceTimeInline(
                lastLineWidth = 300f,
                contentWidth = 300f,
                timeWidth = 60f,
                gap = 8f,
                trailingPadding = 8f,
            ),
        )
    }

    @Test
    fun exactFitCountsAsInline() {
        assertTrue(
            shouldPlaceTimeInline(
                lastLineWidth = 224f,
                contentWidth = 300f,
                timeWidth = 60f,
                gap = 8f,
                trailingPadding = 8f,
            ),
        )
    }

    @Test
    fun onePixelShortGoesBelow() {
        assertFalse(
            shouldPlaceTimeInline(
                lastLineWidth = 225f,
                contentWidth = 300f,
                timeWidth = 60f,
                gap = 8f,
                trailingPadding = 8f,
            ),
        )
    }

    @Test
    fun wrapsAShortOneLineMessageIntoTheAvailableWidth() {
        // A short single-line message leaves the bubble at text width; the inline time may expand
        // it up to maxWidth if text + gap + time still fit.
        assertTrue(
            shouldPlaceTimeInline(
                lastLineWidth = 120f,
                contentWidth = 120f,
                timeWidth = 60f,
                gap = 8f,
                trailingPadding = 8f,
                maxWidth = 300f,
            ),
        )
        assertFalse(
            shouldPlaceTimeInline(
                lastLineWidth = 120f,
                contentWidth = 120f,
                timeWidth = 60f,
                gap = 8f,
                trailingPadding = 8f,
                maxWidth = 180f,
            ),
        )
    }
}
