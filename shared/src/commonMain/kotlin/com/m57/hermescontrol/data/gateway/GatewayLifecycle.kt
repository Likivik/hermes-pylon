package com.m57.hermescontrol.data.gateway

/**
 * Runs one gateway lifecycle verb and waits for its job to finish.
 *
 * The dashboard answers a spawn request immediately and reports the result in an action log, so
 * "the request succeeded" and "the gateway restarted" are different facts. This class is the one
 * place that waits for the second one, so no screen has to guess.
 *
 * A newer call supersedes an older one: the older call returns [GatewayOutcome.Superseded] rather
 * than a result that belongs to a request the user has already replaced.
 */
class GatewayLifecycle(
    private val control: GatewayControl,
    private val delay: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    private val pollIntervalMs: Long = 1_200,
    private val timeoutMs: Long = 45_000,
) {
    private var generation: Int = 0

    suspend fun run(
        verb: GatewayVerb,
        profile: String?,
    ): GatewayOutcome {
        val mine = ++generation

        val request =
            when (verb) {
                GatewayVerb.Start -> control.start(profile)
                GatewayVerb.Stop -> control.stop(profile, interrupt = true)
                GatewayVerb.Restart -> control.restart(profile)
            }
        val requested = request.toRequestOutcome()
        if (requested != GatewayOutcome.Requested) return requested

        var lastTail: List<String> = emptyList()
        val poll =
            pollActionUntilStopped(
                read = { control.actionStatus(verb.action) },
                delay = delay,
                pollIntervalMs = pollIntervalMs,
                timeoutMs = timeoutMs,
                isSuperseded = { mine != generation },
                onTick = { status -> lastTail = status.lines.orEmpty() },
            )
        return when (poll) {
            is ActionPoll.Stopped -> poll.status.toTerminalOutcome()
            is ActionPoll.Failed -> GatewayOutcome.Failed(poll.code, listOfNotNull(poll.detail))
            ActionPoll.TimedOut -> GatewayOutcome.TimedOut(lastTail)
            ActionPoll.Superseded -> GatewayOutcome.Superseded
        }
    }
}
