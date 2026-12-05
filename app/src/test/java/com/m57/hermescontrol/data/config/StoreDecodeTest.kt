package com.m57.hermescontrol.data.config

import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Test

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

            assertEquals("the rest of the stored state must survive", "https://keep.example", state.baseUrl)
            assertEquals(ChatItemVisibility.COLLAPSED, state.reasoningVisibility)
        }

    @Test
    fun `a known value is decoded, not coerced`() =
        runBlocking {
            val json = """{"baseUrl":"https://keep.example","toolVisibility":"HIDDEN"}"""

            val state = ServerStoreSerializer.readFrom(Buffer().writeUtf8(json))

            assertEquals(ChatItemVisibility.HIDDEN, state.toolVisibility)
        }
}
