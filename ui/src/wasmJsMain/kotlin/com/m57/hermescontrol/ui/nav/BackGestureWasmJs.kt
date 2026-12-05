package com.m57.hermescontrol.ui.nav

import kotlinx.browser.window
import org.w3c.dom.events.Event

/**
 * Arm the single history entry the back gesture lands on, and answer every `popstate`.
 *
 * `EventListener` is an external `JsAny` interface in Kotlin/Wasm — it has no constructor and a
 * Kotlin class cannot implement it — so this uses `onpopstate`, which takes a Kotlin function type.
 * Nothing else in the app registers a `popstate` handler, so replacing it is safe; the disposer puts
 * it back to null.
 */
internal actual fun installBackGesture(handler: () -> Boolean): () -> Unit {
    window.history.pushState(null, "", window.location.href)

    window.onpopstate = { _: Event ->
        // Re-arm only when consumed: the browser popped the sentinel, so pushing one back keeps the
        // history at two entries. Declining at the root leaves the page reachable on the next gesture.
        if (handler()) window.history.pushState(null, "", window.location.href)
    }

    return { window.onpopstate = null }
}
