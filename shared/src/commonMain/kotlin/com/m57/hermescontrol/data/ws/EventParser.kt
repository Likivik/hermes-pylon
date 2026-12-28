// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.data.ws

import com.m57.hermescontrol.data.ws.rpc.EventPayloads
import com.m57.hermescontrol.data.ws.rpc.ServerFrames
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.LogRedaction
import com.m57.hermescontrol.util.LogSeverity
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * Converts raw [JsonRpcResponse] objects into typed [WsEvent] instances.
 *
 * The Hermes TUI gateway sends events as JSON-RPC **notifications** (no `id`
 * field). The `method` is always `"event"` and the event type lives in
 * `params.type`. The event payload is in `params.payload`.
 *
 * Regular RPC responses have an `id` and either a `result` or `error`.
 */
object EventParser {
    private const val TAG = "EventParser"
    private const val MAX_TRACKED_UNKNOWN_TYPES = 64
    private const val MAX_SAFE_EVENT_TYPE_LENGTH = 64

    private val unknownWarningLock = SynchronizedObject()
    private val warnedUnknownTypes = mutableSetOf<String>()

    /**
     * Test hook: forget which unknown event types have already been reported so a
     * test can assert on the first warning for a type it reuses.
     */
    internal fun resetUnknownEventWarnings() {
        synchronized(unknownWarningLock) { warnedUnknownTypes.clear() }
    }

    fun parse(
        response: JsonRpcResponse,
        rawJson: String = "",
    ): WsEvent {
        // JSON-RPC is peer-to-peer: an inbound frame with both `id` and `method`
        // is a request from the gateway, not a response to one of our calls.
        val id = response.id
        val method = response.method
        if (method != null && id != null) {
            @Suppress("UNCHECKED_CAST")
            val requestParams = response.params?.toAny() as? Map<String, Any?> ?: emptyMap()
            return WsEvent.ServerRequest(
                id = id,
                method = method,
                params = requestParams,
                frame = ServerFrames.decode(method, requestParams),
            )
        }

        // A response has no method and carries a result or error member.
        if (method == null && id != null) {
            val error = response.error
            return if (error != null) {
                WsEvent.RpcError(id, error)
            } else {
                WsEvent.RpcResult(id, response.result?.toAny())
            }
        }

        // ── Notification / event (no id, has method) ─────────────────────
        @Suppress("UNCHECKED_CAST")
        val params = response.params?.toAny() as? Map<String, Any?>
        if (params == null) {
            reportUnknownEventType(null)
            return WsEvent.Unknown(rawJson)
        }
        val rawEventType = params["type"]
        val eventType = rawEventType as? String
        if (eventType == null) {
            reportUnknownEventType(rawEventType)
            return WsEvent.Unknown(rawJson)
        }

        @Suppress("UNCHECKED_CAST")
        val payload = params["payload"] as? Map<String, Any?>

        // B7 (Jun 21 2026, kanban t_240): extract session_id from params first, fallback to payload
        val sessionId = params["session_id"] as? String ?: payload?.get("session_id") as? String
        val privilegedSessionId = exactPrivilegedSessionId(params, payload)

        return when (eventType) {
            "gateway.ready" -> {
                WsEvent.GatewayReady(payload, EventPayloads.decodeGatewayReady(payload))
            }

            "session.info" -> {
                WsEvent.SessionInfo(payload, sessionId, EventPayloads.decodeSessionInfo(payload))
            }

            "message.start" -> {
                WsEvent.MessageStart(sessionId)
            }

            "message.token", "message.delta" -> {
                val token = payload?.get("text") as? String ?: ""
                WsEvent.MessageToken(token, sessionId)
            }

            "thinking.delta" -> {
                val token = payload?.get("text") as? String ?: ""
                WsEvent.ThinkingDelta(token, sessionId)
            }

            "reasoning.delta" -> {
                val token = payload?.get("text") as? String ?: ""
                WsEvent.ReasoningDelta(token, sessionId)
            }

            "reasoning.available" -> {
                WsEvent.ReasoningAvailable(sessionId)
            }

            "message.complete" -> {
                val text = payload?.get("text") as? String ?: ""

                @Suppress("UNCHECKED_CAST")
                val usage = payload?.get("usage") as? Map<String, Any?>
                WsEvent.MessageComplete(text, sessionId, usage)
            }

            "message.done" -> {
                WsEvent.MessageDone(sessionId)
            }

            "tool.start" -> {
                val name = payload?.get("name") as? String
                WsEvent.ToolStart(name, payload, sessionId)
            }

            "tool.complete" -> {
                val name = payload?.get("name") as? String
                WsEvent.ToolComplete(name, payload, sessionId)
            }

            "tool.progress" -> {
                val toolId = payload?.get("tool_id") as? String
                val name = payload?.get("name") as? String
                val preview = payload?.get("preview") as? String
                WsEvent.ToolProgress(name, preview, sessionId, toolId)
            }

            "tool.generating" -> {
                val toolId = payload?.get("tool_id") as? String
                val name = payload?.get("name") as? String
                WsEvent.ToolGenerating(name, sessionId, toolId)
            }

            "subagent.spawn_requested", "subagent.start", "subagent.progress", "subagent.complete" -> {
                WsEvent.SubagentEvent(eventType, payload, sessionId)
            }

            "tool.output_risk" -> {
                val toolId = payload?.get("tool_id") as? String ?: ""
                val name = payload?.get("name") as? String ?: ""
                val risk = (payload?.get("risk") as? String)?.lowercase() ?: "low"
                val redacted = payload?.get("redacted") as? Boolean ?: false

                @Suppress("UNCHECKED_CAST")
                val findings = (payload?.get("findings") as? List<*>)?.filterIsInstance<String>() ?: emptyList()

                WsEvent.ToolOutputRisk(toolId, name, risk, findings, redacted, sessionId)
            }

            "clarify.request" -> {
                val clarifySessionId = privilegedSessionId ?: return WsEvent.Unknown(rawJson)
                // Gateway sends "question"/"choices" — fall back to "text"/"options" for any
                // older client or test that still uses the legacy field names. (Issue #206)
                val text =
                    payload?.get("question") as? String
                        ?: payload?.get("text") as? String
                val rawOptions =
                    payload?.get("choices")
                        ?: payload?.get("options")
                val clarifyId = exactClarifyRequestId(payload) ?: return WsEvent.Unknown(rawJson)
                val questionId = payload?.get("qid") as? String ?: payload?.get("question_id") as? String
                val multiSelect = payload?.get("multi_select") as? Boolean ?: false

                @Suppress("UNCHECKED_CAST")
                val options = (rawOptions as? List<*>)?.filterIsInstance<String>()
                val questions =
                    (payload?.get("questions") as? List<*>)
                        .orEmpty()
                        .mapIndexedNotNull { index, raw ->
                            val question = raw as? Map<*, *> ?: return@mapIndexedNotNull null
                            val qid = question["qid"] as? String ?: "q$index"
                            val prompt = question["question"] as? String ?: return@mapIndexedNotNull null
                            WsEvent.ClarifyQuestion(
                                qid = qid,
                                question = prompt,
                                choices = (question["choices"] as? List<*>)?.filterIsInstance<String>().orEmpty(),
                                multiSelect = question["multi_select"] as? Boolean ?: false,
                            )
                        }
                WsEvent.ClarifyRequest(
                    text = text,
                    options = options,
                    clarifyId = clarifyId,
                    sessionId = clarifySessionId,
                    questionId = questionId,
                    multiSelect = multiSelect,
                    questions = questions,
                    owner = payload?.get("owner") as? String,
                    promptGeneration = promptGeneration(payload),
                )
            }

            "clarify.expire", "clarify.settled" -> {
                val clarifyId = exactClarifyRequestId(payload) ?: return WsEvent.Unknown(rawJson)
                val clarifySessionId = privilegedSessionId ?: return WsEvent.Unknown(rawJson)
                WsEvent.ClarifyExpire(clarifyId, clarifySessionId)
            }

            "request.cancel" -> {
                val requestId =
                    (payload?.get("id") as? String)?.takeIf { it.isNotBlank() }
                        ?: return WsEvent.Unknown(rawJson)
                val requestMethod =
                    (payload["method"] as? String)?.takeIf { it.isNotBlank() }
                        ?: return WsEvent.Unknown(rawJson)
                val cancelSessionId = privilegedSessionId ?: return WsEvent.Unknown(rawJson)
                val reason = payload["reason"] as? String ?: ""
                WsEvent.ServerRequestCancelled(requestId, requestMethod, reason, cancelSessionId)
            }

            "status.update" -> {
                val status = payload?.get("status") as? String
                WsEvent.StatusUpdate(status, payload)
            }

            "error" -> {
                val message =
                    payload?.get("message") as? String
                        ?: payload?.get("error") as? String
                WsEvent.GatewayError(message)
            }

            "background.complete" -> {
                WsEvent.BackgroundComplete(payload)
            }

            "review.summary" -> {
                val text = (payload?.get("text") as? String)?.trim() ?: ""
                WsEvent.ReviewSummary(text, sessionId)
            }

            "session.updated" -> {
                WsEvent.SessionUpdated(payload)
            }

            "session.usage" -> {
                WsEvent.SessionUsage(payload, sessionId)
            }

            "reaction" -> {
                val kind = payload?.get("kind") as? String ?: ""
                WsEvent.ReactionEvent(kind)
            }

            "approval.request" -> {
                // Canonical prompts identify themselves by prompt_id + execution_generation and the
                // deadline is optional (timeout_s); legacy frames use request_id + timeout_seconds.
                val requestId = promptId(payload)
                val timeoutSeconds = approvalTimeoutSeconds(payload)
                val canonical = payload?.get("prompt_id") is String
                if (requestId == null || privilegedSessionId == null || (!canonical && timeoutSeconds == null)) {
                    reject(eventType, sessionId)
                } else {
                    val command = payload?.get("command") as? String
                    val description = payload?.get("description") as? String

                    @Suppress("UNCHECKED_CAST")
                    val patternKeys = (payload?.get("pattern_keys") as? List<*>)?.filterIsInstance<String>()
                    WsEvent.ApprovalRequest(
                        command = command,
                        description = description,
                        patternKeys = patternKeys,
                        sessionId = privilegedSessionId,
                        requestId = requestId,
                        timeoutSeconds = timeoutSeconds,
                        promptGeneration = promptGeneration(payload),
                    )
                }
            }

            "approval.settled" -> {
                val promptId = promptId(payload)
                if (promptId == null || privilegedSessionId == null) {
                    WsEvent.Unknown(rawJson)
                } else {
                    WsEvent.ApprovalSettled(promptId, privilegedSessionId)
                }
            }

            "sudo.request" -> {
                val requestId = privilegedRequestId(payload)
                if (requestId == null || privilegedSessionId == null) {
                    reject(eventType, sessionId)
                } else {
                    WsEvent.SudoRequest(requestId, privilegedSessionId)
                }
            }

            "sudo.expire" -> {
                val requestId = privilegedRequestId(payload)
                if (requestId == null || privilegedSessionId == null) {
                    reject(eventType, sessionId)
                } else {
                    WsEvent.SudoExpire(requestId, privilegedSessionId)
                }
            }

            "secret.request" -> {
                val requestId = privilegedRequestId(payload)
                if (requestId == null || privilegedSessionId == null) {
                    reject(eventType, sessionId)
                } else {
                    val envVar = payload?.get("env_var") as? String
                    val prompt = payload?.get("prompt") as? String
                    WsEvent.SecretRequest(requestId, privilegedSessionId, envVar, prompt)
                }
            }

            "secret.expire" -> {
                val requestId = privilegedRequestId(payload)
                if (requestId == null || privilegedSessionId == null) {
                    reject(eventType, sessionId)
                } else {
                    WsEvent.SecretExpire(requestId, privilegedSessionId)
                }
            }

            else -> {
                reportUnknownEventType(eventType)
                WsEvent.Unknown(rawJson)
            }
        }
    }

    /**
     * Reports an unhandled or non-string event shape once per distinct type, instead of
     * once per frame. The gateway emits a burst of a new notification type before
     * the client learns it; warning on every frame turns one contract gap into
     * console spam (and hides real errors). The message stays stable and the raw
     * type travels as a structured, redacted attribute.
     */
    private fun reportUnknownEventType(rawType: Any?) {
        val label = describeEventType(rawType)
        val shouldLog =
            synchronized(unknownWarningLock) {
                when {
                    label in warnedUnknownTypes -> false
                    warnedUnknownTypes.size >= MAX_TRACKED_UNKNOWN_TYPES -> false
                    else -> {
                        warnedUnknownTypes += label
                        true
                    }
                }
            }
        if (!shouldLog) return
        HermesLog.record(
            severity = LogSeverity.WARN,
            component = TAG,
            message = "Unknown WebSocket event type",
            attributes = mapOf("event_type" to label),
        )
    }

    /**
     * A log-safe label for `params.type`. Event names are echoed only when they
     * look like an event name (`[A-Za-z0-9_.:-]{1,64}`); anything else could carry
     * user content, tokens or newlines, so it is reduced to [LogRedaction.mask].
     * Numbers/booleans are safe to echo; collections are reduced to a shape tag.
     */
    private fun describeEventType(rawType: Any?): String =
        when (rawType) {
            null -> "<missing>"
            is String ->
                when {
                    rawType.isEmpty() -> "<empty>"
                    isSafeEventType(rawType) -> rawType
                    else -> LogRedaction.mask(rawType)
                }
            is Boolean -> rawType.toString()
            is Number -> {
                val value = rawType.toDouble()
                if (value.isFinite() && value % 1.0 == 0.0) value.toLong().toString() else rawType.toString().take(24)
            }
            is Map<*, *> -> "<object>"
            is List<*> -> "<array>"
            else -> "<non-string>"
        }

    private fun isSafeEventType(candidate: String): Boolean =
        candidate.length <= MAX_SAFE_EVENT_TYPE_LENGTH &&
            candidate.all { char ->
                char in 'a'..'z' ||
                    char in 'A'..'Z' ||
                    char in '0'..'9' ||
                    char == '.' ||
                    char == '_' ||
                    char == ':' ||
                    char == '-'
            }

    /**
     * The opaque request id every privileged frame must carry. Blank, missing,
     * or non-string ids identify a legacy gateway whose responses cannot be
     * bound to one exact pending request.
     */
    private fun privilegedRequestId(payload: Map<String, Any?>?): String? =
        (payload?.get("request_id") as? String)?.takeIf { it.isNotBlank() }

    /**
     * Require one non-blank, non-conflicting prompt id across the aliases: canonical `prompt_id`
     * and the legacy `clarify_id` / `request_id`. A non-string alias, or two aliases that name
     * different prompts, rejects the frame.
     */
    private fun exactClarifyRequestId(payload: Map<String, Any?>?): String? {
        val ids = mutableListOf<String>()
        for (key in listOf("prompt_id", "clarify_id", "request_id")) {
            val raw = payload?.get(key) ?: continue
            val value = raw as? String ?: return null
            if (value.isNotBlank()) ids += value
        }
        if (ids.isEmpty() || ids.toSet().size > 1) return null
        return ids.first()
    }

    /** The canonical prompt id: `prompt_id` on prompt events, `request_id` on legacy frames. */
    private fun promptId(payload: Map<String, Any?>?): String? {
        val canonical = payload?.get("prompt_id")
        val legacy = payload?.get("request_id")
        if (canonical != null && canonical !is String) return null
        if (legacy != null && legacy !is String) return null
        return (canonical as? String)?.takeIf { it.isNotBlank() }
            ?: (legacy as? String)?.takeIf { it.isNotBlank() }
    }

    /** The turn generation that canonical prompt events carry for their answer. */
    private fun promptGeneration(payload: Map<String, Any?>?): Int? =
        (payload?.get("execution_generation") as? Number)?.toInt()

    /** Require one non-blank runtime session, with no conflicting payload alias. */
    private fun exactPrivilegedSessionId(
        params: Map<String, Any?>,
        payload: Map<String, Any?>?,
    ): String? {
        val outer = (params["session_id"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val inner = payload?.get("session_id") ?: return outer
        return (inner as? String)?.takeIf { it == outer && it.isNotBlank() }
    }

    /**
     * The exact relative approval lifetime the gateway's waiting thread uses.
     * Only a finite, strictly positive value can drive a local expiry, so
     * anything else rejects the request rather than leaving controls live past
     * the server's own deadline.
     */
    private fun approvalTimeoutSeconds(payload: Map<String, Any?>?): Double? =
        ((payload?.get("timeout_seconds") ?: payload?.get("timeout_s")) as? Number)
            ?.toDouble()
            ?.takeIf { it.isFinite() && it > 0.0 }

    private fun reject(
        eventType: String,
        sessionId: String?,
    ): WsEvent {
        HermesLog.w(TAG, "Rejecting unbindable privileged event: $eventType")
        return WsEvent.PrivilegedRequestRejected(eventType, sessionId)
    }
}
