package com.m57.hermescontrol.data.config

import kotlin.test.Test
import kotlin.test.assertEquals

class ChatPrefsTest {
    @Test
    fun font_scale_snaps_to_the_nearest_stop() {
        assertEquals(0.85f, ChatPrefs(fontScale = 0.9f).normalized().fontScale)
        assertEquals(1.5f, ChatPrefs(fontScale = 1.44f).normalized().fontScale)
        assertEquals(1.0f, ChatPrefs(fontScale = Float.NaN).normalized().fontScale)
    }

    @Test
    fun typing_delay_is_clamped_to_the_slider_range() {
        assertEquals(ChatPrefs.MAX_DELAY_MS, ChatPrefs(typingDelayMs = 500).normalized().typingDelayMs)
        assertEquals(ChatPrefs.MIN_DELAY_MS, ChatPrefs(typingDelayMs = 1).normalized().typingDelayMs)
        assertEquals(30, ChatPrefs(typingDelayMs = 30).normalized().typingDelayMs)
    }

    @Test
    fun defaults_match_the_stored_defaults() {
        assertEquals(
            ChatPrefs(fontScale = 1.0f, typingEffectEnabled = true, typingDelayMs = 30),
            ChatPrefs().normalized(),
        )
    }
}
