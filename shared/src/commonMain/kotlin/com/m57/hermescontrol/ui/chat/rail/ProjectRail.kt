package com.m57.hermescontrol.ui.chat.rail

import com.m57.hermescontrol.data.ws.ProjectTree
import com.m57.hermescontrol.data.ws.ProjectTreeNode
import com.m57.hermescontrol.data.ws.ProjectTreeSession

sealed interface ProjectRailRow {
    val key: String
    val projectId: String
    val groupId: String get() = projectId
    val tint: String?
    val firstInGroup: Boolean
    val lastInGroup: Boolean
    val collapsed: Boolean

    fun withSpan(
        first: Boolean,
        last: Boolean,
    ): ProjectRailRow

    data class Header(
        override val projectId: String,
        val label: String,
        val icon: String?,
        val count: Int,
        val pinnedCount: Int,
        override val tint: String?,
        override val collapsed: Boolean,
        override val firstInGroup: Boolean = false,
        override val lastInGroup: Boolean = false,
    ) : ProjectRailRow {
        override val key: String get() = "project:$projectId"

        override fun withSpan(
            first: Boolean,
            last: Boolean,
        ): ProjectRailRow = copy(firstInGroup = first, lastInGroup = last)
    }

    data class Repo(
        override val projectId: String,
        val label: String,
        val count: Int,
        override val tint: String?,
        override val firstInGroup: Boolean = false,
        override val lastInGroup: Boolean = false,
    ) : ProjectRailRow {
        override val key: String get() = "repo:$projectId:$label"
        override val collapsed: Boolean get() = false

        override fun withSpan(
            first: Boolean,
            last: Boolean,
        ): ProjectRailRow = copy(firstInGroup = first, lastInGroup = last)
    }

    data class Lane(
        override val projectId: String,
        val laneId: String,
        val label: String,
        val count: Int,
        override val tint: String?,
        override val firstInGroup: Boolean = false,
        override val lastInGroup: Boolean = false,
    ) : ProjectRailRow {
        override val key: String get() = "lane:$projectId:$laneId"
        override val collapsed: Boolean get() = false

        override fun withSpan(
            first: Boolean,
            last: Boolean,
        ): ProjectRailRow = copy(firstInGroup = first, lastInGroup = last)
    }

    data class Session(
        override val projectId: String,
        val session: ProjectTreeSession,
        val active: Boolean,
        override val tint: String?,
        override val firstInGroup: Boolean = false,
        override val lastInGroup: Boolean = false,
    ) : ProjectRailRow {
        override val key: String get() = "session:$projectId:${session.id}"
        override val collapsed: Boolean get() = false

        override fun withSpan(
            first: Boolean,
            last: Boolean,
        ): ProjectRailRow = copy(firstInGroup = first, lastInGroup = last)
    }

    data class LoadMore(
        override val projectId: String,
        val cursor: String,
        override val tint: String?,
        override val firstInGroup: Boolean = false,
        override val lastInGroup: Boolean = false,
    ) : ProjectRailRow {
        override val key: String get() = "more:$projectId"
        override val collapsed: Boolean get() = false

        override fun withSpan(
            first: Boolean,
            last: Boolean,
        ): ProjectRailRow = copy(firstInGroup = first, lastInGroup = last)
    }

    data class Truncated(
        override val projectId: String,
        override val tint: String?,
        override val firstInGroup: Boolean = false,
        override val lastInGroup: Boolean = false,
    ) : ProjectRailRow {
        override val key: String get() = "truncated:$projectId"
        override val collapsed: Boolean get() = false

        override fun withSpan(
            first: Boolean,
            last: Boolean,
        ): ProjectRailRow = copy(firstInGroup = first, lastInGroup = last)
    }
}

fun defaultExpandedProjectIds(
    tree: ProjectTree,
    currentSessionId: String?,
): Set<String> {
    if (currentSessionId != null) {
        val owner =
            tree.projects.firstOrNull { project ->
                project.previewSessions.any { it.id == currentSessionId } ||
                    project.shelfSessions.orEmpty().any { it.id == currentSessionId } ||
                    project.sessionIds.contains(currentSessionId) ||
                    project.repos.any { repo ->
                        repo.groups.any { lane -> lane.sessions.any { it.id == currentSessionId } }
                    }
            }
        if (owner != null) return setOf(owner.id)
    }
    return tree.activeId?.let(::setOf) ?: emptySet()
}

fun projectRailRows(
    tree: ProjectTree,
    expandedProjectIds: Set<String>,
    currentSessionId: String?,
): List<ProjectRailRow> =
    tree.projects.flatMap { project ->
        val collapsed = project.id !in expandedProjectIds
        val hydrated = project.repos.any { repo -> repo.groups.any { lane -> lane.sessions.isNotEmpty() } }
        val rows =
            buildList {
                add(
                    ProjectRailRow.Header(
                        projectId = project.id,
                        label = project.label,
                        icon = project.icon,
                        count = project.sessionCount,
                        pinnedCount = pinnedCount(project, hydrated),
                        tint = project.color,
                        collapsed = collapsed,
                    ),
                )
                if (!collapsed) {
                    addAll(expandedRows(project, hydrated, currentSessionId))
                }
            }
        applySpan(rows)
    }

private fun expandedRows(
    project: ProjectTreeNode,
    hydrated: Boolean,
    currentSessionId: String?,
): List<ProjectRailRow> {
    val rows = mutableListOf<ProjectRailRow>()
    val seenSessions = mutableSetOf<String>()

    fun addSession(session: ProjectTreeSession) {
        if (!seenSessions.add(session.id)) return
        rows +=
            ProjectRailRow.Session(
                projectId = project.id,
                session = session,
                active = session.id == currentSessionId,
                tint = project.color,
            )
    }

    if (hydrated) {
        val singleLane = project.repos.size == 1 && project.repos.single().groups.size == 1
        for (repo in project.repos) {
            if (!singleLane) {
                rows +=
                    ProjectRailRow.Repo(
                        projectId = project.id,
                        label = repo.label,
                        count = repo.sessionCount,
                        tint = project.color,
                    )
            }
            for (lane in repo.groups) {
                if (!singleLane) {
                    rows +=
                        ProjectRailRow.Lane(
                            projectId = project.id,
                            laneId = lane.id,
                            label = lane.label,
                            count = lane.sessionCount ?: lane.sessions.size,
                            tint = project.color,
                        )
                }
                lane.sessions.forEach { addSession(it) }
            }
        }
    } else {
        project.previewSessions.forEach { addSession(it) }
    }
    project.shelfSessions.orEmpty().forEach { addSession(it) }

    if (project.hasMore == true && project.nextCursor != null) {
        rows += ProjectRailRow.LoadMore(project.id, project.nextCursor, tint = project.color)
    } else if (project.hasMore == null) {
        rows += ProjectRailRow.Truncated(project.id, tint = project.color)
    }
    return rows
}

private fun pinnedCount(
    project: ProjectTreeNode,
    hydrated: Boolean,
): Int {
    val rows =
        if (hydrated) {
            project.repos.flatMap { it.groups }.flatMap { it.sessions } + project.shelfSessions.orEmpty()
        } else {
            project.previewSessions + project.shelfSessions.orEmpty()
        }
    return rows.filter { it.pinned == true }.map { it.id }.distinct().size
}

private fun applySpan(rows: List<ProjectRailRow>): List<ProjectRailRow> {
    if (rows.isEmpty()) return rows
    return rows.mapIndexed { index, row ->
        row.withSpan(first = index == 0, last = index == rows.lastIndex)
    }
}
