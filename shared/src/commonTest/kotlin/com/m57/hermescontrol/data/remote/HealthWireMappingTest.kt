package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.remote.generated.GetHealthApiHealthGetResponse
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HealthWireMappingTest {
    @Test
    fun health_wire_response_maps_to_domain() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetHealthApiHealthGetResponse.serializer(),
                """
                {
                  "ok": true,
                  "version": "1.0.8",
                  "displayVersion": "1.0.8",
                  "commit": "abc123",
                  "auth_required": true
                }
                """.trimIndent(),
            )

        val domain = wire.toDomain()

        assertEquals(
            HealthResponse(
                ok = true,
                version = "1.0.8",
                commit = "abc123",
                authRequired = true,
            ),
            domain,
        )
    }

    @Test
    fun health_wire_response_ignores_display_version() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetHealthApiHealthGetResponse.serializer(),
                """{"ok":true,"displayVersion":"1.0.8"}""",
            )

        assertEquals(HealthResponse(ok = true), wire.toDomain())
    }

    @Test
    fun malformed_health_json_fails_at_generated_boundary() {
        assertFailsWith<SerializationException> {
            HermesJson.instance.decodeFromString(
                GetHealthApiHealthGetResponse.serializer(),
                """{"ok":""",
            )
        }
    }
}
