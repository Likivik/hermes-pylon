package com.m57.hermescontrol.ui.gateway

import com.m57.hermescontrol.data.gateway.GatewayLifecycle
import com.m57.hermescontrol.data.gateway.GatewayOutcome
import com.m57.hermescontrol.data.gateway.GatewayVerb
import com.m57.hermescontrol.data.gateway.HermesGatewayControl
import com.m57.hermescontrol.data.remote.GatewayConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The one entry point for start / stop / restart in the app.
 *
 * Four screens used to own a copy of this flow, with their own flags, their own toast text and
 * their own idea of when a request had succeeded. They now call this, so the flow, the profile and
 * the wording of an outcome exist once; a screen only decides where to show the result.
 *
 * The lifecycle underneath already refuses to report a superseded request, so a second tap behaves
 * the way a user expects without any extra state here.
 */
class GatewayActionController(
    private val scope: CoroutineScope,
    private val lifecycle: GatewayLifecycle = GatewayLifecycle(HermesGatewayControl(GatewayConnection.hermesApi)),
) {
    private var inFlight: Job? = null

    fun run(
        verb: GatewayVerb,
        onStart: () -> Unit = {},
        onOutcome: (GatewayOutcome) -> Unit,
    ) {
        inFlight?.cancel()
        onStart()
        inFlight =
            scope.launch {
                onOutcome(lifecycle.run(verb))
            }
    }

    fun cancel() {
        inFlight?.cancel()
        inFlight = null
    }
}

/**
 * The user-facing wording for an outcome, in one place so the four screens cannot disagree about
 * what "failed" means. `null` means "say nothing": a superseded request has nothing to report.
 */
fun GatewayOutcome.message(verb: GatewayVerb): String? {
    val present =
        when (verb) {
            GatewayVerb.Start -> "start"
            GatewayVerb.Stop -> "stop"
            GatewayVerb.Restart -> "restart"
        }
    val past =
        when (verb) {
            GatewayVerb.Start -> "started"
            GatewayVerb.Stop -> "stopped"
            GatewayVerb.Restart -> "restarted"
        }
    return when (this) {
        GatewayOutcome.Requested -> "Gateway $present requested"
        GatewayOutcome.Succeeded -> "Gateway $past"
        is GatewayOutcome.Failed -> {
            // The action log is cumulative: its first lines are months old. The newest line is the
            // one that says what just happened.
            val detail =
                lines.lastOrNull { it.isNotBlank() }?.take(200) ?: "exit code ${exitCode ?: "unknown"}"
            "Gateway $present failed: $detail"
        }
        is GatewayOutcome.Refused -> "Gateway $present refused ($status): ${detail.ifBlank { "no detail given" }}"
        is GatewayOutcome.TimedOut -> "Gateway $present started but has not finished yet"
        GatewayOutcome.Superseded -> null
    }
}
