package com.m57.hermescontrol.ui.chat

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The shell has one decision to make about the session list: does it sit beside the transcript, or
 * behind a drawer? It used to have none — the rail was always drawn — which is why a phone got a
 * rail it could not dismiss and a wide window got one that could not grow.
 */
class ChatLayoutModeTest {
    @Test
    fun a_phone_gets_a_drawer() {
        assertEquals(ChatLayoutMode.DRAWER, chatLayoutMode(widthDp = 411, hasFinePointer = false))
    }

    @Test
    fun a_wide_window_gets_the_rail() {
        assertEquals(ChatLayoutMode.RAIL, chatLayoutMode(widthDp = 1280, hasFinePointer = true))
    }

    @Test
    fun the_breakpoint_belongs_to_the_rail() {
        assertEquals(ChatLayoutMode.RAIL, chatLayoutMode(widthDp = 840, hasFinePointer = false))
        assertEquals(ChatLayoutMode.DRAWER, chatLayoutMode(widthDp = 839, hasFinePointer = false))
    }

    /**
     * A tablet in portrait is wide enough for a rail only if a precise pointer says the user can aim
     * at it; with a finger, the same width is a drawer with a big touch target.
     */
    @Test
    fun width_alone_is_not_enough_with_a_finger() {
        assertEquals(ChatLayoutMode.DRAWER, chatLayoutMode(widthDp = 800, hasFinePointer = false))
        assertEquals(ChatLayoutMode.RAIL, chatLayoutMode(widthDp = 800, hasFinePointer = true))
    }

    @Test
    fun unknown_width_falls_back_to_the_drawer() {
        assertEquals(ChatLayoutMode.DRAWER, chatLayoutMode(widthDp = 0, hasFinePointer = true))
    }
}
