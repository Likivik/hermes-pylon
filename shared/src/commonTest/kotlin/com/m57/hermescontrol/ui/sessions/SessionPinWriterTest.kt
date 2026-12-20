package com.m57.hermescontrol.ui.sessions

import com.m57.hermescontrol.data.model.SessionMutationSnapshot
import com.m57.hermescontrol.data.model.SessionRenameRequest
import com.m57.hermescontrol.data.remote.GatewayResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionPinWriterTest {
    private class FakeGateway {
        var snapshot: GatewayResponse<SessionMutationSnapshot> =
            GatewayResponse.success(
                SessionMutationSnapshot(
                    sessionId = "s-1",
                    exists = true,
                    runtimeRevision = 7,
                    runtimeGeneration = 2,
                ),
            )
        var write: GatewayResponse<Unit> = GatewayResponse.success(Unit)

        val renameBodies = mutableListOf<SessionRenameRequest>()
        val snapshotProfiles = mutableListOf<String?>()

        suspend fun fetchSnapshot(
            sessionId: String,
            profile: String?,
        ): GatewayResponse<SessionMutationSnapshot> {
            assertEquals("s-1", sessionId)
            snapshotProfiles += profile
            return snapshot
        }

        suspend fun renameSession(
            sessionId: String,
            body: SessionRenameRequest,
        ): GatewayResponse<Unit> {
            assertEquals("s-1", sessionId)
            renameBodies += body
            return write
        }
    }

    @Test
    fun `pin writes use the latest snapshot and a revision-fenced sidebar patch`() =
        kotlinx.coroutines.test.runTest {
            val gateway = FakeGateway()
            val writer = SessionPinWriter(gateway::fetchSnapshot, gateway::renameSession, newRequestId = { "req-1" })

            val outcome = writer.setPinned(sessionId = "s-1", pinned = true, profile = "work")

            assertEquals(PinWriteOutcome.Committed, outcome)
            assertEquals(listOf<String?>("work"), gateway.snapshotProfiles)
            val body = gateway.renameBodies.single()
            assertEquals(true, body.pinned)
            assertEquals("req-1", body.requestId)
            assertEquals(7, body.expectedRevision)
            assertEquals(2, body.expectedGeneration)
            assertEquals("work", body.profile)
            assertNull(body.title)
            assertNull(body.archived)
        }

    @Test
    fun `a failed snapshot never reaches the write path`() =
        kotlinx.coroutines.test.runTest {
            val gateway = FakeGateway()
            gateway.snapshot = GatewayResponse.error(code = 503, failureText = "owner_unreachable")
            val writer = SessionPinWriter(gateway::fetchSnapshot, gateway::renameSession, newRequestId = { "req-1" })

            val outcome = writer.setPinned(sessionId = "s-1", pinned = false)

            assertEquals(PinWriteOutcome.Failed(503, "owner_unreachable"), outcome)
            assertTrue(gateway.renameBodies.isEmpty())
        }

    @Test
    fun `a missing session or missing generation is refused before writing`() =
        kotlinx.coroutines.test.runTest {
            val missing =
                FakeGateway().apply {
                    snapshot =
                        GatewayResponse.success(
                            SessionMutationSnapshot(sessionId = "s-1", exists = false, runtimeRevision = 0),
                        )
                }
            val noGeneration =
                FakeGateway().apply {
                    snapshot =
                        GatewayResponse.success(
                            SessionMutationSnapshot(
                                sessionId = "s-1",
                                exists = true,
                                runtimeRevision = 4,
                                runtimeGeneration = null,
                            ),
                        )
                }

            val missingOutcome =
                SessionPinWriter(missing::fetchSnapshot, missing::renameSession).setPinned("s-1", true)
            val noGenerationOutcome =
                SessionPinWriter(noGeneration::fetchSnapshot, noGeneration::renameSession).setPinned("s-1", true)

            assertEquals(PinWriteOutcome.Failed(404, "session not found"), missingOutcome)
            assertEquals(PinWriteOutcome.Failed(409, "mutation identity unavailable"), noGenerationOutcome)
            assertTrue(missing.renameBodies.isEmpty())
            assertTrue(noGeneration.renameBodies.isEmpty())
        }

    @Test
    fun `a rejected write is surfaced and not retried`() =
        kotlinx.coroutines.test.runTest {
            val gateway = FakeGateway()
            gateway.write = GatewayResponse.error(code = 409, failureText = "revision_conflict")
            val writer = SessionPinWriter(gateway::fetchSnapshot, gateway::renameSession, newRequestId = { "req-1" })

            val outcome = writer.setPinned(sessionId = "s-1", pinned = true)

            assertEquals(PinWriteOutcome.Failed(409, "revision_conflict"), outcome)
            assertEquals(1, gateway.renameBodies.size)
        }
}
