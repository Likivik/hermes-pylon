package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.CreateCronJobRequest
import com.m57.hermescontrol.data.model.UpdateCronJobRequest
import com.m57.hermescontrol.data.remote.generated.CreateCronJobApiCronJobsPostResponse
import com.m57.hermescontrol.data.remote.generated.CronJobCreate
import com.m57.hermescontrol.data.remote.generated.CronJobUpdate
import com.m57.hermescontrol.data.remote.generated.GetCronJobApiCronJobsJobIdGetResponse
import com.m57.hermescontrol.data.remote.generated.ListCronJobsApiCronJobsGetResponseItem
import com.m57.hermescontrol.data.remote.generated.UpdateCronJobApiCronJobsJobIdPutResponse
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CronWireMappingTest {
    @Test
    fun get_wire_response_maps_to_domain() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetCronJobApiCronJobsJobIdGetResponse.serializer(),
                """
                {
                  "id":"job-1","name":"daily-digest","prompt":"Summarise yesterday.",
                  "skills":["digest"],"skill":null,"model":null,"provider":null,"base_url":null,
                  "script":null,"no_agent":false,"monitor_script":"check.sh","monitor_url":null,
                  "monitor_state":null,"context_from":["parent"],"schedule":{"kind":"cron","expr":"0 9 * * *","display":"0 9 * * *"},
                  "schedule_display":"0 9 * * *","repeat":{"times":3,"completed":1},"enabled":true,"state":"scheduled",
                  "paused_at":null,"paused_reason":null,"created_at":"2026-01-01T00:00:00Z",
                  "next_run_at":"2026-01-02T00:00:00Z","last_run_at":"2026-01-01T09:00:00Z",
                  "last_status":"ok","last_run_status":"ok","last_error":null,"last_delivery_error":null,
                  "last_delivery_unverified":null,"last_failure":null,"last_fire_error":{"at":"2026-01-01T08:00:00Z","detail":"boom"},
                  "failure_streak":2,"deliver":"local","origin":null,"enabled_toolsets":["shell"],
                  "workdir":"/tmp","profile":"default","profile_name":"default","hermes_home":"/opt/data",
                  "is_default_profile":true,"scheduler_heartbeat_age_s":1.5,"next_run":"also-iso",
                  "latest_execution":{"id":"exec-1"},"live_execution":null,"fire_claim":null,
                  "last_run_silent":true,"canonical_completions":["hash-1"]
                }
                """.trimIndent(),
            )

        val domain = wire.toDomain()

        assertEquals("job-1", domain.id)
        assertEquals("daily-digest", domain.name)
        assertEquals("0 9 * * *", domain.scheduleText)
        assertEquals("ok", domain.lastRunStatus)
        assertEquals("also-iso", domain.nextRunTime)
        assertEquals(listOf("digest"), domain.skills)
        assertEquals(listOf("parent"), domain.context_from)
        assertEquals(listOf("shell"), domain.enabled_toolsets)
        assertEquals("check.sh", domain.monitorSource)
        assertEquals(3, domain.repeat?.times)
        assertEquals(1, domain.repeat?.completed)
        assertEquals("boom", domain.last_fire_error?.detail)
        assertEquals("2026-01-01T08:00:00Z", domain.last_fire_error?.at)
        assertEquals(2, domain.failure_streak)
        assertEquals("hash-1", domain.canonical_completions?.single())
        assertTrue(domain.last_run_silent == true)
        assertEquals("exec-1", domain.latest_execution?.jsonObject?.get("id")?.let { (it as? JsonPrimitive)?.content })
    }

    @Test
    fun list_item_wire_response_maps_to_domain() {
        val wire =
            HermesJson.instance.decodeFromString(
                ListCronJobsApiCronJobsGetResponseItem.serializer(),
                """
                {"id":"job-2","name":"backup","schedule":{"kind":"cron","expr":"0 1 * * *","display":"0 1 * * *"},
                 "schedule_display":"0 1 * * *","last_run_status":"failed"}
                """.trimIndent(),
            )

        val domain = wire.toDomain()

        assertEquals("job-2", domain.id)
        assertEquals("0 1 * * *", domain.scheduleText)
        assertEquals("failed", domain.lastRunStatus)
        assertNull(domain.last_fire_error)
        assertNull(domain.repeat)
    }

    @Test
    fun create_and_update_responses_map_like_get() {
        val create =
            HermesJson.instance.decodeFromString(
                CreateCronJobApiCronJobsPostResponse.serializer(),
                """
                {"id":"job-3","name":"created","schedule":{"kind":"cron","expr":"* * * * *","display":"* * * * *"}}
                """.trimIndent(),
            )
        val update =
            HermesJson.instance.decodeFromString(
                UpdateCronJobApiCronJobsJobIdPutResponse.serializer(),
                """
                {"id":"job-4","name":"updated","schedule":{"kind":"cron","expr":"*/5 * * * *","display":"*/5 * * * *"}}
                """.trimIndent(),
            )

        assertEquals("job-3", create.toDomain().id)
        assertEquals("created", create.toDomain().name)
        assertEquals("job-4", update.toDomain().id)
        assertEquals("updated", update.toDomain().name)
        assertNotNull(create.toDomain().schedule)
    }

    @Test
    fun create_request_maps_to_generated_wire_dto() {
        val wire =
            CreateCronJobRequest(
                name = "backup",
                schedule = "0 1 * * *",
                prompt = "Run backup",
                deliver = "local",
                skills = listOf("backup"),
                model = "m",
                provider = "p",
                base_url = "https://example.invalid",
                script = "run.sh",
                context_from = listOf("parent"),
                enabled_toolsets = listOf("shell"),
                workdir = "/work",
                no_agent = true,
                repeat = 4,
                monitor_script = "monitor.sh",
                monitor_url = "https://monitor.invalid",
            ).toWire()

        val encoded = HermesJson.instance.encodeToString(CronJobCreate.serializer(), wire)

        assertTrue("\"name\":\"backup\"" in encoded)
        assertTrue("\"schedule\":\"0 1 * * *\"" in encoded)
        assertTrue("\"repeat\":4" in encoded)
        assertTrue("\"context_from\":[\"parent\"]" in encoded)
        assertTrue("\"monitor_script\":\"monitor.sh\"" in encoded)
        assertTrue("\"no_agent\":true" in encoded)
    }

    @Test
    fun update_request_maps_updates_object() {
        val wire =
            UpdateCronJobRequest(
                updates = mapOf("name" to JsonPrimitive("renamed"), "enabled" to JsonPrimitive(false)),
            ).toWire()

        val encoded =
            HermesJson.instance.encodeToString(CronJobUpdate.serializer(), wire)

        assertEquals(
            2,
            HermesJson.instance.parseToJsonElement(encoded).jsonObject.getValue("updates").jsonObject.size,
        )
    }

    @Test
    fun cron_wire_keeps_nested_and_partial_fire_error() {
        val nested =
            HermesJson.instance.decodeFromString(
                GetCronJobApiCronJobsJobIdGetResponse.serializer(),
                """{"id":"job-fire","name":"digest","last_fire_error":{"at":"2026-08-18T09:00:00Z","detail":"down"}}""",
            ).toDomain()
        val partial =
            HermesJson.instance.decodeFromString(
                GetCronJobApiCronJobsJobIdGetResponse.serializer(),
                """{"id":"job-partial","name":"partial","last_fire_error":{"detail":"offline"}}""",
            ).toDomain()

        assertEquals("2026-08-18T09:00:00Z", nested.last_fire_error?.at)
        assertEquals("down", nested.last_fire_error?.detail)
        assertNull(partial.last_fire_error?.at)
        assertEquals("offline", partial.last_fire_error?.detail)
    }

    @Test
    fun missing_required_cron_wire_fields_fail_at_the_generated_boundary() {
        val json = HermesJson.instance
        assertFailsWith<SerializationException> {
            json.decodeFromString(GetCronJobApiCronJobsJobIdGetResponse.serializer(), "{}")
        }
        assertFailsWith<SerializationException> {
            json.decodeFromString(
                ListCronJobsApiCronJobsGetResponseItem.serializer(),
                """{"schedule":"* * * * *"}""",
            )
        }
    }
}
