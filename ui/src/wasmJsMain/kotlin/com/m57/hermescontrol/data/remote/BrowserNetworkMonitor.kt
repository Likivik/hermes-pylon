package com.m57.hermescontrol.data.remote

import kotlin.js.ExperimentalWasmJsInterop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun(
    "() => (typeof navigator !== 'undefined' && typeof navigator.onLine === 'boolean') ? navigator.onLine : true",
)
private external fun jsNavigatorOnLine(): Boolean

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun(
    """(onOnline, onOffline) => {
        window.addEventListener('online', () => onOnline());
        window.addEventListener('offline', () => onOffline());
    }""",
)
private external fun jsRegisterNetworkListeners(
    onOnline: () -> Unit,
    onOffline: () -> Unit,
)

/**
 * Browser [NetworkMonitor]: reachability from `navigator.onLine` plus the
 * window's `online`/`offline` events.
 *
 * Advisory only, like the Android monitor: the socket's own failure callback
 * still owns real delivery failures.
 */
object BrowserNetworkMonitor : NetworkMonitor {
    private val _isConnected = MutableStateFlow(jsNavigatorOnLine())

    override val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    init {
        jsRegisterNetworkListeners(
            onOnline = { _isConnected.value = true },
            onOffline = { _isConnected.value = false },
        )
    }
}
