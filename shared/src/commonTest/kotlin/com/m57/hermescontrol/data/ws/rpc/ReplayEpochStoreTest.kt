package com.m57.hermescontrol.data.ws.rpc

import com.m57.hermescontrol.data.ws.WsMethods
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class ReplayEpochStoreTest {
    private fun snapshot(
        runtimeId: String = "runtime-1",
        storedId: String = "stored-1",
        epoch: String = "session-epoch-1",
        lastSequence: Int = 5,
    ) = CanonicalSnapshot(
        sessionId = runtimeId,
        storedSessionId = storedId,
        messages = emptyList(),
        messageCount = 0,
        running = false,
        authorityEpoch = 2,
        replayEpoch = epoch,
        lastSequence = lastSequence,
        subscriptionId = "sub-1",
        revision = 0,
        executionGeneration = 3,
        pending = emptyList(),
        prompts = emptyList(),
        info = CanonicalSnapshotInfo(desktopProtocol = "hermes-gateway-v1"),
    )

    @Test
    fun since_params_use_the_per_session_epoch_from_the_snapshot() {
        val store = ReplayEpochStore()
        store.recordSnapshot(snapshot(epoch = "session-epoch-1", lastSequence = 5))

        val params = store.sinceParams("runtime-1")

        assertEquals(WsMethods.SESSION_EVENTS_SINCE, WsContracts.sessionEventsSince.method)
        assertEquals("runtime-1", params.sessionId)
        assertEquals("session-epoch-1", params.replayEpoch)
        assertEquals(5, params.lastSeen)
        // Stored id resolves to the same per-session cursor.
        val storedParams = store.sinceParams("stored-1")
        assertEquals("session-epoch-1", storedParams.replayEpoch)
        assertEquals(5, storedParams.lastSeen)
        // An explicit watermark overrides the stored last sequence, never the epoch.
        assertEquals(
            SessionEventsSinceParams("runtime-1", "session-epoch-1", 3),
            store.sinceParams("runtime-1", lastSeen = 3),
        )
        val wire = WsContracts.sessionEventsSince.encodeParams(params)
        assertEquals("session-epoch-1", (wire["replay_epoch"] as JsonPrimitive).content)
        assertEquals("runtime-1", (wire["session_id"] as JsonPrimitive).content)
        assertEquals(5, (wire["last_seen"] as JsonPrimitive).content.toInt())
    }

    @Test
    fun the_store_refuses_to_build_since_params_without_a_per_session_epoch() {
        val store = ReplayEpochStore()
        assertFailsWith<IllegalStateException> { store.sinceParams("runtime-1") }

        // A process epoch (gateway.ready) is not per-session state and must never unblock the call;
        // the store has no input for it at all.
        val processEpoch = GatewayReadyPayload(replayEpoch = "process-epoch").replayEpoch
        assertFailsWith<IllegalStateException> { store.sinceParams("runtime-1") }
        assertNotEquals(processEpoch, store.replayEpochFor("runtime-1"))
    }

    @Test
    fun replay_result_and_event_frames_advance_the_session_cursor() {
        val store = ReplayEpochStore()
        store.recordSnapshot(snapshot(epoch = "session-epoch-1", lastSequence = 5))
        val result =
            SessionEventsSinceResult(
                events =
                    listOf(
                        CanonicalReplayEvent(
                            type = "session.info",
                            sessionId = "runtime-1",
                            replayEpoch = "session-epoch-1",
                            seq = 9,
                        ),
                    ),
                latestSeq = 9,
                truncated = false,
                count = 1,
                epoch = "protocol-epoch",
                lastSequence = 9,
                replayEpoch = "session-epoch-1",
            )
        store.recordReplayResult(result)

        assertEquals("session-epoch-1", store.replayEpochFor("runtime-1"))
        assertEquals(9, store.lastSeenFor("runtime-1"))
        assertEquals(9, store.sinceParams("runtime-1").lastSeen)

        // A frame for an unseen session seeds its own cursor without touching runtime-1.
        store.recordReplayEvent(
            CanonicalReplayEvent(
                type = "session.info",
                sessionId = "runtime-2",
                replayEpoch = "session-epoch-2",
                seq = 4,
            ),
        )
        assertEquals("session-epoch-2", store.sinceParams("runtime-2").replayEpoch)
        assertEquals("session-epoch-1", store.sinceParams("runtime-1").replayEpoch)
    }
}
