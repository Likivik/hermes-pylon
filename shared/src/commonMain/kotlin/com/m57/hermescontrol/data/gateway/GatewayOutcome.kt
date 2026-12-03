package com.m57.hermescontrol.data.gateway

import com.m57.hermescontrol.data.model.ActionStatusResponse
import com.m57.hermescontrol.data.remote.GatewayResponse

/**
 * What a gateway lifecycle request turned out to be.
 *
 * A restart is an asynchronous job: the dashboard spawns a child and answers immediately, so a
 * 200 only means "started". The outcome is the job's exit code, which is why [Succeeded] exists
 * as a separate state and [Requested] carries no success claim at all.
 */
sealed interface GatewayOutcome {
    /** The job was spawned; nothing is known about its result yet. */
    data object Requested : GatewayOutcome

    /** The job finished with exit code 0. */
    data object Succeeded : GatewayOutcome

    /** The job finished non-zero, or the request itself failed. [lines] is the log tail. */
    data class Failed(val exitCode: Int?, val lines: List<String>) : GatewayOutcome

    /**
     * The server refused before spawning anything: 409 (a profile served by the default
     * multiplexer, or live sessions on a stop) and 404 (a named profile that is not on disk).
     * The status is kept because the two mean different things to the user.
     */
    data class Refused(val status: Int, val detail: String) : GatewayOutcome

    /** The job was still running when the wait budget ran out. [lines] is the last tail read. */
    data class TimedOut(val lines: List<String>) : GatewayOutcome

    /** A newer request superseded this one before it finished; its result is not reported. */
    data object Superseded : GatewayOutcome
}

/** Which lifecycle verb, and the action name the dashboard logs it under. */
enum class GatewayVerb(val action: String) {
    Start("gateway-start"),
    Stop("gateway-stop"),
    Restart("gateway-restart"),
}

/** The request half: what the server said when asked to spawn the job. */
internal fun GatewayResponse<Unit>.toRequestOutcome(): GatewayOutcome =
    when {
        code == 404 || code == 409 -> GatewayOutcome.Refused(code, errorBody()?.trim().orEmpty())
        isSuccessful -> GatewayOutcome.Requested
        else -> GatewayOutcome.Failed(code, listOfNotNull(errorBody()?.trim()?.takeIf { it.isNotEmpty() }))
    }

/** The outcome half: what the job's status says once it stopped running. */
internal fun ActionStatusResponse.toTerminalOutcome(): GatewayOutcome {
    val tail = lines.orEmpty()
    return when (exit_code) {
        0 -> GatewayOutcome.Succeeded
        null -> GatewayOutcome.TimedOut(tail)
        else -> GatewayOutcome.Failed(exit_code, tail)
    }
}
