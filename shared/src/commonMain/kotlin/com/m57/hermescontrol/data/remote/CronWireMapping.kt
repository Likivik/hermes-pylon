package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.CreateCronJobRequest
import com.m57.hermescontrol.data.model.CronJob
import com.m57.hermescontrol.data.model.CronJobFireError
import com.m57.hermescontrol.data.model.CronJobRepeat
import com.m57.hermescontrol.data.model.UpdateCronJobRequest
import com.m57.hermescontrol.data.remote.generated.CreateCronJobApiCronJobsPostResponse
import com.m57.hermescontrol.data.remote.generated.CronJobCreate
import com.m57.hermescontrol.data.remote.generated.CronJobUpdate
import com.m57.hermescontrol.data.remote.generated.GetCronJobApiCronJobsJobIdGetResponse
import com.m57.hermescontrol.data.remote.generated.ListCronJobsApiCronJobsGetResponseItem
import com.m57.hermescontrol.data.remote.generated.UpdateCronJobApiCronJobsJobIdPutResponse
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

/** Explicit wire → domain boundary for cron HTTP responses. */
internal fun ListCronJobsApiCronJobsGetResponseItem.toDomain(): CronJob =
    cronJobFromWire(encodeWire(ListCronJobsApiCronJobsGetResponseItem.serializer(), this))

internal fun GetCronJobApiCronJobsJobIdGetResponse.toDomain(): CronJob =
    cronJobFromWire(encodeWire(GetCronJobApiCronJobsJobIdGetResponse.serializer(), this))

internal fun CreateCronJobApiCronJobsPostResponse.toDomain(): CronJob =
    cronJobFromWire(encodeWire(CreateCronJobApiCronJobsPostResponse.serializer(), this))

internal fun UpdateCronJobApiCronJobsJobIdPutResponse.toDomain(): CronJob =
    cronJobFromWire(encodeWire(UpdateCronJobApiCronJobsJobIdPutResponse.serializer(), this))

/** Explicit domain → wire boundary for cron HTTP requests. */
internal fun CreateCronJobRequest.toWire(): CronJobCreate =
    CronJobCreate(
        prompt = prompt,
        schedule = schedule,
        name = name,
        deliver = deliver,
        repeat = repeat?.let(::JsonPrimitive),
        skills = skills,
        model = model,
        provider = provider,
        baseUrl = base_url,
        script = script,
        contextFrom = context_from?.let { values -> JsonArray(values.map(::JsonPrimitive)) },
        enabledToolsets = enabled_toolsets,
        workdir = workdir,
        noAgent = no_agent,
        monitorScript = monitor_script,
        monitorUrl = monitor_url,
    )

internal fun UpdateCronJobRequest.toWire(): CronJobUpdate = CronJobUpdate(updates = JsonObject(updates))

private fun <T> encodeWire(
    serializer: KSerializer<T>,
    value: T,
): JsonObject = HermesJson.instance.encodeToJsonElement(serializer, value).jsonObject

private fun cronJobFromWire(wire: JsonObject): CronJob =
    CronJob(
        id = wire.wireString("id").orEmpty(),
        name = wire.wireString("name").orEmpty(),
        schedule = wire["schedule"].asWireJson(),
        state = wire.wireString("state"),
        last_run_status = wire.wireString("last_run_status"),
        next_run = wire.wireString("next_run"),
        schedule_display = wire.wireString("schedule_display"),
        last_status = wire.wireString("last_status"),
        next_run_at = wire.wireString("next_run_at"),
        last_run_at = wire.wireString("last_run_at"),
        last_error = wire.wireString("last_error"),
        last_delivery_error = wire.wireString("last_delivery_error"),
        last_fire_error =
            (wire["last_fire_error"] as? JsonObject)?.let {
                CronJobFireError(at = it.wireString("at"), detail = it.wireString("detail"))
            },
        enabled = wire.wireBool("enabled"),
        prompt = wire.wireString("prompt"),
        deliver = wire.wireString("deliver"),
        skills = wire.wireStringList("skills"),
        model = wire.wireString("model"),
        provider = wire.wireString("provider"),
        base_url = wire.wireString("base_url"),
        script = wire.wireString("script"),
        context_from = wire.wireStringList("context_from"),
        enabled_toolsets = wire.wireStringList("enabled_toolsets"),
        workdir = wire.wireString("workdir"),
        no_agent = wire.wireBool("no_agent"),
        repeat =
            (wire["repeat"] as? JsonObject)?.let {
                CronJobRepeat(times = it.wireInt("times"), completed = it.wireInt("completed") ?: 0)
            },
        monitor_script = wire.wireString("monitor_script"),
        monitor_url = wire.wireString("monitor_url"),
        skill = wire.wireString("skill"),
        monitor_state = wire["monitor_state"].asWireJson(),
        paused_at = wire.wireString("paused_at"),
        paused_reason = wire.wireString("paused_reason"),
        created_at = wire.wireString("created_at"),
        last_delivery_unverified = wire["last_delivery_unverified"].asWireJson(),
        last_failure = wire["last_failure"].asWireJson(),
        failure_streak = wire.wireInt("failure_streak"),
        origin = wire["origin"].asWireJson(),
        profile = wire.wireString("profile"),
        profile_name = wire.wireString("profile_name"),
        hermes_home = wire.wireString("hermes_home"),
        is_default_profile = wire.wireBool("is_default_profile"),
        scheduler_heartbeat_age_s = wire.wireDouble("scheduler_heartbeat_age_s"),
        latest_execution = wire["latest_execution"].asWireJson(),
        live_execution = wire["live_execution"].asWireJson(),
        fire_claim = wire["fire_claim"].asWireJson(),
        last_run_silent = wire.wireBool("last_run_silent"),
        canonical_completions = wire.wireStringList("canonical_completions"),
    )

private fun JsonObject.wireString(key: String): String? = this[key].asWireString()

private fun JsonObject.wireInt(key: String): Int? = this[key].asWireInt()

private fun JsonObject.wireDouble(key: String): Double? = this[key].asWireDouble()

private fun JsonObject.wireBool(key: String): Boolean? = this[key].asWireBool()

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

private fun JsonElement?.asWireJson(): JsonElement? = this?.takeUnless { it is JsonNull }
