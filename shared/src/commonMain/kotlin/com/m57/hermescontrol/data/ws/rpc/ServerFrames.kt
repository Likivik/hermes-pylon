package com.m57.hermescontrol.data.ws.rpc

import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.data.ws.toContractElement
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

/**
 * Typed gateway-initiated server request frames (JSON-RPC requests with both `id` and `method`).
 *
 * Shapes mirror `tui_gateway.contracts.server_requests`. Fields the current client reads but the
 * installed gateway contract no longer requires are optional with defaults so legacy frames and
 * fixtures keep the exact pre-existing prompt behaviour. Unknown methods stay untyped (`null`) and
 * are ignored by the chat surface, as before.
 */
sealed interface ServerFrame {
    val method: String
    val sessionId: String
}

@Serializable
data class ClarifyQuestionFrame(
    val qid: String? = null,
    val question: String? = null,
    val choices: List<String>? = null,
    @SerialName("multi_select") val multiSelect: Boolean = false,
)

@Serializable
data class ClarifyFrame(
    @SerialName("session_id") override val sessionId: String = "",
    val questions: List<ClarifyQuestionFrame> = emptyList(),
    val answers: Map<String, String?>? = null,
    val owner: String? = null,
    // Legacy single-question aliases still read by the chat surface.
    val question: String? = null,
    val text: String? = null,
    val choices: List<String>? = null,
    val options: List<String>? = null,
    @SerialName("request_id") val requestId: String? = null,
    @SerialName("clarify_id") val clarifyId: String? = null,
    @SerialName("prompt_id") val promptId: String? = null,
    @SerialName("question_id") val questionId: String? = null,
    @SerialName("multi_select") val multiSelect: Boolean = false,
) : ServerFrame {
    override val method: String get() = "clarify"
}

@Serializable
data class ApprovalFrame(
    @SerialName("session_id") override val sessionId: String = "",
    @SerialName("request_id") val requestId: String? = null,
    @SerialName("prompt_id") val promptId: String? = null,
    val command: String? = null,
    val description: String? = null,
    val choices: List<String>? = null,
    @SerialName("pattern_keys") val patternKeys: List<String>? = null,
    @SerialName("timeout_seconds") val timeoutSeconds: Double? = null,
    @SerialName("timeout_s") val timeoutS: Double? = null,
    @SerialName("allow_permanent") val allowPermanent: Boolean? = null,
    @SerialName("allow_session") val allowSession: Boolean? = null,
    @SerialName("smart_denied") val smartDenied: Boolean? = null,
    @SerialName("tool_name") val toolName: String? = null,
    @SerialName("gateway_session_id") val gatewaySessionId: String? = null,
    val kind: String? = null,
    val path: String? = null,
    val access: String? = null,
    val host: String? = null,
    val label: String? = null,
    val risk: String? = null,
    @SerialName("execution_generation") val executionGeneration: Int? = null,
) : ServerFrame {
    override val method: String get() = "approval"

    /** The published lifetime; legacy frames carry `timeout_seconds`, canonical prompts `timeout_s`. */
    val lifetimeSeconds: Double? get() = timeoutSeconds ?: timeoutS
}

@Serializable
data class SudoFrame(
    @SerialName("session_id") override val sessionId: String = "",
    val command: String = "",
) : ServerFrame {
    override val method: String get() = "sudo"
}

@Serializable
data class SecretFrame(
    @SerialName("session_id") override val sessionId: String = "",
    @SerialName("env_var") val envVar: String? = null,
    val prompt: String? = null,
    val metadata: Map<String, JsonElement>? = null,
) : ServerFrame {
    override val method: String get() = "secret"
}

@Serializable
data class VaultUnlockFrame(
    @SerialName("session_id") override val sessionId: String = "",
    val backend: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val title: String? = null,
    val prompt: String? = null,
    val identifier: String? = null,
    val origin: String? = null,
    val site: String? = null,
) : ServerFrame {
    override val method: String get() = "vault.unlock_prompt"
}

@Serializable
data class VaultSaveLoginFrame(
    @SerialName("session_id") override val sessionId: String = "",
    val origin: String? = null,
    val site: String? = null,
    val title: String? = null,
    val prompt: String? = null,
    val identifier: String? = null,
) : ServerFrame {
    override val method: String get() = "vault.save_login"
}

@Serializable
data class VaultCodeFrame(
    @SerialName("session_id") override val sessionId: String = "",
    val site: String? = null,
    val hint: String? = null,
    val title: String? = null,
    val prompt: String? = null,
    val identifier: String? = null,
    val origin: String? = null,
) : ServerFrame {
    override val method: String get() = "vault.code"
}

// ── Typed response builders for server frames ────────────────────────────────────────────────

@Serializable
data class ValueFrameResult(
    val value: String,
)

@Serializable
data class ClarifyFrameResult(
    val answers: Map<String, String?>? = null,
    val outcome: String? = null,
)

@Serializable
data class ApprovalFrameResult(
    val choice: String,
    val all: Boolean? = null,
    val reason: String? = null,
)

object ServerFrames {
    fun decode(
        method: String,
        params: Map<String, Any?>,
    ): ServerFrame? {
        val element = params.toContractElement() as? JsonObject ?: JsonObject(emptyMap())
        return when (method) {
            "clarify" -> decodeOrNull<ClarifyFrame>(element)
            "approval" -> decodeOrNull<ApprovalFrame>(element)
            "sudo" -> decodeOrNull<SudoFrame>(element)
            "secret" -> decodeOrNull<SecretFrame>(element)
            "vault.unlock_prompt" -> decodeOrNull<VaultUnlockFrame>(element)
            "vault.save_login" -> decodeOrNull<VaultSaveLoginFrame>(element)
            "vault.code" -> decodeOrNull<VaultCodeFrame>(element)
            else -> null
        }
    }

    fun valueResult(value: String): JsonElement = encodeResult(ValueFrameResult(value))

    /** `{answers}` for batch clarify; `outcome` is optional per the contract. */
    fun clarifyAnswersResult(
        answers: Map<String, String?>,
        outcome: String? = null,
    ): JsonElement = encodeResult(ClarifyFrameResult(answers = answers, outcome = outcome))

    /** Legacy single-question clarify reply shape kept for pre-batch gateway frames. */
    fun clarifyAnswerResult(answer: String): JsonElement = JsonObject(mapOf("answer" to JsonPrimitive(answer)))

    /** Cancel-all / dismissed clarify reply: a response without `answers`. */
    fun clarifyDismissResult(): JsonElement = JsonObject(emptyMap())

    fun approvalResult(
        choice: String,
        all: Boolean? = false,
        reason: String? = null,
    ): JsonElement = encodeResult(ApprovalFrameResult(choice = choice, all = all, reason = reason))

    private inline fun <reified T> decodeOrNull(element: JsonElement): T? =
        try {
            HermesJson.instance.decodeFromJsonElement<T>(element)
        } catch (_: Exception) {
            null
        }

    private inline fun <reified T> encodeResult(value: T): JsonElement {
        val element = HermesJson.instance.encodeToJsonElement(value)
        val obj = element as? JsonObject ?: return element
        return JsonObject(obj.filterValues { it !is JsonNull })
    }
}
