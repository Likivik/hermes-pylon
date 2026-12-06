package com.m57.hermescontrol.ui.nav

import com.m57.hermescontrol.util.HermesLog
import kotlinx.browser.window
import org.w3c.dom.events.Event

private const val TAG = "BackGesture"

/** The single owner of the one `popstate` slot the browser gives us. */
private val backSlot = BackGestureSlot()

/** A refusal installs nothing, so its disposer is this — not an anonymous empty lambda. */
private fun nothingToDispose() = Unit

/**
 * Arm the single history entry the back gesture lands on, and answer every `popstate`.
 *
 * `EventListener` is an external `JsAny` interface in Kotlin/Wasm — it has no constructor and a
 * Kotlin class cannot implement it — so this uses `onpopstate`, which takes a Kotlin function type.
 * Nothing else in the app registers a `popstate` handler; [backSlot] makes sure a second install
 * cannot silently replace the first.
 */
internal actual fun installBackGesture(handler: () -> Boolean): () -> Unit {
    if (!backSlot.claim()) {
        HermesLog.w(TAG, "back gesture already installed; refusing a second owner")
        return ::nothingToDispose
    }

    window.history.pushState(null, "", window.location.href)

    window.onpopstate = { _: Event ->
        // Re-arm only when consumed: the browser popped the sentinel, so pushing one back keeps the
        // history at two entries. Declining at the root leaves the page reachable on the next gesture.
        if (handler()) window.history.pushState(null, "", window.location.href)
    }

    return {
        window.onpopstate = null
        backSlot.release()
    }
}
