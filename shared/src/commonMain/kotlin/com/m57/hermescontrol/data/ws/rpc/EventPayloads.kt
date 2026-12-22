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

/** Typed decoders for the snapshot/replay payloads; callers keep the raw map for compatibility. */
object EventPayloads {
    fun decodeGatewayReady(payload: Map<String, Any?>?): GatewayReadyPayload? = decodeEvent(payload)

    fun decodeSessionInfo(payload: Map<String, Any?>?): SessionLiveInfo? = decodeEvent(payload)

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
