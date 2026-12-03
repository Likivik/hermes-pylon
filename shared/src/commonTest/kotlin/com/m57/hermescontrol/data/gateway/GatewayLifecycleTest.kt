package com.m57.hermescontrol.data.gateway

import com.m57.hermescontrol.data.model.ActionStatusResponse
import com.m57.hermescontrol.data.remote.GatewayResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeControl(
    private val statuses: List<ActionStatusResponse>,
    private val request: GatewayResponse<Unit> = GatewayResponse.success(Unit),
) : GatewayControl {
    var statusReads: Int = 0
        private set
    var lastProfile: String? = null
        private set
    var lastInterrupt: Boolean? = null
        private set

    override suspend fun start(profile: String?): GatewayResponse<Unit> = request.also { lastProfile = profile }

    override suspend fun stop(
        profile: String?,
        interrupt: Boolean,
    ): GatewayResponse<Unit> =
        request.also {
            lastProfile = profile
            lastInterrupt = interrupt
        }

    override suspend fun restart(profile: String?): GatewayResponse<Unit> = request.also { lastProfile = profile }

    override suspend fun actionStatus(name: String): GatewayResponse<ActionStatusResponse> {
        val index = statusReads.coerceAtMost(statuses.lastIndex)
        statusReads += 1
        return GatewayResponse.success(statuses[index])
    }
}

class GatewayLifecycleTest {
    private val running = ActionStatusResponse(running = true, exit_code = null, lines = listOf("starting"))

    @Test
    fun polling_stops_as_soon_as_the_job_is_not_running() =
        runTest {
            val control = FakeControl(listOf(running, ActionStatusResponse(running = false, exit_code = 0)))

            val outcome = GatewayLifecycle(control, delay = { }).run(GatewayVerb.Restart, "default")

            assertEquals(GatewayOutcome.Succeeded, outcome)
            assertEquals(2, control.statusReads, "one read to see it running, one to see it done")
        }

    @Test
    fun a_finished_job_with_a_non_zero_exit_is_a_failure_with_the_tail() =
        runTest {
            val tail = listOf("✗ no such gateway 'default'")
            val control = FakeControl(listOf(ActionStatusResponse(running = false, exit_code = 1, lines = tail)))

            val outcome = GatewayLifecycle(control, delay = { }).run(GatewayVerb.Restart, "default")

            assertEquals(GatewayOutcome.Failed(1, tail), outcome)
        }

    @Test
    fun a_refused_request_returns_before_any_polling() =
        runTest {
            val control = FakeControl(listOf(), request = GatewayResponse.error(409, "multiplexer serves it"))

            val outcome = GatewayLifecycle(control, delay = { }).run(GatewayVerb.Start, "probe2")

            assertEquals(GatewayOutcome.Refused(409, "multiplexer serves it"), outcome)
            assertEquals(0, control.statusReads)
            assertEquals("probe2", control.lastProfile)
        }

    @Test
    fun a_job_that_never_stops_times_out_with_the_last_tail() =
        runTest {
            val control = FakeControl(listOf(running))

            val outcome =
                GatewayLifecycle(control, delay = { }, pollIntervalMs = 10, timeoutMs = 30)
                    .run(GatewayVerb.Restart, null)

            assertEquals(GatewayOutcome.TimedOut(listOf("starting")), outcome)
        }

    @Test
    fun stop_asks_for_the_interrupt() =
        runTest {
            val control = FakeControl(listOf(ActionStatusResponse(running = false, exit_code = 0)))

            GatewayLifecycle(control, delay = { }).run(GatewayVerb.Stop, "default")

            assertEquals(true, control.lastInterrupt, "a user-commanded stop must interrupt live sessions")
        }

    @Test
    fun a_newer_request_supersedes_the_one_before_it() =
        runTest {
            val firstPoll = CompletableDeferred<Unit>()
            var delayCalls = 0
            val control = FakeControl(listOf(ActionStatusResponse(running = false, exit_code = 0)))
            val lifecycle =
                GatewayLifecycle(
                    control,
                    delay = {
                        // The first run parks in its poll loop until the second one has started.
                        if (++delayCalls == 1) firstPoll.await()
                    },
                )

            val first = async { lifecycle.run(GatewayVerb.Restart, "default") }
            yield()
            val second = async { lifecycle.run(GatewayVerb.Restart, "default") }
            yield()
            firstPoll.complete(Unit)

            assertEquals(GatewayOutcome.Superseded, first.await(), "the replaced call must not report a result")
            assertEquals(GatewayOutcome.Succeeded, second.await())
        }
}
