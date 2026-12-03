package com.m57.hermescontrol.ui.gateway

import com.m57.hermescontrol.data.gateway.GatewayControl
import com.m57.hermescontrol.data.gateway.GatewayLifecycle
import com.m57.hermescontrol.data.gateway.GatewayOutcome
import com.m57.hermescontrol.data.gateway.GatewayVerb
import com.m57.hermescontrol.data.gateway.HermesGatewayControl
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.HermesApi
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
 * The client is resolved when the button is pressed, not once at construction: a profile switch
 * rebuilds the connection, and an action must travel the connection the user was looking at. A new
 * client gets a new [GatewayLifecycle], so superseding stays within one transport — a rapid second
 * tap on the same profile replaces the first, a tap after a profile switch does not.
 */
class GatewayActionController(
    private val scope: CoroutineScope,
    private val apiFor: () -> HermesApi = { GatewayConnection.hermesApi },
) {
    private var inFlight: Job? = null
    private var control: GatewayControl? = null
    private var controlApi: HermesApi? = null
    private var lifecycle: GatewayLifecycle? = null

    fun run(
        verb: GatewayVerb,
        onStart: () -> Unit = {},
        onOutcome: (GatewayOutcome) -> Unit,
    ) {
        val actions = lifecycleFor(resolveControl())
        inFlight?.cancel()
        onStart()
        inFlight =
            scope.launch {
                onOutcome(actions.run(verb))
            }
    }

    fun cancel() {
        inFlight?.cancel()
        inFlight = null
    }

    private fun resolveControl(): GatewayControl {
        val api = apiFor()
        control?.let { existing ->
            if (controlApi === api) return existing
        }
        // A new client: new control, and a fresh lifecycle so the old transport's fence does not
        // leak into the new one's runs.
        lifecycle = null
        controlApi = api
        return HermesGatewayControl(api).also { control = it }
    }

    private fun lifecycleFor(control: GatewayControl): GatewayLifecycle =
        lifecycle ?: GatewayLifecycle(control).also { lifecycle = it }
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
