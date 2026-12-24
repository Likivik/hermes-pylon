package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.config.ComposerSendMode
import kotlin.test.Test
import kotlin.test.assertEquals

class ComposerEnterKeyPolicyTest {
    private fun resolve(
        text: String = "hello",
        mode: ComposerSendMode = ComposerSendMode.ENTER_SENDS,
        shift: Boolean = false,
        ctrl: Boolean = false,
        meta: Boolean = false,
        alt: Boolean = false,
        composing: Boolean = false,
    ) = ComposerEnterKeyPolicy.resolve(text, mode, shift, ctrl, meta, alt, composing)

    @Test
    fun enter_mode_enter_sends() {
        assertEquals(ComposerEnterAction.SEND, resolve())
    }

    @Test
    fun enter_mode_shift_enter_passes_through_for_newline() {
        assertEquals(ComposerEnterAction.PASS_THROUGH, resolve(shift = true))
    }

    @Test
    fun shift_mode_shift_enter_sends() {
        assertEquals(
            ComposerEnterAction.SEND,
            resolve(mode = ComposerSendMode.SHIFT_ENTER_SENDS, shift = true),
        )
    }

    @Test
    fun shift_mode_enter_passes_through_for_newline() {
        assertEquals(
            ComposerEnterAction.PASS_THROUGH,
            resolve(mode = ComposerSendMode.SHIFT_ENTER_SENDS),
        )
    }

    @Test
    fun blank_or_whitespace_send_chord_is_consumed_without_action() {
        assertEquals(ComposerEnterAction.CONSUME, resolve(text = ""))
        assertEquals(ComposerEnterAction.CONSUME, resolve(text = "   \n  "))
        assertEquals(
            ComposerEnterAction.CONSUME,
            resolve(text = " ", mode = ComposerSendMode.SHIFT_ENTER_SENDS, shift = true),
        )
    }

    @Test
    fun explicit_newline_chords_work_even_when_blank() {
        assertEquals(ComposerEnterAction.PASS_THROUGH, resolve(text = "", shift = true))
        assertEquals(
            ComposerEnterAction.PASS_THROUGH,
            resolve(text = "", mode = ComposerSendMode.SHIFT_ENTER_SENDS),
        )
    }

    @Test
    fun ctrl_meta_alt_combos_pass_through_untouched() {
        assertEquals(ComposerEnterAction.PASS_THROUGH, resolve(ctrl = true))
        assertEquals(ComposerEnterAction.PASS_THROUGH, resolve(meta = true))
        assertEquals(ComposerEnterAction.PASS_THROUGH, resolve(alt = true))
        assertEquals(
            ComposerEnterAction.PASS_THROUGH,
            resolve(mode = ComposerSendMode.SHIFT_ENTER_SENDS, shift = true, ctrl = true),
        )
    }

    @Test
    fun composing_ime_never_triggers_send_or_consume() {
        assertEquals(ComposerEnterAction.PASS_THROUGH, resolve(composing = true))
        assertEquals(
            ComposerEnterAction.PASS_THROUGH,
            resolve(text = "", composing = true),
        )
    }
}
