package com.m57.hermescontrol.data.model
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

@Serializable
data class SessionListResponse(
    val sessions: List<SessionInfo>,
    val total: Int = 0,
    val limit: Int = 0,
    val offset: Int = 0,
    val storage: JsonElement? = null,
)

@Serializable
data class SessionInfo(
    val id: String,
    val title: String? = null,
    val created_at: String? = null,
    val message_count: Int? = null,
    val status: String? = null,
    val preview: String? = null,
    val started_at: Double? = null,
    /**
     * Unix seconds of the session's **last activity** as the gateway records it
     * (`sessions.last_activity_at`). REST exposes it; the `session.list` RPC does not,
     * which is why the rail reads REST. Null on rows that predate the heartbeat — callers
     * fall back to [started_at], a lower bound on the same value.
     */
    val last_active: Double? = null,
    val source: String? = null,
    val parent_session_id: String? = null,
    val display_name: String? = null,
    val model: String? = null,
    val _lineage_root_id: String? = null,
    val terminal_backend: String? = null,
    /**
     * REST returns this flag as a JSON boolean on list rows and as `0`/`1` on
     * single-session rows (1.0.8); [LenientBooleanSerializer] accepts both.
     */
    @Serializable(with = LenientBooleanSerializer::class)
    val pinned: Boolean? = null,
    /** Optimistic-concurrency fence for session mutations (gateway `runtime_revision`). */
    @SerialName("runtime_revision")
    val runtimeRevision: Int? = null,
    /** Runtime the revision belongs to (gateway `runtime_generation`). */
    @SerialName("runtime_generation")
    val runtimeGeneration: Int? = null,
    val created_source: String? = null,
    val user_id: String? = null,
    val session_key: String? = null,
    val chat_id: String? = null,
    val chat_type: String? = null,
    val thread_id: String? = null,
    val origin_json: String? = null,
    val expiry_finalized: Int? = null,
    val ended_at: JsonElement? = null,
    val end_reason: String? = null,
    val tool_call_count: Int? = null,
    val input_tokens: Int? = null,
    val output_tokens: Int? = null,
    val cache_read_tokens: Int? = null,
    val cache_write_tokens: Int? = null,
    val reasoning_tokens: Int? = null,
    val cwd: String? = null,
    val model_config: String? = null,
    val system_prompt: String? = null,
    val system_prompt_hash: String? = null,
    val git_branch: String? = null,
    val git_repo_root: String? = null,
    val git_metadata_generation: Int? = null,
    val billing_provider: String? = null,
    val billing_base_url: String? = null,
    val billing_mode: String? = null,
    val estimated_cost_usd: Double? = null,
    val actual_cost_usd: Double? = null,
    val cost_status: String? = null,
    val cost_source: String? = null,
    val pricing_version: String? = null,
    val title_source: String? = null,
    val last_activity_at: Double? = null,
    val last_activity_description: String? = null,
    val last_activity_provenance: String? = null,
    val api_call_count: Int? = null,
    val handoff_state: String? = null,
    val handoff_platform: String? = null,
    val handoff_error: String? = null,
    val compression_failure_cooldown_until: JsonElement? = null,
    val compression_failure_error: String? = null,
    val compression_fallback_streak: Int? = null,
    val compression_ineffective_count: Int? = null,
    val compression_recovery_deadline: JsonElement? = null,
    val compression_overload_streak: Int? = null,
    val profile_name: String? = null,
    val transport_profile: String? = null,
    val rewind_count: Int? = null,
    val archived: JsonElement? = null,
    val auto_archived: JsonElement? = null,
    val hidden: JsonElement? = null,
    val last_read_at: JsonElement? = null,
    val tool_names: String? = null,
    val transcript_revision: Int? = null,
    val prompt_cache_clock: JsonElement? = null,
    val project_id: String? = null,
    val unread: Boolean? = null,
    val is_active: Boolean? = null,
    val profile: String? = null,
    val is_default_profile: Boolean? = null,
)

@Serializable
data class SessionStatsResponse(
    val total: Int = 0,
    val messages: Int = 0,
    val active_store: Int? = null,
    val archived: Int? = null,
    val by_source: Map<String, Int>? = null,
)

@Serializable
data class SessionLatestDescendantResponse(
    val session_id: String,
    val requested_session_id: String? = null,
    val path: List<String>? = null,
    val changed: Boolean? = null,
)

/** Accepts booleans plus the gateway's occasional `0`/`1` and `"true"`/`"false"` encodings. */
object LenientBooleanSerializer : KSerializer<Boolean?> {
    @OptIn(ExperimentalSerializationApi::class)
    private val delegate = Boolean.serializer().nullable

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): Boolean? {
        if (decoder !is JsonDecoder) return delegate.deserialize(decoder)
        return when (val element = decoder.decodeJsonElement()) {
            JsonNull -> null
            is JsonPrimitive ->
                element.booleanOrNull
                    ?: element.longOrNull?.let { it != 0L }
                    ?: when (element.content.trim().lowercase()) {
                        "true", "yes", "on" -> true
                        "false", "no", "off" -> false
                        else -> null
                    }
            else -> null
        }
    }

    override fun serialize(
        encoder: Encoder,
        value: Boolean?,
    ) {
        if (encoder is JsonEncoder) {
            encoder.encodeJsonElement(value?.let(::JsonPrimitive) ?: JsonNull)
        } else {
            delegate.serialize(encoder, value)
        }
    }
}

@Serializable
data class SessionMutationSnapshot(
    @SerialName("session_id") val sessionId: String,
    val exists: Boolean = false,
    @SerialName("runtime_revision") val runtimeRevision: Int = 0,
    @SerialName("runtime_generation") val runtimeGeneration: Int? = null,
    @SerialName("project_id") val projectId: String? = null,
)

@Serializable
data class SessionRenameRequest(
    val title: String? = null,
    val archived: Boolean? = null,
    val hidden: Boolean? = null,
    val pinned: Boolean? = null,
    val unread: Boolean? = null,
    val profile: String? = null,
    /**
     * Mutation fence. The gateway refuses an unfenced write with
     * 409 `client_upgrade_required` (web_server_sessions.py:286), and rejects a stale
     * revision as a conflict, so a write can never land on state the client did not see.
     */
    @SerialName("request_id") val requestId: String? = null,
    @SerialName("expected_revision") val expectedRevision: Int? = null,
    @SerialName("expected_generation") val expectedGeneration: Int? = null,
)

@Serializable
data class BulkDeleteRequest(
    val ids: List<String>,
    @SerialName("delete_all") val deleteAll: Boolean = false,
    /** Profile owning the rows; omitted on a multi-profile host the gateway answers 400. */
    val profile: String? = null,
)

@Serializable
data class BulkDeleteResponse(
    val ok: Boolean = false,
    val deleted: Int = 0,
)

@Serializable
data class PruneRequest(
    /** Gateway field is `older_than_days`; `days` was a client-side invention. */
    @SerialName("older_than_days") val olderThanDays: Int,
    val profile: String? = null,
)
