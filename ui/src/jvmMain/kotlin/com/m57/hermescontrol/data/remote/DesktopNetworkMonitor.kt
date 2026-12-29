package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.util.VisibleForTesting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.NetworkInterface

/**
 * Desktop [NetworkMonitor]: reachability from polling the host's network
 * interfaces.
 *
 * Advisory only, like the Android and browser monitors: the socket's own
 * failure callback still owns real delivery failures. No probe traffic is
 * generated — the check only asks the OS whether any physical, up,
 * non-loopback interface exists.
 */
class DesktopNetworkMonitor(
    private val probe: () -> Boolean = ::anyInterfaceUp,
    scope: CoroutineScope? = null,
) : NetworkMonitor {
    private val _isConnected = MutableStateFlow(true)

    override val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    init {
        scope?.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                pollOnce()
            }
        }
    }

    @VisibleForTesting
    fun pollOnce() {
        _isConnected.value = probe()
    }

    companion object {
        private const val POLL_INTERVAL_MS = 5_000L
    }
}

private fun anyInterfaceUp(): Boolean =
    // inventory: intentional-ignore — interface enumeration can fail on restricted hosts;
    // the probe is advisory, so a failure keeps the optimistic "online" default.
    runCatching {
        NetworkInterface.getNetworkInterfaces()
            ?.toList()
            .orEmpty()
            .any { it.isUp && !it.isLoopback && !it.isVirtual }
    }.getOrDefault(true)
