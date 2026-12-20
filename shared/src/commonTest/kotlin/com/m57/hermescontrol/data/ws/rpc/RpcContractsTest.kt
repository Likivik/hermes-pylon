package com.m57.hermescontrol.data.ws.rpc

import com.m57.hermescontrol.data.ws.WsMethods
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RpcContractsTest {
    @Test
    fun redirect_params_carry_the_session_text_and_generation() {
        val params =
            WsContracts.sessionRedirect.encodeParams(
                CorrectionParams(sessionId = "sess-1", text = "wait", executionGeneration = 7),
            )

        assertEquals("sess-1", (params["session_id"] as JsonPrimitive).content)
        assertEquals("wait", (params["text"] as JsonPrimitive).content)
        assertEquals(7, (params["execution_generation"] as JsonPrimitive).content.toInt())
        assertEquals(WsMethods.SESSION_REDIRECT, WsContracts.sessionRedirect.method)
    }

    @Test
    fun an_unknown_generation_is_omitted_not_sent_as_null() {
        val params =
            WsContracts.sessionRedirect.encodeParams(
                CorrectionParams(sessionId = "sess-1", text = "wait", executionGeneration = null),
            )

        assertFalse("execution_generation" in params, "null generation must not reach the wire")
        assertTrue("session_id" in params)
        assertTrue("text" in params)
    }

    @Test
    fun prompt_answers_name_the_prompt_and_the_turn_generation() {
        val params =
            WsContracts.clarifyRespond.encodeParams(
                ClarifyRespondParams(
                    sessionId = "sess-1",
                    executionGeneration = 3,
                    promptId = "prompt-7",
                    answer = "yes",
                ),
            )
        assertEquals(
            setOf("session_id", "execution_generation", "prompt_id", "answer"),
            params.keys,
        )
        assertEquals("prompt-7", (params["prompt_id"] as JsonPrimitive).content)
        assertEquals(3, (params["execution_generation"] as JsonPrimitive).content.toInt())
        val approval =
            WsContracts.approvalRespond.encodeParams(
                ApprovalRespondParams(
                    sessionId = "sess-1",
                    executionGeneration = 3,
                    promptId = "prompt-7",
                    choice = "once",
                ),
            )
        assertEquals(setOf("session_id", "execution_generation", "prompt_id", "choice"), approval.keys)
        assertEquals(WsMethods.APPROVAL_RESPOND, WsContracts.approvalRespond.method)
    }

    @Test
    fun every_typed_endpoint_sends_only_keys_the_gateway_contract_knows() {
        val gateway = GeneratedGatewayContractFields.methods
        for (endpoint in WsContracts.all) {
            val known =
                assertNotNull(
                    gateway[endpoint.method],
                    "${endpoint.method} is not in the gateway snapshot; run tools/gen-rpc-fixtures.py",
                )
            val unknown = endpoint.paramFieldNames() - known
            assertTrue(unknown.isEmpty(), "${endpoint.method} sends keys the gateway refuses: $unknown")
        }
    }

    @Test
    fun the_gateway_snapshot_covers_every_typed_endpoint() {
        assertEquals(
            WsContracts.all.map { it.method }.toSet(),
            GeneratedGatewayContractFields.methods.keys,
        )
    }

    @Test
    fun prompt_submit_params_omit_queued_unless_requested() {
        val plain = WsContracts.promptSubmit.encodeParams(PromptSubmitParams("sess-1", "hello"))
        assertEquals(setOf("session_id", "text"), plain.keys)

        val queued =
            WsContracts.promptSubmit.encodeParams(
                PromptSubmitParams("sess-1", "hello", queued = true),
            )
        assertEquals(true, (queued["queued"] as JsonPrimitive).content.toBoolean())
    }

    @Test
    fun interrupt_params_carry_the_generation_only_when_known() {
        val known =
            WsContracts.sessionInterrupt.encodeParams(
                InterruptParams(sessionId = "sess-1", executionGeneration = 4),
            )
        assertEquals("sess-1", (known["session_id"] as JsonPrimitive).content)
        assertEquals(4, (known["execution_generation"] as JsonPrimitive).content.toInt())
        assertFalse("hold_queue" in known)

        val unknown =
            WsContracts.sessionInterrupt.encodeParams(InterruptParams(sessionId = "sess-1"))
        assertEquals(setOf("session_id"), unknown.keys)
        assertEquals(WsMethods.SESSION_INTERRUPT, WsContracts.sessionInterrupt.method)
    }

    @Test
    fun a_correction_ack_decodes_from_the_wire_result() {
        val ack =
            WsContracts.sessionRedirect.decodeResult(
                mapOf("status" to "redirected", "text" to "wait", "execution_generation" to 8),
            )

        assertEquals(CorrectionAck(status = "redirected", text = "wait", executionGeneration = 8), ack)
    }

    @Test
    fun a_missing_result_decodes_to_null() {
        assertNull(WsContracts.sessionRedirect.decodeResult(null))
    }

    @Test
    fun every_correction_refusal_falls_back_to_a_plain_prompt() {
        for (method in listOf(WsMethods.SESSION_REDIRECT, WsMethods.SESSION_STEER)) {
            for (code in listOf(
                RpcCodes.CORRECTION_UNSUPPORTED,
                RpcCodes.INVALID_PARAMS,
                RpcCodes.HANDLER_INVALID_PARAMS,
            )) {
                assertEquals(
                    RpcPolicyAction.FallbackPrompt,
                    RpcErrorPolicy.actionFor(method, code),
                    "$method/$code must fall back",
                )
            }
        }
    }

    @Test
    fun a_refused_prompt_or_approval_always_surfaces() {
        for (method in listOf(WsMethods.PROMPT_SUBMIT, WsMethods.APPROVAL_RESPOND, WsMethods.CLARIFY_RESPOND)) {
            for (code in listOf(
                RpcCodes.INVALID_PARAMS,
                RpcCodes.HANDLER_INVALID_PARAMS,
                RpcCodes.CORRECTION_UNSUPPORTED,
                5000,
                null,
            )) {
                assertEquals(
                    RpcPolicyAction.Surface,
                    RpcErrorPolicy.actionFor(method, code),
                    "$method/$code must surface",
                )
            }
        }
    }

    @Test
    fun a_correction_error_outside_the_fallback_codes_surfaces() {
        assertEquals(RpcPolicyAction.Surface, RpcErrorPolicy.actionFor(WsMethods.SESSION_REDIRECT, 5000))
        assertEquals(RpcPolicyAction.Surface, RpcErrorPolicy.actionFor(WsMethods.SESSION_REDIRECT, 4002))
    }

    @Test
    fun refusal_reason_reads_the_gateway_data_reason() {
        val refusal =
            RpcRefusal(
                code = RpcCodes.INVALID_PARAMS,
                message = "invalid_params",
                data = kotlinx.serialization.json.JsonObject(mapOf("reason" to JsonPrimitive("invalid_params"))),
            )
        assertEquals("invalid_params", refusal.reason)
    }
}
