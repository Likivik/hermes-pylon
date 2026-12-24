package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.config.ComposerSendMode

enum class ComposerEnterAction { PASS_THROUGH, SEND, CONSUME }

/**
 * Decides what an Enter key press does in the composer. Only Enter and Shift+Enter are
 * inspected; every other modifier combination passes through to the text field untouched.
 */
object ComposerEnterKeyPolicy {
    fun resolve(
        text: String,
        mode: ComposerSendMode,
        shift: Boolean,
        ctrl: Boolean,
        meta: Boolean,
        alt: Boolean,
        composing: Boolean,
    ): ComposerEnterAction {
        if (composing || ctrl || meta || alt) return ComposerEnterAction.PASS_THROUGH
        val sends =
            when (mode) {
                ComposerSendMode.ENTER_SENDS -> !shift
                ComposerSendMode.SHIFT_ENTER_SENDS -> shift
            }
        if (!sends) return ComposerEnterAction.PASS_THROUGH
        return if (text.isNotBlank()) ComposerEnterAction.SEND else ComposerEnterAction.CONSUME
    }
}
