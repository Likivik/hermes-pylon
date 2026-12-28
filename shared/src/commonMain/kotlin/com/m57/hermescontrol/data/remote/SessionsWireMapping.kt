package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionLatestDescendantResponse
import com.m57.hermescontrol.data.model.SessionListResponse
import com.m57.hermescontrol.data.model.SessionMessage
import com.m57.hermescontrol.data.model.SessionMessagePagination
import com.m57.hermescontrol.data.model.SessionMessagesResponse
import com.m57.hermescontrol.data.model.SessionMutationSnapshot
import com.m57.hermescontrol.data.model.SessionSearchResponse
import com.m57.hermescontrol.data.model.SessionSearchResult
import com.m57.hermescontrol.data.model.SessionStatsResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionDetailApiSessionsSessionIdGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionLatestDescendantApiSessionsSessionIdLatestDescendantGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionMessagesApiSessionsSessionIdMessagesGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionMutationSnapshotApiSessionsSessionIdMutationSnapshotGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionStatsApiSessionsStatsGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionsApiSessionsGetResponse
import com.m57.hermescontrol.data.remote.generated.SearchSessionsApiSessionsSearchGetResponse
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** Explicit wire → domain boundary for sessions HTTP responses. */
internal fun GetSessionsApiSessionsGetResponse.toDomain(): SessionListResponse {
    val wire = encodeWire(GetSessionsApiSessionsGetResponse.serializer(), this)
    val sessions = (wire["sessions"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    return SessionListResponse(
        sessions = sessions.map(::sessionInfoFromWire),
        total = wire.wireInt("total") ?: 0,
        limit = wire.wireInt("limit") ?: 0,
        offset = wire.wireInt("offset") ?: 0,
        storage = wire["storage"].asWireJson(),
    )
}

internal fun GetSessionDetailApiSessionsSessionIdGetResponse.toDomain(): SessionInfo =
    sessionInfoFromWire(encodeWire(GetSessionDetailApiSessionsSessionIdGetResponse.serializer(), this))

internal fun GetSessionMessagesApiSessionsSessionIdMessagesGetResponse.toDomain(): SessionMessagesResponse {
    val wire = encodeWire(GetSessionMessagesApiSessionsSessionIdMessagesGetResponse.serializer(), this)
    val messages = (wire["messages"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    val pagination = wire["pagination"] as? JsonObject
    return SessionMessagesResponse(
        session_id = wire.wireString("session_id"),
        profile = wire.wireString("profile"),
        messages = messages.map(::sessionMessageFromWire),
        pagination = pagination?.let(::sessionPaginationFromWire),
    )
}

internal fun SearchSessionsApiSessionsSearchGetResponse.toDomain(): SessionSearchResponse {
    val wire = encodeWire(SearchSessionsApiSessionsSearchGetResponse.serializer(), this)
    val results = (wire["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    return SessionSearchResponse(results = results.map(::sessionSearchResultFromWire))
}

internal fun GetSessionStatsApiSessionsStatsGetResponse.toDomain(): SessionStatsResponse {
    val wire = encodeWire(GetSessionStatsApiSessionsStatsGetResponse.serializer(), this)
    return SessionStatsResponse(
        total = wire.wireInt("total") ?: 0,
        messages = wire.wireInt("messages") ?: 0,
        active_store = wire.wireInt("active_store"),
        archived = wire.wireInt("archived"),
        by_source = wireIntMap(wire["by_source"]),
    )
}

internal fun GetSessionLatestDescendantApiSessionsSessionIdLatestDescendantGetResponse.toDomain():
    SessionLatestDescendantResponse {
    val wire =
        encodeWire(
            GetSessionLatestDescendantApiSessionsSessionIdLatestDescendantGetResponse.serializer(),
            this,
        )
    return SessionLatestDescendantResponse(
        session_id = wire.wireString("session_id").orEmpty(),
        requested_session_id = wire.wireString("requested_session_id"),
        path = wire.wireStringList("path"),
        changed = wire.wireBool("changed"),
    )
}

internal fun GetSessionMutationSnapshotApiSessionsSessionIdMutationSnapshotGetResponse.toDomain():
    SessionMutationSnapshot {
    val wire =
        encodeWire(
            GetSessionMutationSnapshotApiSessionsSessionIdMutationSnapshotGetResponse.serializer(),
            this,
        )
    return SessionMutationSnapshot(
        sessionId = wire.wireString("session_id").orEmpty(),
        exists = wire.wireBool("exists") ?: false,
        runtimeRevision = wire.wireInt("runtime_revision") ?: 0,
        runtimeGeneration = wire.wireInt("runtime_generation"),
        projectId = wire.wireString("project_id"),
    )
}

private fun sessionInfoFromWire(wire: JsonObject): SessionInfo =
    SessionInfo(
        id = wire.wireString("id").orEmpty(),
        title = wire.wireString("title"),
        created_at = wire.wireString("created_at"),
        message_count = wire.wireInt("message_count"),
        status = wire.wireString("status"),
        preview = wire.wireString("preview"),
        started_at = wire.wireDouble("started_at"),
        last_active = wire.wireDouble("last_active"),
        source = wire.wireString("source"),
        parent_session_id = wire.wireString("parent_session_id"),
        display_name = wire.wireString("display_name"),
        model = wire.wireString("model"),
        _lineage_root_id = wire.wireString("_lineage_root_id"),
        terminal_backend = wire.wireString("terminal_backend"),
        pinned = wire.wireLenientBool("pinned"),
        runtimeRevision = wire.wireInt("runtime_revision"),
        runtimeGeneration = wire.wireInt("runtime_generation"),
        created_source = wire.wireString("created_source"),
        user_id = wire.wireString("user_id"),
        session_key = wire.wireString("session_key"),
        chat_id = wire.wireString("chat_id"),
        chat_type = wire.wireString("chat_type"),
        thread_id = wire.wireString("thread_id"),
        origin_json = wire.wireString("origin_json"),
        expiry_finalized = wire.wireInt("expiry_finalized"),
        ended_at = wire["ended_at"].asWireJson(),
        end_reason = wire.wireString("end_reason"),
        tool_call_count = wire.wireInt("tool_call_count"),
        input_tokens = wire.wireInt("input_tokens"),
        output_tokens = wire.wireInt("output_tokens"),
        cache_read_tokens = wire.wireInt("cache_read_tokens"),
        cache_write_tokens = wire.wireInt("cache_write_tokens"),
        reasoning_tokens = wire.wireInt("reasoning_tokens"),
        cwd = wire.wireString("cwd"),
        model_config = wire.wireString("model_config"),
        system_prompt = wire.wireString("system_prompt"),
        system_prompt_hash = wire.wireString("system_prompt_hash"),
        git_branch = wire.wireString("git_branch"),
        git_repo_root = wire.wireString("git_repo_root"),
        git_metadata_generation = wire.wireInt("git_metadata_generation"),
        billing_provider = wire.wireString("billing_provider"),
        billing_base_url = wire.wireString("billing_base_url"),
        billing_mode = wire.wireString("billing_mode"),
        estimated_cost_usd = wire.wireDouble("estimated_cost_usd"),
        actual_cost_usd = wire.wireDouble("actual_cost_usd"),
        cost_status = wire.wireString("cost_status"),
        cost_source = wire.wireString("cost_source"),
        pricing_version = wire.wireString("pricing_version"),
        title_source = wire.wireString("title_source"),
        last_activity_at = wire.wireDouble("last_activity_at"),
        last_activity_description = wire.wireString("last_activity_description"),
        last_activity_provenance = wire.wireString("last_activity_provenance"),
        api_call_count = wire.wireInt("api_call_count"),
        handoff_state = wire.wireString("handoff_state"),
        handoff_platform = wire.wireString("handoff_platform"),
        handoff_error = wire.wireString("handoff_error"),
        compression_failure_cooldown_until = wire["compression_failure_cooldown_until"].asWireJson(),
        compression_failure_error = wire.wireString("compression_failure_error"),
        compression_fallback_streak = wire.wireInt("compression_fallback_streak"),
        compression_ineffective_count = wire.wireInt("compression_ineffective_count"),
        compression_recovery_deadline = wire["compression_recovery_deadline"].asWireJson(),
        compression_overload_streak = wire.wireInt("compression_overload_streak"),
        profile_name = wire.wireString("profile_name"),
        transport_profile = wire.wireString("transport_profile"),
        rewind_count = wire.wireInt("rewind_count"),
        archived = wire["archived"].asWireJson(),
        auto_archived = wire["auto_archived"].asWireJson(),
        hidden = wire["hidden"].asWireJson(),
        last_read_at = wire["last_read_at"].asWireJson(),
        tool_names = wire.wireString("tool_names"),
        transcript_revision = wire.wireInt("transcript_revision"),
        prompt_cache_clock = wire["prompt_cache_clock"].asWireJson(),
        project_id = wire.wireString("project_id"),
        unread = wire.wireBool("unread"),
        is_active = wire.wireBool("is_active"),
        profile = wire.wireString("profile"),
        is_default_profile = wire.wireBool("is_default_profile"),
    )

private fun sessionMessageFromWire(wire: JsonObject): SessionMessage =
    SessionMessage(
        id = wire.wireInt("id"),
        role = wire.wireString("role"),
        content = wire.wireJsonString("content"),
        timestamp = wire["timestamp"].asWireJson(),
        type = wire.wireString("type"),
        toolCallId = wire.wireString("tool_call_id"),
        toolName = wire.wireString("tool_name"),
        reasoning = wire.wireJsonString("reasoning"),
        legacyReasoningText = wire.wireJsonString("reasoning_text"),
        displayKind = wire.wireString("display_kind"),
        displayMetadata = wire["display_metadata"].asWireJson(),
        messageUid = wire.wireString("message_uid"),
    )

private fun sessionPaginationFromWire(wire: JsonObject): SessionMessagePagination =
    SessionMessagePagination(
        limit = wire.wireInt("limit"),
        offset = wire.wireInt("offset") ?: 0,
        order = wire.wireString("order"),
        returned = wire.wireInt("returned") ?: 0,
        total = wire.wireInt("total"),
        has_more = wire.wireBool("has_more"),
        next_cursor = wire.wireString("next_cursor"),
    )

private fun sessionSearchResultFromWire(wire: JsonObject): SessionSearchResult =
    SessionSearchResult(
        session_id = wire.wireString("session_id").orEmpty(),
        snippet = wire.wireString("snippet"),
        role = wire.wireString("role"),
        source = wire.wireString("source"),
        model = wire.wireString("model"),
        session_started = wire.wireDouble("session_started"),
        lineage_root = wire.wireString("lineage_root"),
    )

private fun wireIntMap(element: JsonElement?): Map<String, Int>? {
    val objectValue = element as? JsonObject ?: return null
    return objectValue.mapNotNull { (key, value) -> value.asWireInt()?.let { key to it } }.toMap()
}

private fun <T> encodeWire(
    serializer: KSerializer<T>,
    value: T,
): JsonObject = HermesJson.instance.encodeToJsonElement(serializer, value).jsonObject

private fun JsonObject.wireString(key: String): String? = this[key].asWireString()

private fun JsonObject.wireInt(key: String): Int? = this[key].asWireInt()

private fun JsonObject.wireDouble(key: String): Double? = this[key].asWireDouble()

private fun JsonObject.wireBool(key: String): Boolean? = this[key].asWireBool()

private fun JsonObject.wireLenientBool(key: String): Boolean? = this[key].asWireLenientBool()

private fun JsonObject.wireJsonString(key: String): String? = this[key].asWireJsonString()

private fun JsonObject.wireStringList(key: String): List<String>? {
    val value = this[key] as? JsonArray ?: return null
    return value.map { element -> element.asWireString().orEmpty() }
}

private fun JsonElement?.asWireString(): String? =
    when (this) {
        null, JsonNull -> null
        is JsonPrimitive -> if (isString) content else contentOrNull
        else -> null
    }

private fun JsonElement?.asWireInt(): Int? =
    when (this) {
        null, JsonNull -> null
        is JsonPrimitive -> intOrNull ?: longOrNull?.toInt() ?: doubleOrNull?.toInt()
        else -> null
    }

private fun JsonElement?.asWireDouble(): Double? =
    when (this) {
        null, JsonNull -> null
        is JsonPrimitive -> doubleOrNull ?: intOrNull?.toDouble()
        else -> null
    }

private fun JsonElement?.asWireBool(): Boolean? =
    when (this) {
        null, JsonNull -> null
        is JsonPrimitive -> booleanOrNull ?: contentOrNull?.toBooleanStrictOrNull()
        else -> null
    }

private fun JsonElement?.asWireLenientBool(): Boolean? =
    when (this) {
        null, JsonNull -> null
        is JsonPrimitive ->
            booleanOrNull
                ?: longOrNull?.let { it != 0L }
                ?: when (content.trim().lowercase()) {
                    "true", "yes", "on" -> true
                    "false", "no", "off" -> false
                    else -> null
                }
        else -> null
    }

private fun JsonElement?.asWireJsonString(): String? =
    when (this) {
        null, JsonNull -> null
        is JsonPrimitive -> if (isString) content else toString()
        else -> toString()
    }

private fun JsonElement?.asWireJson(): JsonElement? = this?.takeUnless { it is JsonNull }
