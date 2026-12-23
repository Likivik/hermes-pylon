package com.m57.hermescontrol.data.ws

import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.data.ws.rpc.EventPayloads
import com.m57.hermescontrol.data.ws.rpc.GeneratedWsFixtures
import com.m57.hermescontrol.data.ws.rpc.ServerFrames
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Drift gate for the committed WS fixtures ([GeneratedWsFixtures]).
 *
 * Recorded fixtures (provenance envelope with `frame`) are the live 1.0.8 frames: gateway.ready,
 * session.info, session.events.since and the event-shaped approval.request / clarify.request
 * prompts. Legacy `server-frame.*` fixtures stay in the old JSON-RPC server-request shape. Both
 * must decode through [EventParser] and the typed contract decoders.
 */
class WsFixturesDecodeTest {
    private fun entry(id: String): GeneratedWsFixtures.Entry =
        GeneratedWsFixtures.entries.firstOrNull { it.id == id }
            ?: error("missing WS fixture $id in ${GeneratedWsFixtures.entries.map { it.id }}")

    private fun parse(entry: GeneratedWsFixtures.Entry): WsEvent {
        val response =
            HermesJson.instance.decodeFromString<JsonRpcResponse>(entry.frame)
        return EventParser.parse(response, entry.frame)
    }

    @Test
    fun every_fixture_is_present_and_recorded_fixtures_carry_provenance() {
        val ids = GeneratedWsFixtures.entries.map { it.id }.toSet()
        assertTrue("gateway.ready.event" in ids)
        assertTrue("session.info.event" in ids)
        assertTrue("session.events.since.result" in ids)
        assertTrue("approval.request.event" in ids)
        assertTrue("clarify.request.event" in ids)

        val recorded = GeneratedWsFixtures.entries.filter { it.source == "recorded" }
        assertTrue(recorded.isNotEmpty())
        for (entry in recorded) {
            assertTrue(entry.recorded, "${entry.id}: recorded flag missing")
            assertNotNull(entry.recordedFromVersion, "${entry.id}: recordedFrom.version missing")
            assertNotNull(entry.recordedFromCommit, "${entry.id}: recordedFrom.commit missing")
            assertTrue(entry.recordedFromVersion!!.isNotBlank(), "${entry.id}: blank version")
            assertTrue(entry.recordedFromCommit!!.isNotBlank(), "${entry.id}: blank commit")
        }
    }

    @Test
    fun recorded_gateway_ready_decodes_to_typed_payload() {
        val event = parse(entry("gateway.ready.event"))
        val ready = event as? WsEvent.GatewayReady ?: error("expected GatewayReady, got $event")
        val payload = assertNotNull(ready.payload, "gateway.ready payload did not decode")
        assertTrue(payload.replayEpoch.isNotBlank())
        assertTrue(payload.skin.name.isNotBlank())
        assertTrue(payload.changeEvents)
        assertEquals(true, payload.sessionAuthority)
    }

    @Test
    fun recorded_session_info_decodes_to_typed_snapshot() {
        val event = parse(entry("session.info.event"))
        val info = event as? WsEvent.SessionInfo ?: error("expected SessionInfo, got $event")
        assertNotNull(info.snapshot, "session.info payload did not decode")
        assertTrue(!info.sessionId.isNullOrBlank())
        assertTrue(info.snapshot!!.model.isNotBlank())
    }

    @Test
    fun recorded_replay_result_carries_live_sequence_fields() {
        val entry = entry("session.events.since.result")
        val response = HermesJson.instance.decodeFromString<JsonRpcResponse>(entry.frame)
        val event = EventParser.parse(response, entry.frame)
        val rpc = event as? WsEvent.RpcResult ?: error("expected RpcResult, got $event")
        val result = assertNotNull(EventPayloads.decodeReplayResult(rpc.result))
        assertTrue(result.events.isNotEmpty())
        assertTrue(result.latestSeq > 0)
        assertEquals(result.latestSeq, result.lastSequence)
        assertNotNull(result.replayEpoch)
        assertTrue(result.replayEpoch!!.isNotBlank())
        assertTrue(result.epoch.isNotBlank())
        assertEquals(false, result.snapshotRequired)
        val rawEvent = (response.result as? JsonObject)?.get("events")
        assertNotNull(rawEvent)
        val replay =
            EventPayloads.decodeReplayEvent(
                (rawEvent as kotlinx.serialization.json.JsonArray)[0],
            )
        assertNotNull(replay)
        assertTrue(replay.seq > 0)
    }

    @Test
    fun recorded_replay_result_decodes_through_the_typed_endpoint() {
        val entry = entry("session.events.since.result")
        val response = HermesJson.instance.decodeFromString<JsonRpcResponse>(entry.frame)
        val typed =
            kotlin.test.assertNotNull(
                com.m57.hermescontrol.data.ws.rpc.WsContracts.sessionEventsSince.decodeResult(response.result),
            )
        assertTrue(typed.events.isNotEmpty())
        assertNotNull(typed.replayEpoch)
        assertTrue(typed.replayEpoch!!.isNotBlank())
        assertEquals(typed.latestSeq, typed.lastSequence)
        assertEquals(false, typed.snapshotRequired)

        // The recorded per-session epoch seeds the store; since params reuse it verbatim.
        val store = com.m57.hermescontrol.data.ws.rpc.ReplayEpochStore()
        store.recordReplayResult(typed)
        val sessionId = typed.events.first().sessionId
        assertEquals(typed.replayEpoch, store.sinceParams(sessionId).replayEpoch)
    }

    @Test
    fun recorded_event_shaped_approval_request_decodes() {
        val event = parse(entry("approval.request.event"))
        val approval = event as? WsEvent.ApprovalRequest ?: error("expected ApprovalRequest, got $event")
        assertTrue(!approval.requestId.isBlank())
        assertTrue(!approval.sessionId.isNullOrBlank())
        // Normalized fixture placeholder: execution_generation is scrubbed to 0.
        assertEquals(0, approval.promptGeneration)
        assertEquals(300.0, approval.timeoutSeconds)
        assertTrue(!approval.command.isNullOrBlank())
    }

    @Test
    fun recorded_event_shaped_clarify_request_decodes() {
        val event = parse(entry("clarify.request.event"))
        val clarify = event as? WsEvent.ClarifyRequest ?: error("expected ClarifyRequest, got $event")
        assertTrue(!clarify.clarifyId.isNullOrBlank())
        assertTrue(!clarify.sessionId.isNullOrBlank())
        // Normalized fixture placeholder: execution_generation is scrubbed to 0.
        assertEquals(0, clarify.promptGeneration)
        assertEquals("Which branch?", clarify.text)
        assertTrue(!clarify.options.isNullOrEmpty())
    }

    @Test
    fun legacy_server_frames_still_decode_through_server_frames() {
        val legacy = GeneratedWsFixtures.entries.filter { it.id.startsWith("server-frame.") }
        assertTrue(legacy.isNotEmpty())
        for (entry in legacy) {
            val event = parse(entry)
            val request = event as? WsEvent.ServerRequest ?: error("${entry.id}: expected ServerRequest, got $event")
            val frame = assertNotNull(request.frame, "${entry.id}: ServerFrames.decode returned null")
            val expectedMethod = entry.frameMethod
            assertEquals(expectedMethod, frame.method, "${entry.id}: wrong decoded method")
        }
        val approval =
            (parse(entry("server-frame.approval")) as WsEvent.ServerRequest).frame
        assertTrue(approval != null && approval.method == "approval")
        val clarify =
            (parse(entry("server-frame.clarify")) as WsEvent.ServerRequest).frame
        assertTrue(clarify != null && clarify.method == "clarify")
    }

    @Test
    fun legacy_server_frames_do_not_require_recorded_provenance() {
        val legacy = GeneratedWsFixtures.entries.filter { it.id.startsWith("server-frame.") }
        for (entry in legacy) {
            assertTrue(!entry.recorded)
            assertNull(entry.recordedFromVersion)
            val decoded =
                ServerFrames.decode(
                    method = entry.frameMethod,
                    params = mapOf("session_id" to "runtime-1"),
                )
            // Minimal params may be rejected by the typed decoder; it must never throw.
            assertTrue(decoded == null || decoded.method.isNotBlank())
        }
    }

    private val GeneratedWsFixtures.Entry.frameMethod: String
        get() = id.removePrefix("server-frame.")
}
