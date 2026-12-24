package com.m57.hermescontrol.data.config

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class ComposerSendModeSerializationTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun old_blob_without_field_reads_default() {
        val decoded = json.decodeFromString(ServerStoreState.serializer(), """{"host":"127.0.0.1"}""")
        assertEquals(ComposerSendMode.ENTER_SENDS, decoded.toChatPrefs().sendMode)
    }

    @Test
    fun unknown_mode_name_falls_back_to_enter_sends() {
        val decoded =
            json.decodeFromString(
                ServerStoreState.serializer(),
                """{"host":"127.0.0.1","composerSendMode":"SOMETHING_NEW"}""",
            )
        assertEquals(ComposerSendMode.ENTER_SENDS, decoded.composerSendMode)
    }
}
