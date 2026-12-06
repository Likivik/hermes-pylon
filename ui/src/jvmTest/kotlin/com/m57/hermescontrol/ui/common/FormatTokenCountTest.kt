package com.m57.hermescontrol.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class FormatTokenCountTest {
    @Test
    fun compact_uses_one_decimal_and_an_upper_suffix() {
        assertEquals("1.2K", formatTokenCount(1_234))
    }

    @Test
    fun a_billion_is_billions_not_thousands() {
        assertEquals("2.0B", formatTokenCount(2_000_000_000))
    }

    @Test
    fun exact_keeps_every_digit() {
        assertEquals("1234", formatTokenCount(1_234, compact = false))
    }
}
