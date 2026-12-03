package com.m57.hermescontrol.data.gateway

import com.m57.hermescontrol.data.model.ActionStatusResponse
import com.m57.hermescontrol.data.remote.GatewayResponse

/** How one wait on a dashboard background action ended. */
sealed interface ActionPoll {
    data class Stopped(val status: ActionStatusResponse) : ActionPoll

    data class Failed(val code: Int, val detail: String?) : ActionPoll

    data object TimedOut : ActionPoll

    data object Superseded : ActionPoll
}

/**
 * Waits for a dashboard action to stop running, and is the ONLY place that does.
 *
 * Both the gateway lifecycle and the existing `hermes update` log viewer need the same thing: a
 * spawn request answers immediately, the result arrives in an action log, and the log has to be
 * read until `running` goes false. Two loops would drift apart on interval, timeout and what a
 * failed read means, so there is one.
 *
 * [isSuperseded] is checked before every read: a caller whose request has been replaced stops
 * waiting instead of reporting a result that no longer belongs to anyone.
 */
suspend fun pollActionUntilStopped(
    read: suspend () -> GatewayResponse<ActionStatusResponse>,
    delay: suspend (Long) -> Unit,
    pollIntervalMs: Long,
    timeoutMs: Long,
    isSuperseded: () -> Boolean = { false },
    onTick: (ActionStatusResponse) -> Unit = {},
): ActionPoll {
    var waited: Long = 0
    while (waited < timeoutMs) {
        delay(pollIntervalMs)
        waited += pollIntervalMs
        if (isSuperseded()) return ActionPoll.Superseded

        val response = read()
        if (!response.isSuccessful) return ActionPoll.Failed(response.code, response.errorBody())
        val status = response.body() ?: return ActionPoll.Failed(response.code, null)
        onTick(status)
        if (status.running != true) return ActionPoll.Stopped(status)
    }
    return ActionPoll.TimedOut
}
