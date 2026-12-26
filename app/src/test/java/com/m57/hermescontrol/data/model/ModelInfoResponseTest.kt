package com.m57.hermescontrol.data.model

import com.m57.hermescontrol.data.remote.generated.GetModelInfoApiModelInfoGetResponse
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ModelInfoResponseTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun deserialize_readsEffectiveContextLengthAndIgnoresCapabilities() {
        val response =
            json.decodeFromString<GetModelInfoApiModelInfoGetResponse>(
                """
                {
                  "model": "gpt-5.6-sol",
                  "provider": "openai-codex",
                  "auto_context_length": 272000,
                  "config_context_length": 0,
                  "effective_context_length": 272000,
                  "capabilities": {"reasoning": true}
                }
                """.trimIndent(),
            )

        assertEquals("gpt-5.6-sol", response.model)
        assertEquals("openai-codex", response.provider)
        assertEquals(272_000L, response.autoContextLength)
        assertEquals(0L, response.configContextLength)
        assertEquals(272_000L, response.effectiveContextLength)
    }

    @Test
    fun qualifiedModel_doesNotDuplicateExistingProviderPrefix() {
        val response =
            ModelInfoResponse(
                model = "openai-codex/gpt-5.6-sol",
                provider = "openai-codex",
            )

        assertEquals("openai-codex/gpt-5.6-sol", response.qualifiedModel)
    }
}
