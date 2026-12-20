package com.m57.hermescontrol.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class FormatDurationTest {
    @Test
    fun `seconds below a minute render with a single unit`() {
        assertEquals("0s", formatDuration(0))
        assertEquals("42s", formatDuration(42_000))
    }

    @Test
    fun `minutes keep two digit seconds`() {
        assertEquals("1m 05s", formatDuration(65_000))
        assertEquals("2m 00s", formatDuration(120_000))
    }
}
