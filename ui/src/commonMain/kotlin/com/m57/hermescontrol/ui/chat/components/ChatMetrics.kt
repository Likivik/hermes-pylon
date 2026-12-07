package com.m57.hermescontrol.ui.chat.components

import androidx.compose.ui.unit.dp

/**
 * The chat screen's geometry, in one place.
 *
 * Why one file: the bubble, the composer and the list are one visual object, and their numbers were
 * spread across three files with no owner. A padding changed in one and not the other is exactly the
 * kind of "something looks off" this fixes.
 *
 * Provenance is marked per constant, because two different things are written down here:
 *   - **copied** — observable in Telegram and verifiable against it;
 *   - **decided** — a judgement about this app. Telegram publishes no tokens, its public Android
 *     repository ships no layout resources, and its drawing code is stripped, so these numbers cannot
 *     be cited. They are chosen, and the screenshot is the judge.
 *
 * Sizes that are not chat geometry (icon sizes, shadows, elevations) stay with the component that draws
 * them: this file owns layout, not decoration.
 */
object ChatMetrics {
    /**
     * Inside a bubble, horizontal padding.
     *
     * **Decided.** Sits between the old 8 and Material 3's container padding of 16: text should not touch
     * the edge, and the bubble should not look padded like a form field.
     */
    val BUBBLE_PADDING_H = 12.dp

    /**
     * Inside a bubble, vertical padding.
     *
     * **Decided.** The old 4 made the first and last line crowd the rounded corner.
     */
    val BUBBLE_PADDING_V = 8.dp

    /**
     * Bubble corner radius.
     *
     * **Copied.** Telegram's message-corner slider defaults to 17 on Android, measured on a device
     * against app 12.10.6. Deliberately off the 4 dp grid — this is the one file allowed to hold such a
     * value, and `scripts/check_dp_grid.py` says so with this reason.
     */
    val BUBBLE_RADIUS = 17.dp

    /**
     * The small corner that gives a bubble a side.
     *
     * **Decided, unchanged.** 4 dp already reads as a tail rather than a rounded corner.
     */
    val BUBBLE_TAIL_RADIUS = 4.dp

    /**
     * Gap between a bubble's text and an inline attachment.
     *
     * **Decided.** Replaces a bare 6 dp spacer so the bubble's vertical rhythm is one number, not three.
     */
    val ATTACHMENT_GAP = 8.dp

    /** Horizontal padding inside the composer's text field. **Decided.** */
    val FIELD_PADDING_H = 12.dp

    /**
     * The composer field's height before text grows it.
     *
     * **Decided.** 42 was below a comfortable touch row; 56 is Material 3's field and looks like a form.
     * 48 is the middle and matches a chat composer.
     */
    val FIELD_MIN_HEIGHT = 48.dp

    /** The composer field never grows past four lines. **Decided, unchanged.** */
    val FIELD_MAX_HEIGHT = 120.dp

    /** The field's corner radius. **Decided, unchanged.** */
    val FIELD_RADIUS = 18.dp

    /** Horizontal inset of the message list from the screen edge. **Decided, unchanged.** */
    val LIST_EDGE_PADDING = 12.dp

    /** Vertical breathing room above and below the timeline content. **Decided, unchanged.** */
    val LIST_VERTICAL_CONTENT_PADDING = 8.dp
}
