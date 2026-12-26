package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.LogResponse
import com.m57.hermescontrol.data.remote.generated.GetLogsApiLogsGetResponse
import kotlin.test.Test
import kotlin.test.assertEquals

class LogsWireMappingTest {
    @Test
    fun logs_wire_response_maps_to_domain() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetLogsApiLogsGetResponse.serializer(),
                """{"file":"agent","lines":["one","two"]}""",
            )

        val domain = wire.toDomain()

        assertEquals(LogResponse(lines = listOf("one", "two")), domain)
    }

    @Test
    fun logs_wire_response_without_lines_maps_to_null_lines() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetLogsApiLogsGetResponse.serializer(),
                """{"file":"agent"}""",
            )

        assertEquals(LogResponse(lines = null), wire.toDomain())
    }

    @Test
    fun logs_wire_response_ignores_unknown_keys() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetLogsApiLogsGetResponse.serializer(),
                """{"file":"agent","lines":["one"],"future_field":7}""",
            )

        assertEquals(LogResponse(lines = listOf("one")), wire.toDomain())
    }
}
