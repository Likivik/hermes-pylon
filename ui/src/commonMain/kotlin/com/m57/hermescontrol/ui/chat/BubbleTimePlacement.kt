package com.m57.hermescontrol.ui.chat

/**
 * Telegram's timestamp placement rule: the clock sits inline on the last text line when that
 * line leaves room for it (possibly widening a short one-line bubble up to [maxWidth]);
 * otherwise it gets its own line under the text.
 *
 * All measurements are in pixels.
 */
fun shouldPlaceTimeInline(
    lastLineWidth: Float,
    contentWidth: Float,
    timeWidth: Float,
    gap: Float,
    trailingPadding: Float,
    maxWidth: Float = contentWidth,
): Boolean {
    val limit = maxWidth.coerceAtLeast(contentWidth) - trailingPadding
    return lastLineWidth + gap + timeWidth <= limit
}
