package com.m57.hermescontrol.ui

import com.m57.hermescontrol.data.ws.HermesWsClient
import kotlin.js.ExperimentalWasmJsInterop

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("() => document.visibilityState")
private external fun jsVisibilityState(): String

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("(callback) => { document.addEventListener('visibilitychange', callback); }")
private external fun jsRegisterVisibilityChange(callback: () -> Unit)

/**
 * Only a visible tab is foreground; every other document state (`hidden`,
 * `prerender`) must let the socket enter its background-idle path.
 */
fun isForeground(visibilityState: String): Boolean = visibilityState == "visible"

/**
 * Browser foreground bridge for the WS client.
 *
 * Reports the current visibility at install time and again on every
 * `visibilitychange`, so a hidden tab releases its idle socket and a
 * returning tab tells the existing reconnect logic to run again.
 */
object BrowserVisibility {
    private var installed = false

    fun install(onChange: (Boolean) -> Unit = { HermesWsClient.setAppForeground(it) }) {
        if (installed) return
        installed = true
        val report: () -> Unit = { onChange(isForeground(jsVisibilityState())) }
        jsRegisterVisibilityChange(report)
        report()
    }
}
