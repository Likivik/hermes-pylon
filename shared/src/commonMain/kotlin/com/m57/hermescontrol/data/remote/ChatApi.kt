package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.ModelInfoResponse
import com.m57.hermescontrol.data.model.ModelOptionsResponse
import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionListResponse
import com.m57.hermescontrol.data.model.SessionMessagesResponse
import com.m57.hermescontrol.data.model.SessionMutationSnapshot
import com.m57.hermescontrol.data.model.SessionRenameRequest

/**
 * The slice of [HermesApi] the chat screen reads.
 *
 * A seam for previews and tests: [HermesApi] is the network-backed implementation; fixtures
 * ([com.m57.hermescontrol.ui.chat.fakes.FixtureChatApi]) serve recorded gateway data without Ktor.
 */
interface ChatApi {
    suspend fun getSessions(
        limit: Int = 20,
        offset: Int = 0,
        order: String = "recent",
        source: String? = null,
        sources: String? = null,
        excludeSources: String? = null,
        /** Profile whose session store to list; omitting it lists the default profile. */
        profile: String? = null,
        /** `exclude` (default), `only` or `include`, matching the gateway's archived filter. */
        archived: String? = null,
        minMessages: Int? = null,
        cwdPrefix: String? = null,
    ): GatewayResponse<SessionListResponse>

    suspend fun getSession(sessionId: String): GatewayResponse<SessionInfo>

    suspend fun getSessionMutationSnapshot(
        sessionId: String,
        profile: String? = null,
    ): GatewayResponse<SessionMutationSnapshot>

    suspend fun renameSession(
        sessionId: String,
        body: SessionRenameRequest,
    ): GatewayResponse<Unit>

    suspend fun getSessionMessages(
        sessionId: String,
        limit: Int? = null,
        offset: Int = 0,
        includeCompacted: Boolean? = null,
        order: String? = null,
    ): GatewayResponse<SessionMessagesResponse>

    suspend fun getModelInfo(): GatewayResponse<ModelInfoResponse>

    suspend fun getModelOptions(
        refresh: Boolean = false,
        includeUnconfigured: Boolean = true,
    ): GatewayResponse<ModelOptionsResponse>
}
