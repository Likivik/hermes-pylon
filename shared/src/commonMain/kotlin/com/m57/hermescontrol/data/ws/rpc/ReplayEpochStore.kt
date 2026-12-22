package com.m57.hermescontrol.data.ws.rpc

/**
 * Per-session replay cursor store.
 *
 * The live gateway's `session.events.since` replay is keyed by the **per-session** `replay_epoch`
 * carried on the session snapshot (`session.create`/`session.resume` → [CanonicalSnapshot]) and on
 * replay/event frames ([CanonicalReplayEvent], [SessionEventsSinceResult]). It is NOT the process
 * epoch on `gateway.ready` (`GatewayReadyPayload.replayEpoch`): mixing the two makes replays come
 * back empty. The store therefore only accepts snapshot and replay-frame data; there is deliberately
 * no way to seed it from `GatewayReadyPayload`.
 */
class ReplayEpochStore {
    private data class Cursor(val replayEpoch: String, val lastSequence: Int)

    private val cursors = mutableMapOf<String, Cursor>()

    /** Seed the cursor from a canonical snapshot; indexed under both runtime and stored ids. */
    fun recordSnapshot(snapshot: CanonicalSnapshot) {
        val epoch = snapshot.replayEpoch.takeIf { it.isNotBlank() } ?: return
        val cursor = Cursor(epoch, snapshot.lastSequence)
        cursors[snapshot.sessionId] = cursor
        if (snapshot.storedSessionId.isNotBlank()) {
            cursors[snapshot.storedSessionId] = cursor
        }
    }

    /** Seed/advance the cursor from one typed replay event frame. */
    fun recordReplayEvent(event: CanonicalReplayEvent) {
        val epoch = event.replayEpoch.takeIf { it.isNotBlank() } ?: return
        val existing = cursors[event.sessionId]
        val lastSequence =
            if (existing != null && existing.replayEpoch == epoch) {
                maxOf(existing.lastSequence, event.seq)
            } else {
                event.seq
            }
        cursors[event.sessionId] = Cursor(epoch, lastSequence)
    }

    /** Seed/advance cursors from a typed `session.events.since` result. */
    fun recordReplayResult(result: SessionEventsSinceResult) {
        val events = result.events
        for (event in events) recordReplayEvent(event)
        val epoch = result.replayEpoch?.takeIf { it.isNotBlank() } ?: return
        val lastSequence = result.lastSequence ?: result.latestSeq
        for (sessionId in events.map { it.sessionId }.distinct()) {
            cursors[sessionId] = Cursor(epoch, lastSequence)
        }
    }

    /** The per-session replay epoch for [sessionId], or null when none was recorded yet. */
    fun replayEpochFor(sessionId: String): String? = cursors[sessionId]?.replayEpoch

    /** The last sequence seen for [sessionId]; 0 when unknown (replay from the start). */
    fun lastSeenFor(sessionId: String): Int = cursors[sessionId]?.lastSequence ?: 0

    /**
     * Build typed `session.events.since` params from the stored per-session cursor.
     *
     * Refuses (throws) when no per-session epoch has been recorded for [sessionId]: falling back to
     * the process epoch or an empty epoch would silently replay nothing.
     */
    fun sinceParams(
        sessionId: String,
        lastSeen: Int? = null,
    ): SessionEventsSinceParams {
        val cursor =
            cursors[sessionId]
                ?: throw IllegalStateException(
                    "no per-session replay epoch recorded for $sessionId; " +
                        "wait for the session snapshot/event frame instead of using gateway.ready",
                )
        return SessionEventsSinceParams(
            sessionId = sessionId,
            replayEpoch = cursor.replayEpoch,
            lastSeen = lastSeen ?: cursor.lastSequence,
        )
    }
}
