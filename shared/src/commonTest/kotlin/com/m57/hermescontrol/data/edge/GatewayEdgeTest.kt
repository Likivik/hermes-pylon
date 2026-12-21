package com.m57.hermescontrol.data.edge

import com.m57.hermescontrol.data.ws.ConnectionBinding
import com.m57.hermescontrol.data.ws.ServerRequestBinding
import com.m57.hermescontrol.data.ws.WsMethods
import com.m57.hermescontrol.data.ws.rpc.InterruptParams
import com.m57.hermescontrol.data.ws.rpc.RpcCodes
import com.m57.hermescontrol.data.ws.rpc.WsContracts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GatewayEdgeTest {
    private class RecordingTransport : EdgeTransport {
        val sent = mutableListOf<Pair<String, Map<String, Any>>>()
        val requested = mutableListOf<Pair<String, Map<String, Any>>>()
        val bound = mutableListOf<Pair<String, Map<String, Any>>>()

        override fun edgeSend(
            method: String,
            params: Map<String, Any>,
            onSent: ((String) -> Unit)?,
        ): String {
            sent += method to params
            onSent?.invoke("1")
            return "1"
        }

        override fun edgeRequest(
            method: String,
            params: Map<String, Any>,
            timeoutMs: Long,
        ): CompletableDeferred<Any?> {
            requested += method to params
            return CompletableDeferred(mapOf("status" to "ok"))
        }

        override fun edgeRequestForConnection(
            binding: ConnectionBinding,
            method: String,
            params: Map<String, Any>,
            timeoutMs: Long,
        ): CompletableDeferred<Any?> {
            bound += method to params
            return CompletableDeferred(mapOf("status" to "resolved"))
        }

        override fun edgeRespondToServerRequest(
            binding: ServerRequestBinding,
            result: JsonElement,
        ): Boolean = true

        override fun edgeConnectionBinding(expectedProfileId: String): ConnectionBinding? = null
    }

    @Test
    fun fire_and_forget_encodes_typed_params_through_the_endpoint() {
        val transport = RecordingTransport()
        val edge = GatewayEdge(transport)
        edge.fireAndForget(
            WsContracts.sessionInterrupt,
            InterruptParams(sessionId = "sess-1", executionGeneration = 2),
        )
        val (method, params) = transport.sent.single()
        assertEquals(WsMethods.SESSION_INTERRUPT, method)
        assertEquals("sess-1", (params["session_id"] as JsonPrimitive).content)
        assertEquals(2, (params["execution_generation"] as JsonPrimitive).content.toInt())
        assertTrue("hold_queue" !in params)
    }

    @Test
    fun bound_request_decodes_the_typed_result() {
        val transport = RecordingTransport()
        val edge = GatewayEdge(transport)
        val connection = ConnectionBinding.fixture("profile-a")
        val deferred =
            edge.bound(
                WsContracts.sessionRedirect,
                connection,
                com.m57.hermescontrol.data.ws.rpc.CorrectionParams("s", "t", 1),
            )
        assertTrue(transport.bound.single().first == WsMethods.SESSION_REDIRECT)
        assertTrue(deferred.isCompleted)
    }

    @Test
    fun corrections_fall_back_on_refusal_codes_and_everything_else_surfaces() {
        assertEquals(
            GatewayAction.FallbackPrompt,
            GatewayPolicy.actionFor(WsMethods.SESSION_REDIRECT, RpcCodes.INVALID_PARAMS),
        )
        assertEquals(
            GatewayAction.FallbackPrompt,
            GatewayPolicy.actionFor(WsMethods.SESSION_STEER, RpcCodes.CORRECTION_UNSUPPORTED),
        )
        assertEquals(GatewayAction.Surface, GatewayPolicy.actionFor(WsMethods.SESSION_REDIRECT, 5000))
        assertEquals(GatewayAction.Surface, GatewayPolicy.actionFor(WsMethods.PROMPT_SUBMIT, RpcCodes.INVALID_PARAMS))
        assertEquals(
            GatewayAction.Surface,
            GatewayPolicy.actionFor(WsMethods.PROMPT_SUBMIT, GatewayError.Unavailable("socket closed")),
        )
        assertEquals(
            GatewayAction.RetryIdempotent,
            GatewayPolicy.actionFor(WsMethods.SESSION_LIST, GatewayError.Refused(503, "busy", retryable = true)),
        )
    }
}
