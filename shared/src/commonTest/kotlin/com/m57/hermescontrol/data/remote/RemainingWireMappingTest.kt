package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.CuratorResponse
import com.m57.hermescontrol.data.model.Toolset
import com.m57.hermescontrol.data.remote.generated.GetCuratorStatusApiCuratorGetResponse
import com.m57.hermescontrol.data.remote.generated.GetToolsetsApiToolsToolsetsGetResponseItem
import com.m57.hermescontrol.data.remote.generated.ListWebhooksApiWebhooksGetResponse
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RemainingWireMappingTest {
    @Test
    fun curator_wire_response_reads_legacy_json_string_and_whole_double() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetCuratorStatusApiCuratorGetResponse.serializer(),
                """{"enabled":true,"last_run_at":"2026-01-01T00:00:00Z","min_idle_hours":24.0}""",
            )

        val domain = wire.toCuratorDomain()

        assertEquals(CuratorResponse(enabled = true, last_run_at = "2026-01-01T00:00:00Z", min_idle_hours = 24), domain)
    }

    @Test
    fun webhooks_wire_response_maps_open_skills_array() {
        val wire =
            HermesJson.instance.decodeFromString(
                ListWebhooksApiWebhooksGetResponse.serializer(),
                """
                {
                  "enabled": true,
                  "subscriptions": [{
                    "name": "hook",
                    "url": "https://example.test/hook",
                    "skills": ["weather", "calendar"]
                  }]
                }
                """.trimIndent(),
            )

        val domain = wire.toWebhooksDomain()

        assertEquals(listOf("weather", "calendar"), domain.subscriptions?.single()?.skills)
    }

    @Test
    fun toolset_missing_required_name_fails_at_mapper_boundary() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetToolsetsApiToolsToolsetsGetResponseItem.serializer(),
                """{"enabled":true}""",
            )

        assertFailsWith<SerializationException> { wire.toToolsetDomain() }
    }

    @Test
    fun toolset_maps_required_fields_and_ignores_unknown_keys() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetToolsetsApiToolsToolsetsGetResponseItem.serializer(),
                """{"name":"t1","enabled":true,"future_field":1}""",
            )

        assertEquals(Toolset(name = "t1", enabled = true), wire.toToolsetDomain())
    }
}
