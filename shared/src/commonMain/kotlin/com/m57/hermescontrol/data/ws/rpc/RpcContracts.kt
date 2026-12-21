package com.m57.hermescontrol.data.ws.rpc

import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.data.ws.WsMethods
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

/**
 * One gateway verb, declared once: its wire name plus the typed params and result it speaks.
 *
 * Params are encoded from the typed [P] — never hand-assembled at a call site — so an unknown or
 * missing key is a compile error here instead of a `4001 invalid_params` at runtime. The gateway's
 * canonical dispatcher refuses both unknown and missing keys (`contracts/registry.py`).
 */
class RpcEndpoint<P, R>(
    val method: String,
    internal val paramsSerializer: KSerializer<P>,
    private val resultSerializer: KSerializer<R>,
) {
    /**
     * Encode typed params to the JSON-RPC params map. Null fields are dropped rather than sent as
     * `null`: the gateway's canonical contracts are `extra="forbid"` with typed (non-nullable)
     * fields, and an explicit null for a required int fails validation the same as a wrong value.
     *
     */
    fun encodeParams(params: P): Map<String, JsonElement> {
        val element = HermesJson.instance.encodeToJsonElement(paramsSerializer, params)
        val obj = element as? JsonObject ?: return emptyMap()
        return obj.mapNotNull { (key, value) -> if (value is JsonNull) null else key to value }.toMap()
    }

    /** Decode a JSON-RPC `result` payload, or null when the wire value is absent or null. */
    fun decodeResult(result: Any?): R? {
        val element = result.toElement()
        if (element == null || element is JsonNull) return null
        return HermesJson.instance.decodeFromJsonElement(resultSerializer, element)
    }
}

/** Convert an already-decoded result value back into a [JsonElement] for typed decoding. */
private fun Any?.toElement(): JsonElement? =
    when (this) {
        null -> null
        is JsonElement -> this
        is Boolean -> JsonPrimitive(this)
        is Number -> {
            // `JsonElement.toAny()` turns every whole number into a Double; JSON integer fields
            // decode from `8`, not `8.0`, so normalize integral floating values back to Long.
            val double = toDouble()
            if (
                (this is Double || this is Float) &&
                double.isFinite() &&
                double % 1.0 == 0.0 &&
                double >= Long.MIN_VALUE &&
                double <= Long.MAX_VALUE
            ) {
                JsonPrimitive(double.toLong())
            } else {
                JsonPrimitive(this)
            }
        }
        is String -> JsonPrimitive(this)
        // Preserve explicit nulls: required-but-nullable contract fields must decode as present.
        is Map<*, *> -> {
            val fields: Map<String, JsonElement> =
                entries.associate { entry -> entry.key.toString() to (entry.value.toElement() ?: JsonNull) }
            JsonObject(fields)
        }
        is List<*> -> JsonArray(map { it.toElement() ?: JsonNull })
        else -> JsonPrimitive(this.toString())
    }

// ── Correction verbs (`session.redirect`, `session.steer`) ─────────────────────────────────────

@Serializable
data class CorrectionParams(
    @SerialName("session_id") val sessionId: String,
    val text: String,
    /**
     * The turn's execution generation. Required by the gateway's canonical contract for redirect
     * and steer; omitted from the wire when unknown (the caller then sends a plain prompt).
     */
    @SerialName("execution_generation") val executionGeneration: Int? = null,
)

@Serializable
data class CorrectionAck(
    val status: String,
    val text: String = "",
    @SerialName("execution_generation") val executionGeneration: Int? = null,
)

@Serializable
data class PromptSubmitParams(
    @SerialName("session_id") val sessionId: String,
    val text: String,
    /** Only present when true: ask the gateway to queue behind a running turn. */
    val queued: Boolean? = null,
)

/** Session reads and lifecycle: `session.resume`, `session.list`, `session.create`. */
@Serializable
data class SessionResumeParams(
    @SerialName("session_id") val sessionId: String,
    /** Skip the transcript when the caller only needs the runtime id or a rename ack. */
    @SerialName("omit_messages") val omitMessages: Boolean? = null,
    val profile: String? = null,
)

@Serializable
data class SessionCreateParams(
    /** Origin hint; the desktop app identifies itself. */
    val source: String? = null,
    val profile: String? = null,
)

@Serializable
data class SessionListParams(
    val profile: String? = null,
)

/** `config.set`: one typed envelope for every per-session/global setting write. */
@Serializable
data class ConfigSetParams(
    val key: String,
    /** Values vary by key (model spec string, reasoning level, booleans); JSON type is the contract. */
    val value: JsonElement,
    @SerialName("session_id") val sessionId: String? = null,
    /** Only present when true: the user accepted an expensive-model warning. */
    @SerialName("confirm_expensive_model") val confirmExpensiveModel: Boolean? = null,
    val profile: String? = null,
    val scope: String? = null,
)

// ── Legacy session mutations ──────────────────────────────────────────────
// The installed gateway registers these in the legacy registry (not the canonical one), so their
// params models are the legacy shapes: required ids plus optional fields, extra keys tolerated.

@Serializable
data class SessionDeleteParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
)

@Serializable
data class SessionBranchParams(
    @SerialName("session_id") val sessionId: String,
    val name: String? = null,
    val profile: String? = null,
)

@Serializable
data class SessionTitleParams(
    @SerialName("session_id") val sessionId: String,
    val title: String? = null,
    val profile: String? = null,
)

@Serializable
data class SessionCloseParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
)

@Serializable
data class SessionActiveListParams(
    @SerialName("current_session_id") val currentSessionId: String? = null,
    val profile: String? = null,
)

@Serializable
data class InterruptParams(
    @SerialName("session_id") val sessionId: String,
    /**
     * The turn generation to stop. Omitted when unknown — the gateway then interrupts whatever
     * generation is current. A stale one is refused as `stale_generation`.
     */
    @SerialName("execution_generation") val executionGeneration: Int? = null,
    /** A person's Stop holds the queued input; send-now omits it. */
    @SerialName("hold_queue") val holdQueue: Boolean? = null,
)

/** The wire keys an endpoint's params serializer can emit, for contract-drift checks. */
internal fun RpcEndpoint<*, *>.paramFieldNames(): Set<String> =
    (0 until paramsSerializer.descriptor.elementsCount).map { paramsSerializer.descriptor.getElementName(it) }.toSet()

/**
 * Canonical approval answer. The gateway identifies the prompt by `prompt_id` from the
 * `approval.request` event and requires the turn's `execution_generation`; a missing prompt or a
 * stale generation is refused, never replayed.
 */
@Serializable
data class ApprovalRespondParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("execution_generation") val executionGeneration: Int,
    @SerialName("prompt_id") val promptId: String,
    val choice: String,
)

/** Canonical clarify answer; same identity rule as approval, with a free-text `answer`. */
@Serializable
data class ClarifyRespondParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("execution_generation") val executionGeneration: Int,
    @SerialName("prompt_id") val promptId: String,
    val answer: String,
)

@Serializable
data class PromptResponseResult(
    val status: String,
    @SerialName("prompt_id") val promptId: String? = null,
)

/** Every typed gateway verb this client speaks. Add new verbs here, never as raw param maps. */
object WsContracts {
    val promptSubmit =
        RpcEndpoint(
            method = WsMethods.PROMPT_SUBMIT,
            paramsSerializer = PromptSubmitParams.serializer(),
            resultSerializer = JsonElement.serializer(),
        )

    val sessionInterrupt =
        RpcEndpoint(
            method = WsMethods.SESSION_INTERRUPT,
            paramsSerializer = InterruptParams.serializer(),
            resultSerializer = JsonElement.serializer(),
        )

    val sessionRedirect =
        RpcEndpoint(
            method = WsMethods.SESSION_REDIRECT,
            paramsSerializer = CorrectionParams.serializer(),
            resultSerializer = CorrectionAck.serializer(),
        )

    val sessionSteer =
        RpcEndpoint(
            method = WsMethods.SESSION_STEER,
            paramsSerializer = CorrectionParams.serializer(),
            resultSerializer = CorrectionAck.serializer(),
        )

    val clarifyRespond =
        RpcEndpoint(
            method = WsMethods.CLARIFY_RESPOND,
            paramsSerializer = ClarifyRespondParams.serializer(),
            resultSerializer = PromptResponseResult.serializer(),
        )

    val approvalRespond =
        RpcEndpoint(
            method = WsMethods.APPROVAL_RESPOND,
            paramsSerializer = ApprovalRespondParams.serializer(),
            resultSerializer = PromptResponseResult.serializer(),
        )

    val sessionResume =
        RpcEndpoint(
            method = WsMethods.SESSION_RESUME,
            paramsSerializer = SessionResumeParams.serializer(),
            resultSerializer = CanonicalSnapshot.serializer(),
        )

    val sessionCreate =
        RpcEndpoint(
            method = WsMethods.SESSION_CREATE,
            paramsSerializer = SessionCreateParams.serializer(),
            resultSerializer = CanonicalSnapshot.serializer(),
        )

    val sessionList =
        RpcEndpoint(
            method = WsMethods.SESSION_LIST,
            paramsSerializer = SessionListParams.serializer(),
            resultSerializer = CanonicalListResult.serializer(),
        )

    val configSet =
        RpcEndpoint(
            method = WsMethods.CONFIG_SET,
            paramsSerializer = ConfigSetParams.serializer(),
            resultSerializer = ConfigSetResult.serializer(),
        )

    val sessionDelete =
        RpcEndpoint(
            method = WsMethods.SESSION_DELETE,
            paramsSerializer = SessionDeleteParams.serializer(),
            resultSerializer = JsonElement.serializer(),
        )

    val sessionBranch =
        RpcEndpoint(
            method = WsMethods.SESSION_BRANCH,
            paramsSerializer = SessionBranchParams.serializer(),
            resultSerializer = JsonElement.serializer(),
        )

    val sessionTitle =
        RpcEndpoint(
            method = WsMethods.SESSION_TITLE,
            paramsSerializer = SessionTitleParams.serializer(),
            resultSerializer = JsonElement.serializer(),
        )

    val sessionClose =
        RpcEndpoint(
            method = WsMethods.SESSION_CLOSE,
            paramsSerializer = SessionCloseParams.serializer(),
            resultSerializer = JsonElement.serializer(),
        )

    val sessionActiveList =
        RpcEndpoint(
            method = WsMethods.SESSION_ACTIVE_LIST,
            paramsSerializer = SessionActiveListParams.serializer(),
            resultSerializer = JsonElement.serializer(),
        )

    /** Every declared endpoint; the contract-drift test walks this. */
    val all: List<RpcEndpoint<*, *>> =
        listOf(
            promptSubmit,
            sessionInterrupt,
            sessionRedirect,
            sessionSteer,
            clarifyRespond,
            approvalRespond,
            sessionResume,
            sessionCreate,
            sessionList,
            configSet,
            sessionDelete,
            sessionBranch,
            sessionTitle,
            sessionClose,
            sessionActiveList,
        )
}

// ── Refusals and the policy table ──────────────────────────────────────────────────────────────

/** Numeric JSON-RPC / gateway refusal codes this client keys behaviour on. */
object RpcCodes {
    /** Canonical dispatcher refused params (unknown or missing key) — client/backend out of sync. */
    const val INVALID_PARAMS = 4001

    /** The gateway reached a handler that refused the params. */
    const val HANDLER_INVALID_PARAMS = 4000

    /** Running agent cannot accept an active-turn redirect or steer. */
    const val CORRECTION_UNSUPPORTED = 4010
}

/** A gateway refusal, kept as a value: callers branch on it, it never throws. */
data class RpcRefusal(
    val code: Int,
    val message: String,
    val data: JsonElement? = null,
) {
    val reason: String?
        get() = ((data as? JsonObject)?.get("reason") as? JsonPrimitive)?.content
}

/** What the UI should do when a verb is refused with a given code. */
enum class RpcPolicyAction {
    /**
     * Resend the parked text as a plain `prompt.submit` instead of surfacing an error — the user's
     * text is never discarded. Applies to correction verbs only.
     */
    FallbackPrompt,

    /** Surface the refusal to the user as an error banner. */
    Surface,
}

/**
 * The single policy table for gateway refusals: `(method, code)` → action.
 *
 * Only correction verbs fall back to a plain prompt. A `4001`/`4000` on `prompt.submit` or an
 * approval means something else is wrong and must surface — silently resending those would hide
 * the real bug and risk double-delivery.
 */
object RpcErrorPolicy {
    private val CORRECTION_METHODS =
        setOf(WsMethods.SESSION_REDIRECT, WsMethods.SESSION_STEER)

    private val CORRECTION_FALLBACK_CODES =
        setOf(
            RpcCodes.CORRECTION_UNSUPPORTED,
            RpcCodes.INVALID_PARAMS,
            RpcCodes.HANDLER_INVALID_PARAMS,
        )

    fun actionFor(
        method: String,
        code: Int?,
    ): RpcPolicyAction {
        if (method in CORRECTION_METHODS && code in CORRECTION_FALLBACK_CODES) {
            return RpcPolicyAction.FallbackPrompt
        }
        return RpcPolicyAction.Surface
    }
}
