package com.m57.hermescontrol.data.model
import com.m57.hermescontrol.util.HermesLog
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.decodeFromJsonElement

private const val TAG = "StatusResponse"

@Serializable
data class StatusResponse(
    val version: String? = null,
    val gateway_running: Boolean? = null,
    val active_sessions: Int? = null,
    val auth_required: Boolean? = null,
    val gateway_platforms: Map<String, PlatformStatus?>? = null,
    @Serializable(with = NullableMemoryPressureStatusSerializer::class)
    val memory: MemoryPressureStatus? = null,
    @Serializable(with = NullableDiskPressureStatusSerializer::class)
    val disk: DiskPressureStatus? = null,
    val release_date: String? = null,
    val import_keep_host: Int? = null,
    val import_operations: Int? = null,
    val profile_import: Int? = null,
    val config_version: Int? = null,
    val latest_config_version: Int? = null,
    val can_update_hermes: Boolean? = null,
    val gateway_state: String? = null,
    val gateway_exit_reason: String? = null,
    val gateway_updated_at: String? = null,
    val gateway_heartbeat_stale_s: JsonElement? = null,
    val gateway_shared_with: List<String>? = null,
    val active_agents: Int? = null,
    val gateway_busy: Boolean? = null,
    val gateway_drainable: Boolean? = null,
    val restart_drain_timeout: Double? = null,
    val auth_providers: JsonElement? = null,
    val auth_flows: JsonElement? = null,
    val peer_access: Int? = null,
    val nous_session_valid: String? = null,
    val install_id: String? = null,
    val config_unset: JsonElement? = null,
    val config_file_tooling: Boolean? = null,
    val real_browser_profile: Boolean? = null,
    val real_browser_profile_blocker: String? = null,
    val fs_rename: Boolean? = null,
    val components: JsonElement? = null,
    val overall: String? = null,
    val profiles: JsonElement? = null,
    val parked_profiles: JsonElement? = null,
    val isolated_profile: JsonElement? = null,
    val gateway_mode: String? = null,
    val multiplex_standalone_reason: JsonElement? = null,
)

@Serializable
data class PlatformStatus(
    val state: String? = null,
    val error_code: String? = null,
)

/**
 * Host memory-pressure rollup from `GET /api/status` (backend NS-656).
 * Advisory only — deliberately NOT folded into the endpoint's `overall`
 * verdict. `pressure` is `ok` | `elevated` | `critical` | `unknown`;
 * `unknown` means the sample could not be read (or is stale), NOT "fine".
 */
@Serializable
data class MemoryPressureStatus(
    val pressure: String? = null,
    val gateway_rss_mb: Int? = null,
    val system_total_mb: Int? = null,
    val system_available_mb: Int? = null,
    val swap_used_mb: Int? = null,
    val sampled_at: String? = null,
    val last_boot_unclean: Boolean? = null,
    val last_boot_suspected_oom: Boolean? = null,
    val boot_id: String? = null,
)

/**
 * Host disk-usage rollup from `GET /api/status` (backend NS-656).
 * Same advisory semantics as [MemoryPressureStatus]: coarse MB numbers
 * plus a `pressure` enum, never a liveness verdict.
 */
@Serializable
data class DiskPressureStatus(
    val pressure: String? = null,
    val total_mb: Int? = null,
    val free_mb: Int? = null,
    val used_percent: Double? = null,
)

fun normalizePressureValue(value: String?): String? =
    when (val normalized = value?.trim()?.lowercase()) {
        null -> null
        "ok", "elevated", "critical", "unknown" -> normalized
        else -> "unknown"
    }

object NullableMemoryPressureStatusSerializer : KSerializer<MemoryPressureStatus?> {
    private val delegate = MemoryPressureStatus.serializer().nullable
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): MemoryPressureStatus? {
        if (decoder !is JsonDecoder) return delegate.deserialize(decoder)
        val element = decoder.decodeJsonElement()
        if (element is JsonNull) return null
        return runCatching {
            decoder.json.decodeFromJsonElement(MemoryPressureStatus.serializer(), element)
        }.map { value -> value.copy(pressure = normalizePressureValue(value.pressure)) }
            .onFailure {
                HermesLog.w(
                    TAG,
                    "memory pressure is unreadable (${it::class.simpleName}); reporting unknown",
                )
            }
            .getOrElse { MemoryPressureStatus(pressure = "unknown") }
    }

    override fun serialize(
        encoder: Encoder,
        value: MemoryPressureStatus?,
    ) = delegate.serialize(encoder, value)
}

object NullableDiskPressureStatusSerializer : KSerializer<DiskPressureStatus?> {
    private val delegate = DiskPressureStatus.serializer().nullable
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): DiskPressureStatus? {
        if (decoder !is JsonDecoder) return delegate.deserialize(decoder)
        val element = decoder.decodeJsonElement()
        if (element is JsonNull) return null
        return runCatching {
            decoder.json.decodeFromJsonElement(DiskPressureStatus.serializer(), element)
        }.map { value -> value.copy(pressure = normalizePressureValue(value.pressure)) }
            .onFailure { HermesLog.w(TAG, "disk pressure is unreadable (${it::class.simpleName}); reporting unknown") }
            .getOrElse { DiskPressureStatus(pressure = "unknown") }
    }

    override fun serialize(
        encoder: Encoder,
        value: DiskPressureStatus?,
    ) = delegate.serialize(encoder, value)
}
