package com.m57.hermescontrol.data.remote

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopNetworkMonitorTest {
    @Test
    fun `pollOnce drives isConnected from the injected probe`() {
        val probeValues = ArrayDeque(listOf(true, false, false, true))
        val monitor = DesktopNetworkMonitor(probe = { probeValues.removeFirst() })
        val seen = mutableListOf<Boolean>()
        repeat(4) {
            monitor.pollOnce()
            seen += monitor.isConnected.value
        }
        assertEquals(listOf(true, false, false, true), seen)
    }
}
