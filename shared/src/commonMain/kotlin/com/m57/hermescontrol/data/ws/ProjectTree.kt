package com.m57.hermescontrol.data.ws

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

@Serializable
data class ProjectTree(
    val projects: List<ProjectTreeNode>,
    @SerialName("active_id") val activeId: String? = null,
    @SerialName("scoped_session_ids") val scopedSessionIds: List<String> = emptyList(),
)

@Serializable
data class ProjectTreeNode(
    val id: String,
    val label: String,
    val path: String? = null,
    val color: String? = null,
    val icon: String? = null,
    @SerialName("isAuto") val isAuto: Boolean = false,
    @SerialName("isNoProject") val isNoProject: Boolean = false,
    val folders: List<String>? = null,
    @SerialName("sessionCount") val sessionCount: Int = 0,
    @SerialName("lastActive") val lastActive: Double = 0.0,
    @SerialName("totalTokens") val totalTokens: Int = 0,
    @SerialName("totalCostUsd") val totalCostUsd: Double = 0.0,
    val repos: List<ProjectTreeRepo> = emptyList(),
    @SerialName("previewSessions") val previewSessions: List<ProjectTreeSession> = emptyList(),
    @SerialName("sessionIds") val sessionIds: List<String> = emptyList(),
    @SerialName("hasMore") val hasMore: Boolean? = null,
    @SerialName("nextCursor") val nextCursor: String? = null,
    @SerialName("shelfSessions") val shelfSessions: List<ProjectTreeSession>? = null,
)

@Serializable
data class ProjectTreeRepo(
    val id: String,
    val label: String,
    val path: String? = null,
    val groups: List<ProjectTreeLane> = emptyList(),
    @SerialName("sessionCount") val sessionCount: Int = 0,
)

@Serializable
data class ProjectTreeLane(
    val id: String,
    val label: String,
    val path: String? = null,
    @SerialName("isMain") val isMain: Boolean = false,
    @SerialName("isKanban") val isKanban: Boolean = false,
    @SerialName("isGit") val isGit: Boolean = true,
    val sessions: List<ProjectTreeSession> = emptyList(),
    @SerialName("sessionCount") val sessionCount: Int? = null,
)

@Serializable
data class ProjectTreeSession(
    val id: String,
    val title: String? = null,
    val preview: String? = null,
    val source: String? = null,
    val model: String? = null,
    @SerialName("started_at") val startedAt: Double? = null,
    @SerialName("ended_at") val endedAt: Double? = null,
    @SerialName("last_active") val lastActive: Double? = null,
    @SerialName("message_count") val messageCount: Int = 0,
    @SerialName("tool_call_count") val toolCallCount: Int = 0,
    @SerialName("input_tokens") val inputTokens: Int = 0,
    @SerialName("output_tokens") val outputTokens: Int = 0,
    @SerialName("is_active") val isActive: Boolean = false,
    val cwd: String? = null,
    @SerialName("git_branch") val gitBranch: String? = null,
    @SerialName("git_repo_root") val gitRepoRoot: String? = null,
    @SerialName("project_id") val projectId: String? = null,
    @SerialName("parent_session_id") val parentSessionId: String? = null,
    val pinned: Boolean? = null,
    val unread: Boolean? = null,
    val archived: Boolean? = null,
    @SerialName("actual_cost_usd") val actualCostUsd: Double? = null,
    @SerialName("estimated_cost_usd") val estimatedCostUsd: Double? = null,
    @SerialName("handoff_platform") val handoffPlatform: String? = null,
    @SerialName("handoff_state") val handoffState: String? = null,
    @SerialName("_lineage_root_id") val lineageRootId: String? = null,
    @SerialName("_lineage_ids") val lineageIds: List<String>? = null,
    @SerialName("continuation_kind") val continuationKind: String? = null,
    val profile: String? = null,
    @SerialName("_reset_from") val resetFrom: String? = null,
    @SerialName("_branched_from") val branchedFrom: String? = null,
    @SerialName("fork_after_row_id") val forkAfterRowId: Int? = null,
    @SerialName("first_branch_message") val firstBranchMessage: String? = null,
    @SerialName("title_source") val titleSource: String? = null,
)

object ProjectTreeDecoder {
    private val json = Json { ignoreUnknownKeys = true }

    fun decodeTree(rawResult: Any?): ProjectTree =
        json.decodeFromJsonElement(ProjectTree.serializer(), rawToJsonElement(rawResult))

    fun decodeProject(rawResult: Any?): ProjectTreeNode? {
        val root = rawToJsonElement(rawResult) as? JsonObject ?: return null
        val project = root["project"] ?: return null
        if (project is JsonNull) return null
        return json.decodeFromJsonElement(ProjectTreeNode.serializer(), project)
    }

    private fun rawToJsonElement(rawResult: Any?): JsonElement =
        when (rawResult) {
            is JsonElement -> rawResult
            is String -> json.parseToJsonElement(rawResult)
            else -> SessionLiveStatusDecoder.anyToJsonElement(rawResult)
        }
}
