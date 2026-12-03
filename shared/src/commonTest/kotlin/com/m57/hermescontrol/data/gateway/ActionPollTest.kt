package com.m57.hermescontrol.data.gateway

import com.m57.hermescontrol.data.model.ActionStatusResponse
import com.m57.hermescontrol.data.remote.GatewayResponse
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ActionPollTest {
    private val running = ActionStatusResponse(running = true, exit_code = null, lines = listOf("a"))
    private val done = ActionStatusResponse(running = false, exit_code = 0, lines = listOf("b"))

    @Test
    fun every_read_is_reported_to_the_caller() =
        runTest {
            val reads = mutableListOf<ActionStatusResponse>()
            val queue = ArrayDeque(listOf(running, running, done))

            val poll =
                pollActionUntilStopped(
                    read = { GatewayResponse.success(queue.removeFirst()) },
                    delay = { },
                    pollIntervalMs = 10,
                    timeoutMs = 100,
                    onTick = { reads += it },
                )

            assertTrue(poll is ActionPoll.Stopped)
            assertEquals(3, reads.size, "the UI must see each tail, not only the last one")
        }

    @Test
    fun a_failed_read_stops_the_wait() =
        runTest {
            val poll =
                pollActionUntilStopped(
                    read = { GatewayResponse.error(503, "engine busy") },
                    delay = { },
                    pollIntervalMs = 10,
                    timeoutMs = 100,
                )

            assertEquals(ActionPoll.Failed(503, "engine busy"), poll)
        }

    @Test
    fun a_superseded_waiter_does_not_read_again() =
        runTest {
            var reads = 0

            val poll =
                pollActionUntilStopped(
                    read = {
                        reads += 1
                        GatewayResponse.success(running)
                    },
                    delay = { },
                    pollIntervalMs = 10,
                    timeoutMs = 100,
                    isSuperseded = { true },
                )

            assertEquals(ActionPoll.Superseded, poll)
            assertEquals(0, reads)
        }

    @Test
    fun the_budget_is_bounded() =
        runTest {
            var reads = 0

            val poll =
                pollActionUntilStopped(
                    read = {
                        reads += 1
                        GatewayResponse.success(running)
                    },
                    delay = { },
                    pollIntervalMs = 10,
                    timeoutMs = 30,
                )

            assertEquals(ActionPoll.TimedOut, poll)
            assertEquals(3, reads, "timeout / interval, no extra read")
        }
}
