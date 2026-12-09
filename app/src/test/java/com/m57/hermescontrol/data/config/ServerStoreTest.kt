package com.m57.hermescontrol.data.config

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okio.buffer
import okio.sink
import okio.source
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class ServerStoreTest {
    @Test
    fun testDefaultValues() {
        val state = ServerStoreState()
        assertEquals("127.0.0.1", state.host)
        assertEquals(9119, state.port)
        assertTrue(state.autoReconnect)
        assertEquals("token", state.wsAuthParam)
        assertTrue(state.connectionProfiles.isEmpty())
        assertNull(state.selectedGatewayId)
        assertEquals(1.0f, state.chatFontScale)
        assertFalse(state.useDynamicColors)
    }

    @Test
    fun `explicit dynamic color choice survives serialization`() =
        runTest {
            val output = ByteArrayOutputStream()
            output.sink().buffer().use { ServerStoreSerializer.writeTo(ServerStoreState(useDynamicColors = true), it) }

            val restored = ServerStoreSerializer.readFrom(ByteArrayInputStream(output.toByteArray()).source().buffer())

            assertTrue(restored.useDynamicColors)
        }

    @Test
    fun `chat font scale survives serialization round trip and defaults for legacy state`() =
        runTest {
            val output = ByteArrayOutputStream()
            output.sink().buffer().use { ServerStoreSerializer.writeTo(ServerStoreState(chatFontScale = 1.3f), it) }

            val restored = ServerStoreSerializer.readFrom(ByteArrayInputStream(output.toByteArray()).source().buffer())
            val legacy =
                ServerStoreSerializer.readFrom(
                    ByteArrayInputStream("{\"host\":\"127.0.0.1\"}".toByteArray()).source().buffer(),
                )

            assertEquals(1.3f, restored.chatFontScale)
            assertEquals(1.0f, legacy.chatFontScale)
        }

    @Test
    fun testPureOps_addOrUpdate() {
        val state = ServerStoreState()
        val profile = GatewayInstance(id = "1", name = "Test", host = "10.0.0.1", port = 8080)

        val newState = state.addOrUpdate(profile)
        assertEquals(1, newState.connectionProfiles.size)
        assertEquals(profile, newState.connectionProfiles[0])

        // Replace
        val updatedProfile = profile.copy(host = "10.0.0.2")
        val finalState = newState.addOrUpdate(updatedProfile)
        assertEquals(1, finalState.connectionProfiles.size)
        assertEquals("10.0.0.2", finalState.connectionProfiles[0].host)
    }

    @Test
    fun testPureOps_selfHealed() {
        // Test orphaned selected profile ID
        val state =
            ServerStoreState(
                connectionProfiles = emptyList(),
                selectedGatewayId = "orphaned-id",
            )
        val healed = state.selfHealed()
        assertNull(healed.selectedGatewayId)
    }

    @Test
    fun testResolvedHostAndPort() {
        val profile = GatewayInstance(id = "prof-1", name = "Custom", host = "10.0.0.5", port = 8000)
        val state =
            ServerStoreState(
                host = "127.0.0.1",
                port = 9119,
                connectionProfiles = listOf(profile),
                selectedGatewayId = "prof-1",
            )

        assertEquals("10.0.0.5", state.resolvedHost)
        assertEquals(8000, state.resolvedPort)

        // Unselected
        val unselectedState = state.copy(selectedGatewayId = null)
        assertEquals("127.0.0.1", unselectedState.resolvedHost)
        assertEquals(9119, unselectedState.resolvedPort)
    }

    @Test
    fun `pinned session IDs persist by profile`() =
        runTest {
            val expected =
                mapOf(
                    "default" to listOf("root-a", "root-b"),
                    "remote" to listOf("root-c"),
                )
            val output = ByteArrayOutputStream()

            output.sink().buffer().use {
                ServerStoreSerializer.writeTo(
                    ServerStoreState(pinnedSessionIdsByProfile = expected),
                    it,
                )
            }
            val restored =
                ServerStoreSerializer.readFrom(
                    ByteArrayInputStream(output.toByteArray()).source().buffer(),
                )

            assertEquals(expected, restored.pinnedSessionIdsByProfile)
        }

    @Test
    fun `legacy state defaults to no pinned sessions`() =
        runTest {
            val restored =
                ServerStoreSerializer.readFrom(
                    ByteArrayInputStream("{\"host\":\"127.0.0.1\"}".toByteArray()).source().buffer(),
                )

            assertTrue(restored.pinnedSessionIdsByProfile.isEmpty())
        }
}
