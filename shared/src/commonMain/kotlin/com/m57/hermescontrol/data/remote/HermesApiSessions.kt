package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.BulkDeleteRequest
import com.m57.hermescontrol.data.model.BulkDeleteResponse
import com.m57.hermescontrol.data.model.PruneRequest
import com.m57.hermescontrol.data.model.SessionFence
import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionLatestDescendantResponse
import com.m57.hermescontrol.data.model.SessionListResponse
import com.m57.hermescontrol.data.model.SessionMessagesResponse
import com.m57.hermescontrol.data.model.SessionMutationSnapshot
import com.m57.hermescontrol.data.model.SessionRenameRequest
import com.m57.hermescontrol.data.model.SessionSearchResponse
import com.m57.hermescontrol.data.model.SessionStatsResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionDetailApiSessionsSessionIdGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionLatestDescendantApiSessionsSessionIdLatestDescendantGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionMessagesApiSessionsSessionIdMessagesGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionMutationSnapshotApiSessionsSessionIdMutationSnapshotGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionStatsApiSessionsStatsGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionsApiSessionsGetResponse
import com.m57.hermescontrol.data.remote.generated.SearchSessionsApiSessionsSearchGetResponse

// ── sessions: typed requests ─────────────────────────────────────────────────────────────────

/** Request parameters for `GET /api/sessions`. */
internal data class SessionListRequest(
    val limit: Int = 20,
    val offset: Int = 0,
    val order: String = "recent",
    val source: String? = null,
    val sources: String? = null,
    val excludeSources: String? = null,
    val profile: String? = null,
    val archived: String? = null,
    val minMessages: Int? = null,
    val cwdPrefix: String? = null,
)

/** Request parameters for `GET /api/sessions/{session_id}`. */
internal data class SessionGetRequest(
    val sessionId: String,
)

/** Request parameters for `GET /api/sessions/{session_id}/messages`. */
internal data class SessionMessagesRequest(
    val sessionId: String,
    val limit: Int? = null,
    val offset: Int = 0,
    val includeCompacted: Boolean? = null,
    val order: String? = null,
)

/** Request parameters for `GET /api/sessions/search`. */
internal data class SessionSearchRequest(
    val q: String,
    val profile: String? = null,
    val source: String? = null,
    val excludeSources: String? = null,
)

/** Request parameters for `GET /api/sessions/{session_id}/mutation-snapshot`. */
internal data class SessionMutationSnapshotRequest(
    val sessionId: String,
    val profile: String? = null,
)

/** Request parameters for `GET /api/sessions/{session_id}/latest-descendant`. */
internal data class SessionLatestDescendantRequest(
    val sessionId: String,
)

/**
 * Request parameters for `DELETE /api/sessions/{session_id}`.
 *
 * The fence travels as query parameters on this route; without it the gateway answers 409.
 */
internal data class SessionDeleteRequest(
    val sessionId: String,
    val fence: SessionFence,
    val profile: String? = null,
)

/** Every typed sessions-domain HTTP route. */
internal object SessionsRoutes {
    val list =
        HttpRoute<SessionListRequest, GetSessionsApiSessionsGetResponse>(
            verb = HttpVerb.GET,
            pathTemplate = "/api/sessions",
            pathBuilder = { request ->
                queryPath(
                    "api/sessions",
                    "limit" to request.limit.toString(),
                    "offset" to request.offset.toString(),
                    "order" to request.order,
                    "source" to request.source,
                    "sources" to request.sources,
                    "exclude_sources" to request.excludeSources,
                    "profile" to request.profile,
                    "archived" to request.archived,
                    "min_messages" to request.minMessages?.toString(),
                    "cwd_prefix" to request.cwdPrefix,
                )
            },
            resultSerializer = GetSessionsApiSessionsGetResponse.serializer(),
        )

    val get =
        HttpRoute<SessionGetRequest, GetSessionDetailApiSessionsSessionIdGetResponse>(
            verb = HttpVerb.GET,
            pathTemplate = "/api/sessions/{session_id}",
            pathBuilder = { request -> sessionPath(request.sessionId) },
            resultSerializer = GetSessionDetailApiSessionsSessionIdGetResponse.serializer(),
        )

    val messages =
        HttpRoute<SessionMessagesRequest, GetSessionMessagesApiSessionsSessionIdMessagesGetResponse>(
            verb = HttpVerb.GET,
            pathTemplate = "/api/sessions/{session_id}/messages",
            pathBuilder = { request ->
                queryPath(
                    "${sessionPath(request.sessionId)}/messages",
                    "limit" to request.limit?.toString(),
                    "offset" to request.offset.toString(),
                    "include_compacted" to request.includeCompacted?.toString(),
                    "order" to request.order,
                )
            },
            resultSerializer = GetSessionMessagesApiSessionsSessionIdMessagesGetResponse.serializer(),
        )

    val search =
        HttpRoute<SessionSearchRequest, SearchSessionsApiSessionsSearchGetResponse>(
            verb = HttpVerb.GET,
            pathTemplate = "/api/sessions/search",
            pathBuilder = { request ->
                queryPath(
                    "api/sessions/search",
                    "q" to request.q,
                    "profile" to request.profile,
                    "source" to request.source,
                    "exclude_sources" to request.excludeSources,
                )
            },
            resultSerializer = SearchSessionsApiSessionsSearchGetResponse.serializer(),
        )

    val stats =
        HttpRoute<Unit, GetSessionStatsApiSessionsStatsGetResponse>(
            verb = HttpVerb.GET,
            pathTemplate = "/api/sessions/stats",
            pathBuilder = { "api/sessions/stats" },
            resultSerializer = GetSessionStatsApiSessionsStatsGetResponse.serializer(),
        )

    val mutationSnapshot =
        HttpRoute<
            SessionMutationSnapshotRequest,
            GetSessionMutationSnapshotApiSessionsSessionIdMutationSnapshotGetResponse,
        >(
            verb = HttpVerb.GET,
            pathTemplate = "/api/sessions/{session_id}/mutation-snapshot",
            pathBuilder = { request ->
                queryPath(
                    "${sessionPath(request.sessionId)}/mutation-snapshot",
                    "profile" to request.profile,
                )
            },
            resultSerializer = GetSessionMutationSnapshotApiSessionsSessionIdMutationSnapshotGetResponse.serializer(),
        )

    val latestDescendant =
        HttpRoute<
            SessionLatestDescendantRequest,
            GetSessionLatestDescendantApiSessionsSessionIdLatestDescendantGetResponse,
        >(
            verb = HttpVerb.GET,
            pathTemplate = "/api/sessions/{session_id}/latest-descendant",
            pathBuilder = { request -> "${sessionPath(request.sessionId)}/latest-descendant" },
            resultSerializer =
                GetSessionLatestDescendantApiSessionsSessionIdLatestDescendantGetResponse.serializer(),
        )

    val delete =
        HttpRoute<SessionDeleteRequest, Unit>(
            verb = HttpVerb.DELETE,
            pathTemplate = "/api/sessions/{session_id}",
            pathBuilder = { request ->
                queryPath(
                    sessionPath(request.sessionId),
                    "profile" to request.profile,
                    "request_id" to request.fence.requestId,
                    "expected_revision" to request.fence.revision?.toString(),
                    "expected_generation" to request.fence.generation?.toString(),
                )
            },
        )

    val all: List<HttpRoute<*, *>> =
        listOf(list, get, messages, search, stats, mutationSnapshot, latestDescendant, delete)
}

/** Session IDs are generated with `/` in them (issue #468); preserve the slashes. */
private fun sessionPath(sessionId: String): String = "api/sessions/$sessionId"

/** The sessions-domain methods, kept off [HermesApi] so the facade stays a thin delegation layer. */
internal class SessionsDomain(
    private val executor: HttpExecutor,
) {
    suspend fun getSessions(
        limit: Int,
        offset: Int,
        order: String,
        source: String?,
        sources: String? = null,
        excludeSources: String?,
        profile: String?,
        archived: String? = null,
        minMessages: Int? = null,
        cwdPrefix: String? = null,
    ): GatewayResponse<SessionListResponse> =
        executor.execute(
            SessionsRoutes.list,
            SessionListRequest(
                limit = limit,
                offset = offset,
                order = order,
                source = source,
                sources = sources,
                excludeSources = excludeSources,
                profile = profile,
                archived = archived,
                minMessages = minMessages,
                cwdPrefix = cwdPrefix,
            ),
        ).mapBody { it.toDomain() }

    suspend fun getSession(sessionId: String): GatewayResponse<SessionInfo> =
        executor.execute(SessionsRoutes.get, SessionGetRequest(sessionId)).mapBody { it.toDomain() }

    suspend fun getSessionMutationSnapshot(
        sessionId: String,
        profile: String?,
    ): GatewayResponse<SessionMutationSnapshot> =
        executor.execute(
            SessionsRoutes.mutationSnapshot,
            SessionMutationSnapshotRequest(sessionId = sessionId, profile = profile),
        ).mapBody { it.toDomain() }

    suspend fun getSessionLatestDescendant(sessionId: String): GatewayResponse<SessionLatestDescendantResponse> =
        executor.execute(SessionsRoutes.latestDescendant, SessionLatestDescendantRequest(sessionId))
            .mapBody { it.toDomain() }

    suspend fun searchSessions(
        q: String,
        profile: String?,
        source: String?,
        excludeSources: String?,
    ): GatewayResponse<SessionSearchResponse> =
        executor.execute(
            SessionsRoutes.search,
            SessionSearchRequest(q = q, profile = profile, source = source, excludeSources = excludeSources),
        ).mapBody { it.toDomain() }

    suspend fun getSessionMessages(
        sessionId: String,
        limit: Int?,
        offset: Int,
        includeCompacted: Boolean?,
        order: String?,
    ): GatewayResponse<SessionMessagesResponse> =
        executor.execute(
            SessionsRoutes.messages,
            SessionMessagesRequest(
                sessionId = sessionId,
                limit = limit,
                offset = offset,
                includeCompacted = includeCompacted,
                order = order,
            ),
        ).mapBody { it.toDomain() }

    suspend fun getSessionStats(): GatewayResponse<SessionStatsResponse> =
        executor.execute(SessionsRoutes.stats, Unit).mapBody { it.toDomain() }

    /**
     * Rename or flag a session.
     *
     * PATCH, not PUT `/rename`: the gateway exposes one mutation route per session
     * (`web_routers/sessions.py:933`) and it requires the fence carried in [body].
     */
    suspend fun renameSession(
        sessionId: String,
        body: SessionRenameRequest,
    ): GatewayResponse<Unit> = executor.patchUnit(sessionPath(sessionId), body)

    /** Delete one session through the typed fenced route. */
    suspend fun deleteSession(
        sessionId: String,
        fence: SessionFence,
        profile: String?,
    ): GatewayResponse<Unit> =
        executor.execute(
            SessionsRoutes.delete,
            SessionDeleteRequest(sessionId = sessionId, fence = fence, profile = profile),
        )

    suspend fun pruneSessions(body: PruneRequest): GatewayResponse<Unit> = executor.postUnit("api/sessions/prune", body)

    suspend fun bulkDeleteSessions(request: BulkDeleteRequest): GatewayResponse<BulkDeleteResponse> =
        executor.post("api/sessions/bulk-delete", request)
}
