package com.m57.hermescontrol.data.gateway

import com.m57.hermescontrol.data.model.ActionStatusResponse
import com.m57.hermescontrol.data.remote.GatewayResponse
import kotlin.test.Test
import kotlin.test.assertEquals

class GatewayOutcomeTest {
    @Test
    fun a_successful_post_only_means_requested() {
        assertEquals(GatewayOutcome.Requested, GatewayResponse.success(Unit).toRequestOutcome())
    }

    @Test
    fun a_409_is_a_refusal_with_the_server_detail() {
        val detail = """{"detail":"served by the default multiplexer; restart it instead"}"""

        val outcome = GatewayResponse.error<Unit>(409, detail).toRequestOutcome()

        assertEquals(GatewayOutcome.Refused(409, detail), outcome)
    }

    @Test
    fun a_404_is_a_refusal_too() {
        // A named profile that is not on disk answers 404, not 409. The two are kept apart
        // because one means "not this profile" and the other means "wrong target entirely".
        val outcome = GatewayResponse.error<Unit>(404, """{"detail":"unknown profile"}""").toRequestOutcome()

        assertEquals(GatewayOutcome.Refused(404, """{"detail":"unknown profile"}"""), outcome)
    }

    @Test
    fun any_other_failure_is_a_failure_not_a_refusal() {
        val outcome = GatewayResponse.error<Unit>(500, "boom").toRequestOutcome()

        assertEquals(GatewayOutcome.Failed(500, listOf("boom")), outcome)
    }

    @Test
    fun exit_code_zero_is_success() {
        assertEquals(GatewayOutcome.Succeeded, ActionStatusResponse(exit_code = 0, running = false).toTerminalOutcome())
    }

    @Test
    fun a_non_zero_exit_carries_the_log_tail() {
        val status =
            ActionStatusResponse(
                exit_code = 1,
                running = false,
                lines = listOf("✗ no such gateway 'default'", ""),
            )

        assertEquals(GatewayOutcome.Failed(1, listOf("✗ no such gateway 'default'", "")), status.toTerminalOutcome())
    }

    @Test
    fun a_missing_exit_code_is_not_a_success() {
        val status = ActionStatusResponse(exit_code = null, running = false, lines = listOf("still starting"))

        assertEquals(GatewayOutcome.TimedOut(listOf("still starting")), status.toTerminalOutcome())
    }
}
