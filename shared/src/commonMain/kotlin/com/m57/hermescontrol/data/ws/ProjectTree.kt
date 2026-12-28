package com.m57.hermescontrol.data.ws

/**
 * Domain model for the server-owned project rail. The wire shape lives in the generated contract
 * (`projects.tree`); [com.m57.hermescontrol.data.ws.rpc.WsContracts.projectsTree] maps it here.
 */
data class ProjectTree(
    val projects: List<ProjectTreeNode>,
    val activeId: String? = null,
    val scopedSessionIds: List<String> = emptyList(),
)

data class ProjectTreeNode(
    val id: String,
    val label: String,
    val path: String? = null,
    val color: String? = null,
    val icon: String? = null,
    val isAuto: Boolean = false,
    val isNoProject: Boolean = false,
    val folders: List<String>? = null,
    val sessionCount: Int = 0,
    val lastActive: Double = 0.0,
    val totalTokens: Int = 0,
    val totalCostUsd: Double = 0.0,
    val repos: List<ProjectTreeRepo> = emptyList(),
    val previewSessions: List<ProjectTreeSession> = emptyList(),
    val sessionIds: List<String> = emptyList(),
    val hasMore: Boolean? = null,
    val nextCursor: String? = null,
    val shelfSessions: List<ProjectTreeSession>? = null,
)

data class ProjectTreeRepo(
    val id: String,
    val label: String,
    val path: String? = null,
    val groups: List<ProjectTreeLane> = emptyList(),
    val sessionCount: Int = 0,
)

data class ProjectTreeLane(
    val id: String,
    val label: String,
    val path: String? = null,
    val isMain: Boolean = false,
    val isKanban: Boolean = false,
    val isGit: Boolean = true,
    val sessions: List<ProjectTreeSession> = emptyList(),
    val sessionCount: Int? = null,
)

data class ProjectTreeSession(
    val id: String,
    val title: String? = null,
    val preview: String? = null,
    val source: String? = null,
    val model: String? = null,
    val startedAt: Double? = null,
    val endedAt: Double? = null,
    val lastActive: Double? = null,
    val messageCount: Int = 0,
    val toolCallCount: Int = 0,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val isActive: Boolean = false,
    val cwd: String? = null,
    val gitBranch: String? = null,
    val gitRepoRoot: String? = null,
    val projectId: String? = null,
    val parentSessionId: String? = null,
    val pinned: Boolean? = null,
    val unread: Boolean? = null,
    val archived: Boolean? = null,
    val actualCostUsd: Double? = null,
    val estimatedCostUsd: Double? = null,
    val handoffPlatform: String? = null,
    val handoffState: String? = null,
    val lineageRootId: String? = null,
    val lineageIds: List<String>? = null,
    val continuationKind: String? = null,
    val profile: String? = null,
    val resetFrom: String? = null,
    val branchedFrom: String? = null,
    val forkAfterRowId: Int? = null,
    val firstBranchMessage: String? = null,
    val titleSource: String? = null,
)
