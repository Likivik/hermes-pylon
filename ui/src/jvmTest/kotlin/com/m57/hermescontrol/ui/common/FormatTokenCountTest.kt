package com.m57.hermescontrol.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class FormatTokenCountTest {
    @Test
    fun compact_uses_one_decimal_and_an_upper_suffix() {
        assertEquals("1.2K", formatTokenCount(1_234))
        assertEquals("1.5K", formatTokenCount(1_500))
        assertEquals("1.2M", formatTokenCount(1_234_567))
    }

    @Test
    fun a_billion_is_billions_not_thousands() {
        assertEquals("2B", formatTokenCount(2_000_000_000))
    }

    @Test
    fun a_whole_value_keeps_no_decimal() {
        // 272_000 is a 272k context window: "272.0K" claims precision the number does not have.
        assertEquals("272K", formatTokenCount(272_000))
        assertEquals("1M", formatTokenCount(1_000_000))
        assertEquals("3T", formatTokenCount(3_000_000_000_000))
    }

    @Test
    fun fractions_keep_one_decimal() {
        assertEquals("2.5B", formatTokenCount(2_450_000_000))
    }

    @Test
    fun values_under_a_thousand_are_verbatim() {
        assertEquals("999", formatTokenCount(999))
        assertEquals("0", formatTokenCount(0))
    }

    @Test
    fun exact_keeps_every_digit() {
        assertEquals("1234", formatTokenCount(1_234, compact = false))
        assertEquals("272000", formatTokenCount(272_000, compact = false))
    }
}
