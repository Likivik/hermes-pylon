package com.m57.hermescontrol.data.config

import com.m57.hermescontrol.data.theme.ThemePreference
import com.m57.hermescontrol.data.theme.ThemePreset
import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * What a stored blob written by a *newer* build does to this build.
 *
 * The store's own fail-safe is `ServerStoreSerializer.defaultValue`, so any decode error costs the
 * user their base URL, profiles and pinned models — not just the offending field.
 */
class StoreDecodeTest {
    @Test
    fun `an unknown visibility name does not reset the rest of the store`() =
        runBlocking {
            val json = """{"baseUrl":"https://keep.example","reasoningVisibility":"SOMETHING_NEWER"}"""

            val state = ServerStoreSerializer.readFrom(Buffer().writeUtf8(json))

            assertEquals("https://keep.example", state.baseUrl, "the rest of the stored state must survive")
            assertEquals(ChatItemVisibility.COLLAPSED, state.reasoningVisibility)
        }

    @Test
    fun `an unknown theme preference does not reset the rest of the store`() =
        runBlocking {
            val json = """{"baseUrl":"https://keep.example","themePreference":"FUTURE_THEME"}"""

            val state = ServerStoreSerializer.readFrom(Buffer().writeUtf8(json))

            assertEquals("https://keep.example", state.baseUrl)
            assertEquals(ThemePreference.SYSTEM, state.themePreference)
        }

    @Test
    fun `an unknown theme preset does not reset the rest of the store`() =
        runBlocking {
            val json = """{"baseUrl":"https://keep.example","themePreset":"FUTURE_PRESET"}"""

            val state = ServerStoreSerializer.readFrom(Buffer().writeUtf8(json))

            assertEquals("https://keep.example", state.baseUrl)
            assertEquals(ThemePreset.DEFAULT, state.themePreset)
        }

    @Test
    fun `a known value is decoded, not coerced`() =
        runBlocking {
            val json = """{"baseUrl":"https://keep.example","toolVisibility":"HIDDEN"}"""

            val state = ServerStoreSerializer.readFrom(Buffer().writeUtf8(json))

            assertEquals(ChatItemVisibility.HIDDEN, state.toolVisibility)
        }
}
