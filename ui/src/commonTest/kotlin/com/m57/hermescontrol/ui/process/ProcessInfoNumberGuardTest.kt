package com.m57.hermescontrol.ui.process

import com.m57.hermescontrol.data.model.ProcessInfo
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Number-boundary guard for the untyped `process.list` result edge
 * (PR2 of docs/plans/2026-12-28-ws-number-boundary.md).
 *
 * The RPC result bridge arrives as a Map whose whole numbers are Doubles; the process parser
 * must keep those integral values intact.
 */
class ProcessInfoNumberGuardTest {
    @Test
    fun `fromMap reads integral doubles back as ints`() {
        val raw =
            mapOf(
                "session_id" to "s-1",
                "command" to "sleep 1",
                "pid" to 4242.0,
                "uptime_seconds" to 7.0,
                "exit_code" to 0.0,
                "status" to "exited",
                "session_scoped" to true,
            )

        val info = ProcessInfo.fromMap(raw)

        assertEquals(4242, info?.pid)
        assertEquals(7, info?.uptimeSeconds)
        assertEquals(0, info?.exitCode)
        assertEquals(true, info?.sessionScoped)
    }
}
