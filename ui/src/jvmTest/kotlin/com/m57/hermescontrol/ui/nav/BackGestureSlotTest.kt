package com.m57.hermescontrol.ui.nav

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackGestureSlotTest {
    @Test
    fun the_first_claim_wins() = assertTrue(BackGestureSlot().claim())

    @Test
    fun a_second_claim_is_refused_while_held() {
        val slot = BackGestureSlot()
        slot.claim()
        assertFalse(slot.claim())
    }

    @Test
    fun releasing_lets_the_next_claim_through() {
        val slot = BackGestureSlot()
        slot.claim()
        slot.release()
        assertTrue(slot.claim())
    }

    @Test
    fun releasing_an_unclaimed_slot_is_harmless() {
        val slot = BackGestureSlot()
        slot.release()
        assertTrue(slot.claim())
    }
}
