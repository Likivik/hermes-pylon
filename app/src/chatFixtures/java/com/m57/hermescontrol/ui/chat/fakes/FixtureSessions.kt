package com.m57.hermescontrol.ui.chat.fakes

import com.m57.hermescontrol.data.model.BulkDeleteRequest
import com.m57.hermescontrol.data.model.BulkDeleteResponse
import com.m57.hermescontrol.data.model.PruneRequest
import com.m57.hermescontrol.data.model.SessionFence
import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionLatestDescendantResponse
import com.m57.hermescontrol.data.model.SessionListResponse
import com.m57.hermescontrol.data.model.SessionMutationSnapshot
import com.m57.hermescontrol.data.model.SessionRenameRequest
import com.m57.hermescontrol.data.model.SessionSearchResponse
import com.m57.hermescontrol.data.model.SessionSearchResult
import com.m57.hermescontrol.data.model.SessionStatsResponse
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.source.Sessions

/**
 * [Sessions] over the same sanitized snapshot the chat preview serves, so the sessions and chat
 * previews show one consistent session list. Mutations edit an in-memory copy: pin, rename,
 * delete and prune work in the preview without touching a gateway.
 */
class FixtureSessions(
    private val api: FixtureChatApi,
) : Sessions {
    private val rows = api.rows.toMutableList()

    override suspend fun getSessionLatestDescendant(
        sessionId: String,
    ): GatewayResponse<SessionLatestDescendantResponse> =
        GatewayResponse.success(
            SessionLatestDescendantResponse(session_id = sessionId, requested_session_id = sessionId),
        )

    override suspend fun getSession(sessionId: String): GatewayResponse<SessionInfo> =
        rows.find { it.id == sessionId }?.let { row ->
            GatewayResponse.success(with(api) { row.toSessionInfo() })
        } ?: GatewayResponse.error(404, "session not found: $sessionId")

    override suspend fun getSessionMutationSnapshot(
        sessionId: String,
        profile: String?,
    ): GatewayResponse<SessionMutationSnapshot> = api.getSessionMutationSnapshot(sessionId, profile)

    override suspend fun searchSessions(
        q: String,
        profile: String?,
        source: String?,
        excludeSources: String?,
    ): GatewayResponse<SessionSearchResponse> =
        GatewayResponse.success(
            SessionSearchResponse(
                results =
                    rows.filter { it.title?.contains(q, ignoreCase = true) == true }.map { row ->
                        SessionSearchResult(
                            session_id = row.id,
                            snippet = "Fixture match for \"$q\" in ${row.title.orEmpty()}",
                            role = "assistant",
                            source = row.source,
                            model = row.model,
                            session_started = row.startedAt,
                        )
                    },
            ),
        )

    override suspend fun renameSession(
        sessionId: String,
        body: SessionRenameRequest,
    ): GatewayResponse<Unit> {
        val index = rows.indexOfFirst { it.id == sessionId }
        if (index < 0) return GatewayResponse.error(404, "session not found: $sessionId")
        rows[index] = rows[index].copy(title = body.title)
        return GatewayResponse.success(Unit)
    }

    override suspend fun deleteSession(
        sessionId: String,
        fence: SessionFence,
        profile: String?,
    ): GatewayResponse<Unit> {
        rows.removeAll { it.id == sessionId }
        return GatewayResponse.success(Unit)
    }

    override suspend fun bulkDeleteSessions(request: BulkDeleteRequest): GatewayResponse<BulkDeleteResponse> {
        val before = rows.size
        if (request.deleteAll) rows.clear() else rows.removeAll { it.id in request.ids }
        return GatewayResponse.success(BulkDeleteResponse(ok = true, deleted = before - rows.size))
    }

    override suspend fun getSessions(
        limit: Int,
        offset: Int,
        order: String,
        source: String?,
        sources: String?,
        excludeSources: String?,
        profile: String?,
        archived: String?,
        minMessages: Int?,
        cwdPrefix: String?,
    ): GatewayResponse<SessionListResponse> {
        val included = sources?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val filtered =
            rows.filter { row ->
                (source.isNullOrBlank() || row.source == source) &&
                    (included.isEmpty() || row.source in included) &&
                    row.source != excludeSources &&
                    (archived == null || row.archived == (archived == "only")) &&
                    (minMessages == null || row.messageCount >= minMessages) &&
                    (cwdPrefix == null || row.cwd?.startsWith(cwdPrefix) == true)
            }.sortedByDescending {
                if (order == "created") it.startedAt ?: 0.0 else it.lastActivityAt ?: it.startedAt ?: 0.0
            }
        val page = filtered.drop(offset.coerceAtLeast(0)).take(limit.coerceAtLeast(0))
        return GatewayResponse.success(
            SessionListResponse(
                sessions = page.map { with(api) { it.toSessionInfo() } },
                total = filtered.size,
                limit = limit,
                offset = offset,
            ),
        )
    }

    override suspend fun getSessionStats(): GatewayResponse<SessionStatsResponse> =
        GatewayResponse.success(
            SessionStatsResponse(
                total = rows.size,
                messages = rows.sumOf { it.messageCount },
                by_source = rows.groupingBy { it.source ?: "unknown" }.eachCount(),
            ),
        )

    override suspend fun pruneSessions(body: PruneRequest): GatewayResponse<Unit> {
        val cutoff = System.currentTimeMillis() / 1000.0 - body.olderThanDays * 86_400.0
        rows.removeAll { (it.lastActivityAt ?: it.startedAt ?: 0.0) < cutoff }
        return GatewayResponse.success(Unit)
    }
}
