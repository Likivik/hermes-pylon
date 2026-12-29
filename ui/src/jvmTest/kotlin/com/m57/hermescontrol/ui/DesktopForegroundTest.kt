package com.m57.hermescontrol.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopForegroundTest {
    @Test
    fun focused_and_not_minimized_is_foreground() {
        assertTrue(foregroundFor(isFocused = true, isMinimized = false))
    }

    @Test
    fun unfocused_window_is_background() {
        assertFalse(foregroundFor(isFocused = false, isMinimized = false))
    }

    @Test
    fun minimized_window_is_background_even_when_focused() {
        assertFalse(foregroundFor(isFocused = true, isMinimized = true))
    }

    @Test
    fun minimized_and_unfocused_window_is_background() {
        assertFalse(foregroundFor(isFocused = false, isMinimized = true))
    }
}
