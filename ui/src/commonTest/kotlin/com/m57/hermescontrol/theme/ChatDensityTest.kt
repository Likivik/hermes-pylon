package com.m57.hermescontrol.theme

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Two multipliers stack in chat: the system font scale and the per-chat scale the user chose.
 *
 * Their product is what the layout actually sees, so it is what has to be bounded. 2.0 is the largest
 * effective scale the app promises — the top of Android's own range, and the point at which the
 * landing screen was verified not to clip.
 */
class ChatDensityTest {
    private fun scale(
        system: Float,
        chat: Float,
    ): Float = effectiveChatDensity(systemDensity = 1f, systemFontScale = system, chatFontScale = chat).fontScale

    @Test
    fun the_two_multipliers_cannot_exceed_the_promise() {
        assertEquals(
            2.0f,
            scale(system = 2f, chat = 1.5f),
            "system 2.0 x chat 1.5 is 3.0, which no phone row survives",
        )
    }

    @Test
    fun a_combination_under_the_promise_is_untouched() {
        assertEquals(1.5f, scale(system = 1f, chat = 1.5f))
        assertEquals(1.15f, scale(system = 1f, chat = 1.15f))
        assertEquals(1.6f, scale(system = 1.6f, chat = 1f))
    }

    @Test
    fun the_density_is_passed_through() {
        val d = effectiveChatDensity(systemDensity = 2.75f, systemFontScale = 1f, chatFontScale = 1f)
        assertEquals(2.75f, d.density)
        assertEquals(1f, d.fontScale)
    }

    @Test
    fun the_scale_never_goes_below_its_natural_value() {
        // Clamping is a ceiling, not a floor: a user who shrinks chat text still gets it.
        assertEquals(0.85f, scale(system = 1f, chat = 0.85f))
    }
}
