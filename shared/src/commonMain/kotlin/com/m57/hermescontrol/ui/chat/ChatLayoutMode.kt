package com.m57.hermescontrol.ui.chat

/**
 * How the chat shell presents the session list.
 *
 * [RAIL] sits beside the transcript; [DRAWER] hides behind an edge and is opened on demand.
 */
enum class ChatLayoutMode {
    RAIL,
    DRAWER,
}

/**
 * Width at which the rail is always worth its 300-odd dp, finger or mouse.
 * Below it, a rail only pays for itself when the pointer can aim at it.
 */
private const val RAIL_ALWAYS_DP = 840

/** Width at which a precise pointer makes the rail worthwhile — a tablet in landscape, a small window. */
private const val RAIL_WITH_POINTER_DP = 600

/**
 * One decision, one place: the screen asks which mode it is in, and never reads width itself.
 *
 * A finger on a 800 dp tablet gets the drawer — the rail would be a strip of 12 dp targets — while the
 * same width with a mouse gets the rail. An unknown width (0, the value before the first layout pass)
 * is treated as the narrow case, so the first frame does not flash a rail that is about to disappear.
 */
fun chatLayoutMode(
    widthDp: Int,
    hasFinePointer: Boolean,
): ChatLayoutMode =
    when {
        widthDp <= 0 -> ChatLayoutMode.DRAWER
        widthDp >= RAIL_ALWAYS_DP -> ChatLayoutMode.RAIL
        widthDp >= RAIL_WITH_POINTER_DP && hasFinePointer -> ChatLayoutMode.RAIL
        else -> ChatLayoutMode.DRAWER
    }
