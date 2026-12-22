package com.m57.hermescontrol.data.model
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class CronJobRepeat(
    val times: Int? = null,
    val completed: Int = 0,
)

@Serializable
data class CronJobFireError(
    val at: String? = null,
    val detail: String? = null,
)

@Serializable
data class CronJob(
    val id: String,
    val name: String,
    val schedule: JsonElement? = null,
    val state: String? = null,
    val last_run_status: String? = null,
    val next_run: String? = null,
    val schedule_display: String? = null,
    val last_status: String? = null,
    val next_run_at: String? = null,
    val last_run_at: String? = null,
    val last_error: String? = null,
    val last_delivery_error: String? = null,
    val last_fire_error: CronJobFireError? = null,
    // Full editor fields — all optional with defaults for backward compat
    val enabled: Boolean? = null,
    val prompt: String? = null,
    val deliver: String? = null,
    val skills: List<String>? = null,
    val model: String? = null,
    val provider: String? = null,
    val base_url: String? = null,
    val script: String? = null,
    val context_from: List<String>? = null,
    val enabled_toolsets: List<String>? = null,
    val workdir: String? = null,
    val no_agent: Boolean? = null,
    val repeat: CronJobRepeat? = null,
    val monitor_script: String? = null,
    val monitor_url: String? = null,
    val skill: String? = null,
    val monitor_state: JsonElement? = null,
    val paused_at: String? = null,
    val paused_reason: String? = null,
    val created_at: String? = null,
    val last_delivery_unverified: JsonElement? = null,
    val last_failure: JsonElement? = null,
    val failure_streak: Int? = null,
    val origin: JsonElement? = null,
    val profile: String? = null,
    val profile_name: String? = null,
    val hermes_home: String? = null,
    val is_default_profile: Boolean? = null,
    val scheduler_heartbeat_age_s: Double? = null,
    val latest_execution: JsonElement? = null,
    val live_execution: JsonElement? = null,
    val fire_claim: JsonElement? = null,
    val last_run_silent: Boolean? = null,
    val canonical_completions: List<String>? = null,
) {
    val scheduleText: String
        get() =
            when (schedule) {
                is JsonPrimitive -> schedule.content
                is JsonObject -> (schedule["display"] as? JsonPrimitive)?.content ?: schedule_display ?: ""
                else -> schedule_display ?: ""
            }

    val lastRunStatus: String
        get() = last_run_status ?: last_status ?: ""

    val nextRunTime: String
        get() = next_run ?: next_run_at ?: ""

    val monitorSource: String?
        get() = monitor_script ?: monitor_url
}
