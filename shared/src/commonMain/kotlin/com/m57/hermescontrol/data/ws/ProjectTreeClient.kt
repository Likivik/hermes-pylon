package com.m57.hermescontrol.data.ws

class ProjectTreeClient(
    private val request: suspend (method: String, params: Map<String, Any>) -> Any? =
        { method, params -> HermesWsClient.request(method, params).await() },
) {
    suspend fun fetchTree(perProjectLimit: Int = DEFAULT_PAGE_SIZE): ProjectTree {
        val params = buildMap { put("per_project_limit", perProjectLimit) }
        return ProjectTreeDecoder.decodeTree(request(WsMethods.PROJECTS_TREE, params))
    }

    suspend fun fetchProjectPage(
        projectId: String,
        cursor: String? = null,
        limit: Int = DEFAULT_PAGE_SIZE,
    ): ProjectTreeNode? {
        val params =
            buildMap {
                put("project_id", projectId)
                put("limit", limit)
                if (cursor != null) put("cursor", cursor)
            }
        return ProjectTreeDecoder.decodeProject(
            request(WsMethods.PROJECTS_PROJECT_SESSIONS, params),
        )
    }

    companion object {
        const val DEFAULT_PAGE_SIZE: Int = 25
    }
}
