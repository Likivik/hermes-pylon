package com.m57.hermescontrol.ui.gateway

import com.m57.hermescontrol.data.gateway.GatewayOutcome
import com.m57.hermescontrol.data.gateway.GatewayVerb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GatewayActionMessageTest {
    @Test
    fun a_refusal_names_the_status_and_the_server_detail() {
        val message = GatewayOutcome.Refused(409, "multiplexer serves this profile").message(GatewayVerb.Restart)

        assertEquals("Gateway restart refused (409): multiplexer serves this profile", message)
    }

    @Test
    fun a_failure_quotes_the_newest_log_line() {
        // The dashboard's action log is cumulative: the first entry can be months old, so quoting
        // the first non-blank line reported an ancient run as this run's result.
        val outcome =
            GatewayOutcome.Failed(
                1,
                listOf(
                    "",
                    "=== gateway-restart started 2026-11-15 10:34:07 ===",
                    "⚠ install out of sync",
                    "✗ no such gateway 'default'",
                    "",
                ),
            )

        val message = outcome.message(GatewayVerb.Restart)!!

        assertTrue(message.contains("no such gateway 'default'"), message)
        assertFalse(message.contains("2026-11-15"), message)
    }

    @Test
    fun a_failure_without_a_log_line_still_says_something_useful() {
        val message = GatewayOutcome.Failed(null, emptyList()).message(GatewayVerb.Start)!!

        assertTrue(message.contains("unknown"), message)
    }

    @Test
    fun a_superseded_request_says_nothing() {
        assertNull(GatewayOutcome.Superseded.message(GatewayVerb.Restart))
    }

    @Test
    fun success_is_reported_as_success_not_as_a_request() {
        assertEquals("Gateway started", GatewayOutcome.Succeeded.message(GatewayVerb.Start))
        assertEquals("Gateway stop requested", GatewayOutcome.Requested.message(GatewayVerb.Stop))
        assertEquals("Gateway stopped", GatewayOutcome.Succeeded.message(GatewayVerb.Stop))
    }
}
