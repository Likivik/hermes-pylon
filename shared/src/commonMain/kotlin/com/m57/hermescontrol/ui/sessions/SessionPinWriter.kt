package com.m57.hermescontrol.ui.sessions

import com.m57.hermescontrol.data.model.SessionMutationSnapshot
import com.m57.hermescontrol.data.model.SessionRenameRequest
import com.m57.hermescontrol.data.remote.GatewayResponse
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

sealed interface PinWriteOutcome {
    data object Committed : PinWriteOutcome

    data class Failed(
        val code: Int,
        val reason: String,
    ) : PinWriteOutcome
}

/**
 * Writes a pin through the server's sidebar mutation.
 *
 * The project tree does not carry mutation fences, so the writer reads the server's
 * current mutation snapshot first. It sends no write when that snapshot is missing,
 * unreachable, or lacks a runtime generation.
 */
@OptIn(ExperimentalUuidApi::class)
class SessionPinWriter(
    private val fetchSnapshot: suspend (
        sessionId: String,
        profile: String?,
    ) -> GatewayResponse<SessionMutationSnapshot>,
    private val renameSession: suspend (sessionId: String, body: SessionRenameRequest) -> GatewayResponse<Unit>,
    private val newRequestId: () -> String = { Uuid.random().toString() },
) {
    suspend fun setPinned(
        sessionId: String,
        pinned: Boolean,
        profile: String? = null,
    ): PinWriteOutcome {
        val snapshotResponse = fetchSnapshot(sessionId, profile)
        if (!snapshotResponse.isSuccessful) {
            return PinWriteOutcome.Failed(
                code = snapshotResponse.code,
                reason = snapshotResponse.errorBody() ?: "mutation snapshot failed",
            )
        }
        val snapshot =
            snapshotResponse.body()
                ?: return PinWriteOutcome.Failed(code = 500, reason = "mutation snapshot empty")
        if (!snapshot.exists) {
            return PinWriteOutcome.Failed(code = 404, reason = "session not found")
        }
        val generation = snapshot.runtimeGeneration
        if (generation == null) {
            return PinWriteOutcome.Failed(code = 409, reason = "mutation identity unavailable")
        }

        val response =
            renameSession(
                sessionId,
                SessionRenameRequest(
                    pinned = pinned,
                    profile = profile,
                    requestId = newRequestId(),
                    expectedRevision = snapshot.runtimeRevision,
                    expectedGeneration = generation,
                ),
            )
        return if (response.isSuccessful) {
            PinWriteOutcome.Committed
        } else {
            PinWriteOutcome.Failed(
                code = response.code,
                reason = response.errorBody() ?: "pin write failed",
            )
        }
    }
}
