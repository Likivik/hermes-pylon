package com.m57.hermescontrol.ui.nav

/**
 * Ownership of the platform's single back-gesture hook.
 *
 * The web has one `popstate` slot. Two installers would silently replace each other and the first
 * screen would lose its back gesture with no error anywhere. Claiming makes that impossible: the
 * second install is refused, and its disposer is a no-op.
 *
 * Not thread-safe on purpose: install and dispose both happen on the UI thread, in composition.
 */
internal class BackGestureSlot {
    private var claimed = false

    fun claim(): Boolean {
        if (claimed) return false
        claimed = true
        return true
    }

    fun release() {
        claimed = false
    }
}
