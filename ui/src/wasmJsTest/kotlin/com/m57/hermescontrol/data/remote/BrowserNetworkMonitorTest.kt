package com.m57.hermescontrol.data.remote

import kotlin.js.ExperimentalWasmJsInterop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("() => navigator.onLine")
private external fun browserOnLine(): Boolean

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("(type) => { window.dispatchEvent(new Event(type)); }")
private external fun dispatchWindowEvent(type: String)

class BrowserNetworkMonitorTest {
    @Test
    fun `initial value mirrors navigator onLine`() {
        assertEquals(browserOnLine(), BrowserNetworkMonitor.isConnected.value)
    }

    @Test
    fun `offline event flips isConnected to false`() {
        dispatchWindowEvent("offline")
        assertFalse(BrowserNetworkMonitor.isConnected.value)
    }

    @Test
    fun `online event flips isConnected back to true`() {
        dispatchWindowEvent("offline")
        assertFalse(BrowserNetworkMonitor.isConnected.value)
        dispatchWindowEvent("online")
        assertTrue(BrowserNetworkMonitor.isConnected.value)
    }
}
