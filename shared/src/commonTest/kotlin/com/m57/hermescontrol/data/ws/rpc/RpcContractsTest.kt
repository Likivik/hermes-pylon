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

    // The contract types make execution_generation non-null: there is no typed way to send a
    // correction/interrupt verb bare. A null generation must make the client use a plain prompt
    // or not send at all (see ChatViewModel generation-gated tests).
    @Test
    fun correction_params_require_the_generation() {
        val params =
            WsContracts.sessionRedirect.encodeParams(
                CorrectionParams(sessionId = "sess-1", text = "wait", executionGeneration = 7),
            )

        assertTrue("execution_generation" in params)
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
        val plain = WsContracts.promptSubmit.encodeParams(PromptSubmitParams("sess-1", "hello", "sub-1"))
        assertEquals(setOf("session_id", "text", "submission_id"), plain.keys)

        val queued =
            WsContracts.promptSubmit.encodeParams(
                PromptSubmitParams("sess-1", "hello", "sub-2", queued = true),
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
        assertEquals(WsMethods.SESSION_INTERRUPT, WsContracts.sessionInterrupt.method)
    }

    @Test
    fun generation_gated_verbs_always_carry_execution_generation() {
        val redirect =
            WsContracts.sessionRedirect.encodeParams(CorrectionParams("sess-1", "wait", 7))
        val steer =
            WsContracts.sessionSteer.encodeParams(CorrectionParams("sess-1", "wait", 7))
        val interrupt =
            WsContracts.sessionInterrupt.encodeParams(InterruptParams("sess-1", executionGeneration = 7))
        for ((verb, params) in listOf("redirect" to redirect, "steer" to steer, "interrupt" to interrupt)) {
            val generation = assertNotNull(params["execution_generation"], "$verb must carry generation")
            assertEquals(7, (generation as JsonPrimitive).content.toInt())
        }
    }

    @Test
    fun legacy_session_mutation_params_carry_the_legacy_shapes() {
        val deleted =
            WsContracts.sessionDelete.encodeParams(SessionDeleteParams(sessionId = "stored-1"))
        assertEquals(setOf("session_id"), deleted.keys)
        assertEquals("stored-1", (deleted["session_id"] as JsonPrimitive).content)
        assertEquals(WsMethods.SESSION_DELETE, WsContracts.sessionDelete.method)

        val branched =
            WsContracts.sessionBranch.encodeParams(
                SessionBranchParams(sessionId = "sess-1", name = "fork"),
            )
        assertEquals(setOf("session_id", "name"), branched.keys)
        assertEquals("fork", (branched["name"] as JsonPrimitive).content)
        val branchNoName =
            WsContracts.sessionBranch.encodeParams(SessionBranchParams(sessionId = "sess-1"))
        assertEquals(setOf("session_id"), branchNoName.keys)

        val titled =
            WsContracts.sessionTitle.encodeParams(
                SessionTitleParams(sessionId = "sess-1", title = "Renamed"),
            )
        assertEquals(setOf("session_id", "title"), titled.keys)
        assertEquals("Renamed", (titled["title"] as JsonPrimitive).content)

        val closed =
            WsContracts.sessionClose.encodeParams(SessionCloseParams(sessionId = "sess-1"))
        assertEquals(setOf("session_id"), closed.keys)

        val activeEmpty =
            WsContracts.sessionActiveList.encodeParams(SessionActiveListParams())
        assertTrue(activeEmpty.isEmpty())
        val active =
            WsContracts.sessionActiveList.encodeParams(
                SessionActiveListParams(currentSessionId = "sess-1"),
            )
        assertEquals(setOf("current_session_id"), active.keys)
        assertEquals("sess-1", (active["current_session_id"] as JsonPrimitive).content)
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
    fun a_session_create_result_decodes_the_canonical_snapshot() {
        val result =
            mapOf(
                "session_id" to "runtime-1",
                "stored_session_id" to "stored-1",
                "messages" to
                    listOf(
                        mapOf(
                            "role" to "assistant",
                            "text" to "hello",
                            "reasoning" to "because",
                            "row_id" to 3.0,
                        ),
                    ),
                "message_count" to 1.0,
                "running" to false,
                "authority_epoch" to 2.0,
                "replay_epoch" to "epoch-2",
                "last_sequence" to 7.0,
                "subscription_id" to "sub-1",
                "revision" to 4.0,
                "execution_generation" to 5.0,
                "pending" to
                    listOf(
                        mapOf(
                            "admission_id" to "adm-1",
                            "ref" to mapOf("profile_id" to "default", "session_id" to "stored-1"),
                            "sequence" to 1.0,
                            "status" to "queued",
                            "outcome" to null,
                            "authority_epoch" to 2.0,
                            "execution_generation" to null,
                            "input_id" to "input-1",
                            "text" to "later",
                        ),
                    ),
                "prompts" to emptyList<Any>(),
                "info" to
                    mapOf(
                        "desktop_protocol" to "hermes-gateway-v1",
                        "model" to "gpt-5.6-sol",
                        "provider" to "openai-codex",
                        "usage" to mapOf("context_used" to 44_000.0, "context_max" to 272_000.0),
                        "mcp_servers" to listOf(mapOf("name" to "fs", "status" to "ready", "tool_count" to 2.0)),
                    ),
                "future_unknown_key" to "ignored",
            )

        val snapshot = assertNotNull(WsContracts.sessionCreate.decodeResult(result))

        assertEquals("runtime-1", snapshot.sessionId)
        assertEquals("stored-1", snapshot.storedSessionId)
        assertEquals(1, snapshot.messageCount)
        assertEquals(5, snapshot.executionGeneration)
        assertEquals("because", snapshot.messages.single().reasoning)
        assertEquals(3, snapshot.messages.single().rowId)
        val pending = snapshot.pending.single()
        assertEquals("adm-1", pending.admissionId)
        assertNull(pending.outcome)
        assertNull(pending.executionGeneration)
        assertEquals("gpt-5.6-sol", snapshot.info.model)
        assertEquals("openai-codex", snapshot.info.provider)
        assertEquals(44_000, snapshot.info.usage?.contextUsed)
        assertEquals(2, snapshot.info.mcpServers?.single()?.toolCount)
    }

    @Test
    fun a_session_list_result_decodes_rows_with_explicit_nulls() {
        val result =
            mapOf(
                "sessions" to
                    listOf(
                        mapOf(
                            "session_id" to "runtime-1",
                            "id" to "stored-1",
                            "title" to "Chat",
                            "source" to null,
                            "started_at" to null,
                            "message_count" to 2.0,
                            "running" to false,
                            "model" to "gpt-5",
                        ),
                    ),
                "scope" to "live",
            )

        val list = assertNotNull(WsContracts.sessionList.decodeResult(result))

        assertEquals("live", list.scope)
        assertNull(list.nextCursor)
        val row = list.sessions.single()
        assertEquals("runtime-1", row.sessionId)
        assertEquals("stored-1", row.id)
        assertEquals(2, row.messageCount)
        assertNull(row.source)
        assertNull(row.startedAt)
    }

    @Test
    fun a_config_set_result_decodes_confirmation_and_model_switch_fields() {
        val confirmation =
            assertNotNull(
                WsContracts.configSet.decodeResult(
                    mapOf(
                        "confirm_required" to true,
                        "confirm_message" to "This model costs more.",
                    ),
                ),
            )
        assertTrue(confirmation.confirmRequired == true)
        assertEquals("This model costs more.", confirmation.confirmMessage)

        val switched =
            assertNotNull(
                WsContracts.configSet.decodeResult(
                    mapOf(
                        "key" to "model",
                        "value" to "gpt-expensive",
                        "provider" to "openai",
                        "model" to "gpt-expensive",
                        "ok" to true,
                    ),
                ),
            )
        assertEquals("model", switched.key)
        assertEquals("gpt-expensive", (switched.value as JsonPrimitive).content)
        assertEquals("openai", switched.provider)
        assertEquals("gpt-expensive", switched.model)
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
