package com.m57.hermescontrol.data.ws.rpc

import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.data.ws.toContractElement
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * Typed snapshot/replay event payloads the client actually receives from the gateway.
 *
 * Shapes mirror `tui_gateway.contracts.events`: `gateway.ready` is the connection snapshot (skin,
 * capabilities, replay epoch) and `session.info` is the live session settings snapshot. Turn
 * lifecycle and cosmetic events stay on the legacy map path by design (P7 scope).
 */
@Serializable
data class SkinPayload(
    val name: String = "",
    val description: String = "",
    val colors: Map<String, String> = emptyMap(),
    @SerialName("light_colors") val lightColors: Map<String, String> = emptyMap(),
    @SerialName("dark_colors") val darkColors: Map<String, String> = emptyMap(),
    val branding: Map<String, String> = emptyMap(),
    @SerialName("banner_logo") val bannerLogo: String = "",
    @SerialName("banner_hero") val bannerHero: String = "",
    @SerialName("tool_prefix") val toolPrefix: String = "",
    @SerialName("help_header") val helpHeader: String = "",
    val profile: String? = null,
)

@Serializable
data class GatewayReadyPayload(
    val skin: SkinPayload = SkinPayload(),
    @SerialName("change_events") val changeEvents: Boolean = false,
    @SerialName("replay_epoch") val replayEpoch: String = "",
    val heartbeat: Boolean? = null,
    @SerialName("session_authority") val sessionAuthority: Boolean? = null,
    @SerialName("reply_surface") val replySurface: Boolean? = null,
    @SerialName("skin_etag") val skinEtag: String = "",
    @SerialName("skin_profile") val skinProfile: String? = null,
    @SerialName("profile_skins") val profileSkins: Map<String, SkinPayload>? = null,
    @SerialName("resumed_handshake") val resumedHandshake: Boolean? = null,
)

@Serializable
data class SessionEventsSinceResult(
    val events: List<CanonicalReplayEvent>,
    @SerialName("latest_seq") val latestSeq: Int,
    val truncated: Boolean,
    val count: Int,
    val epoch: String,
    @SerialName("open_requests") val openRequests: List<OpenRequestEntry> = emptyList(),
    /** Live 1.0.8 replay envelope: last sequence stamped on events (legacy fixtures omit it). */
    @SerialName("last_sequence") val lastSequence: Int? = null,
    /** Per-session replay epoch echoed by live 1.0.8; `epoch` is the protocol epoch. */
    @SerialName("replay_epoch") val replayEpoch: String? = null,
    /** Live 1.0.8 signals the client must fetch a snapshot instead of replaying. */
    @SerialName("snapshot_required") val snapshotRequired: Boolean = false,
)

/** One replayed event frame (`session.events.since`): the event payload plus its sequence stamp. */
@Serializable
data class CanonicalReplayEvent(
    val type: String,
    @SerialName("session_id") val sessionId: String,
    val payload: Map<String, JsonElement> = emptyMap(),
    @SerialName("replay_epoch") val replayEpoch: String,
    val seq: Int,
    @SerialName("authority_epoch") val authorityEpoch: Int? = null,
    @SerialName("execution_generation") val executionGeneration: Int? = null,
    @SerialName("admission_id") val admissionId: String? = null,
)

/**
 * `session.info` event payload — a union of two real 1.0.8 shapes.
 *
 * `SessionAuthority._publish_pending` emits the lean runtime frame
 * (`stored_session_id`, `pending`, `authority_epoch`, `queue_held`, `desktop_protocol`,
 * `running`, `execution_generation`, `revision`); `server._session_info` emits the full
 * settings snapshot (`api_mode`, `approval_mode`, `archived`, `cwd`, `model`, …, extras).
 * Every field is nullable so a frame carrying only one shape never fails decode and never
 * invents values for keys the gateway did not send. Unknown extra keys are ignored by
 * [HermesJson].
 */
@Serializable
data class SessionInfoPayload(
    // Common identity/runtime-authority fields present in both shapes or shared under replay.
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("stored_session_id") val storedSessionId: String? = null,
    @SerialName("authority_epoch") val authorityEpoch: Int? = null,
    @SerialName("execution_generation") val executionGeneration: Int? = null,
    val revision: Int? = null,
    @SerialName("desktop_protocol") val desktopProtocol: String? = null,
    // Lean runtime-state fields (absent from the full settings snapshot).
    val pending: List<JsonElement>? = null,
    @SerialName("queue_held") val queueHeld: Boolean? = null,
    val running: Boolean? = null,
    // Full settings-snapshot fields (absent from the lean runtime frame).
    val source: String? = null,
    val model: String? = null,
    val provider: String? = null,
    @SerialName("api_mode") val apiMode: String? = null,
    @SerialName("approval_mode") val approvalMode: String? = null,
    val archived: Boolean? = null,
    val cwd: String? = null,
    @SerialName("model_config") val modelConfig: JsonElement? = null,
    @SerialName("credential_hint") val credentialHint: String? = null,
    @SerialName("launch_request") val launchRequest: JsonElement? = null,
    val title: String? = null,
    @SerialName("started_at") val startedAt: Double? = null,
    @SerialName("last_active_at") val lastActiveAt: Double? = null,
    val lazy: Boolean? = null,
    val fast: Boolean? = null,
    val yolo: Boolean? = null,
    @SerialName("tool_count") val toolCount: Int? = null,
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
    @SerialName("reasoning_effort_wire") val reasoningEffortWire: String? = null,
    @SerialName("profile_id") val profileId: String? = null,
    @SerialName("profile_name") val profileName: String? = null,
    @SerialName("terminal_backend") val terminalBackend: String? = null,
    @SerialName("service_tier") val serviceTier: String? = null,
)

/** Typed decoders for the snapshot/replay payloads; callers keep the raw map for compatibility. */
object EventPayloads {
    fun decodeGatewayReady(payload: Map<String, Any?>?): GatewayReadyPayload? = decodeEvent(payload)

    fun decodeSessionInfo(payload: Map<String, Any?>?): SessionInfoPayload? = decodeEvent(payload)

    fun decodeReplayEvent(element: JsonElement): CanonicalReplayEvent? =
        try {
            HermesJson.instance.decodeFromJsonElement<CanonicalReplayEvent>(element)
        } catch (_: Exception) {
            null
        }

    fun decodeReplayResult(result: Any?): SessionEventsSinceResult? {
        val element = result.toContractElement() as? JsonObject ?: return null
        return try {
            HermesJson.instance.decodeFromJsonElement<SessionEventsSinceResult>(element)
        } catch (_: Exception) {
            null
        }
    }

    private inline fun <reified T> decodeEvent(payload: Map<String, Any?>?): T? {
        if (payload.isNullOrEmpty()) return null
        val element = payload.toContractElement()
        return try {
            HermesJson.instance.decodeFromJsonElement<T>(element)
        } catch (_: Exception) {
            null
        }
    }
}
