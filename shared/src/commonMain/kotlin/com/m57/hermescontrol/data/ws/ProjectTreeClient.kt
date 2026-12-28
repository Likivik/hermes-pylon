package com.m57.hermescontrol.data.ws

import com.m57.hermescontrol.data.edge.GatewayEdge
import com.m57.hermescontrol.data.ws.rpc.ProjectsProjectSessionsParams
import com.m57.hermescontrol.data.ws.rpc.ProjectsTreeParams
import com.m57.hermescontrol.data.ws.rpc.WsContracts

/**
 * Typed client for the server-owned project rail (`projects.tree` / `projects.project_sessions`).
 *
 * Calls go through the [GatewayEdge] typed door: the generated wire contract owns the schema and
 * [RpcEndpoint.decodeResult][com.m57.hermescontrol.data.ws.rpc.RpcEndpoint.decodeResult]
 * normalizes the RPC result bridge's numbers, so integer counts survive the wire.
 */
class ProjectTreeClient(
    private val edge: GatewayEdge = HermesWsClient.edge,
) {
    suspend fun fetchTree(perProjectLimit: Int = DEFAULT_PAGE_SIZE): ProjectTree {
        val endpoint = WsContracts.projectsTree
        val raw = edge.request(endpoint, ProjectsTreeParams(perProjectLimit = perProjectLimit)).await()
        return endpoint.decodeResult(raw) ?: error("projects.tree returned an empty result")
    }

    suspend fun fetchProjectPage(
        projectId: String,
        cursor: String? = null,
        limit: Int = DEFAULT_PAGE_SIZE,
    ): ProjectTreeNode? {
        val endpoint = WsContracts.projectsProjectSessions
        val params =
            ProjectsProjectSessionsParams(
                projectId = projectId,
                limit = limit,
                cursor = cursor,
            )
        return endpoint.decodeResult(edge.request(endpoint, params).await())
    }

    companion object {
        const val DEFAULT_PAGE_SIZE: Int = 25
    }
}
