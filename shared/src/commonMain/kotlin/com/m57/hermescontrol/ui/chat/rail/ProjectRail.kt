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

    /** Folded bottom "old·N" section inside a single group. */
    data class Old(
        override val projectId: String,
        val count: Int,
        val expanded: Boolean,
        override val tint: String?,
        override val firstInGroup: Boolean = false,
        override val lastInGroup: Boolean = false,
    ) : ProjectRailRow {
        override val key: String get() = "old:$projectId"
        override val collapsed: Boolean get() = false

        override fun withSpan(
            first: Boolean,
            last: Boolean,
        ): ProjectRailRow = copy(firstInGroup = first, lastInGroup = last)
    }

    data class LoadMore(
        override val projectId: String,
        val cursor: String,
        val remaining: Int = 0,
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

    /** A project page is in flight; never paired with stale preview rows. */
    data class Loading(
        override val projectId: String,
        override val tint: String?,
        override val firstInGroup: Boolean = false,
        override val lastInGroup: Boolean = false,
    ) : ProjectRailRow {
        override val key: String get() = "loading:$projectId"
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

/** The id the project filter uses for a server project. */
fun projectOptionId(project: ProjectTreeNode): String {
    return if (project.isNoProject) UNGROUPED_PROJECT_ID else project.id
}

fun defaultExpandedProjectIds(
    tree: ProjectTree,
    currentSessionId: String?,
): Set<String> {
    val owner = currentSessionId?.let { tree.ownerProject(it) }
    if (owner != null) return setOf(owner.id)
    return tree.activeId?.let(::setOf) ?: emptySet()
}

/**
 * Auto-expansion on switch: add the owner group without collapsing any other expanded group.
 * An unknown session leaves the expansion untouched.
 */
fun expandOwner(
    expandedProjectIds: Set<String>,
    tree: ProjectTree,
    sessionId: String?,
): Set<String> {
    val owner = sessionId?.let { tree.ownerProject(it) } ?: return expandedProjectIds
    return expandedProjectIds + owner.id
}

/** The project node that owns [sessionId] anywhere in the tree. */
fun ProjectTree.ownerProject(sessionId: String): ProjectTreeNode? =
    projects.firstOrNull { project ->
        project.previewSessions.any { it.id == sessionId } ||
            project.shelfSessions.orEmpty().any { it.id == sessionId } ||
            project.sessionIds.contains(sessionId) ||
            project.repos.any { repo -> repo.groups.any { lane -> lane.sessions.any { it.id == sessionId } } }
    }

/**
 * Pages that a just-expanded project still needs, as (projectId, cursor) requests.
 *
 * Only an expanded, unloaded project with a server cursor qualifies. One attempt per cursor keeps
 * a page the server cannot hydrate from looping forever; the loading set dedupes in-flight calls.
 */
fun autoLoadProjects(
    tree: ProjectTree,
    expandedProjectIds: Set<String>,
    attemptedKeys: Set<String>,
    loadingProjectIds: Set<String>,
): List<Pair<String, String>> =
    tree.projects.mapNotNull { project ->
        if (project.id !in expandedProjectIds) return@mapNotNull null
        if (project.isHydrated() || project.hasMore != true) return@mapNotNull null
        val cursor = project.nextCursor ?: return@mapNotNull null
        if (project.id in loadingProjectIds) return@mapNotNull null
        if ("${project.id}|$cursor" in attemptedKeys) return@mapNotNull null
        project.id to cursor
    }

/**
 * Rows for the whole rail: explicit project groups first, the ungrouped node last.
 *
 * Archived and cron sessions are excluded before any count; sessions with no messages stay in.
 * Pinned sessions lead their group and are exempt from the old fold. Unknown timestamps are fresh.
 */
fun projectRailRows(
    tree: ProjectTree,
    expandedProjectIds: Set<String>,
    currentSessionId: String?,
    preferences: RailPreferences = RailPreferences(),
    nowSeconds: Long = Long.MAX_VALUE,
    oldExpandedProjectIds: Set<String> = emptySet(),
    loadingProjectIds: Set<String> = emptySet(),
): RailRows {
    val projectOptions = tree.projects.map { RailProjectOption(projectOptionId(it), it.label, it.isNoProject) }
    val sources =
        tree.projects
            .flatMap { it.allSessions() }
            .filter { !it.isExcluded() && !it.source.isNullOrBlank() }
            .mapNotNull { it.source }
            .distinct()
            .sorted()

    val selected = preferences.selectedProjects
    val visibleProjects = tree.projects.filter { selected == null || projectOptionId(it) in selected }
    val explicit = visibleProjects.filter { !it.isNoProject }.sortedWith(groupComparator(preferences.groupOrder))
    val ungrouped = visibleProjects.filter { it.isNoProject }.sortedWith(groupComparator(preferences.groupOrder))

    val rows =
        (explicit + ungrouped).flatMap { project ->
            projectGroupRows(
                project = project,
                expanded = project.id in expandedProjectIds,
                currentSessionId = currentSessionId,
                preferences = preferences,
                nowSeconds = nowSeconds,
                oldExpanded = project.id in oldExpandedProjectIds,
                loading = project.id in loadingProjectIds,
            )
        }
    return RailRows(rows = rows, projects = projectOptions, sources = sources)
}

private fun groupComparator(order: RailGroupOrder): Comparator<ProjectTreeNode> =
    when (order) {
        RailGroupOrder.RECENT ->
            Comparator { a, b ->
                val aKnown = a.lastActive > 0.0
                val bKnown = b.lastActive > 0.0
                when {
                    aKnown && bKnown -> compareValues(b.lastActive, a.lastActive)
                    aKnown -> -1
                    bKnown -> 1
                    else -> 0
                }.let { if (it != 0) it else byName(a, b) }
            }
        RailGroupOrder.NAME -> Comparator(::byName)
    }

private fun byName(
    a: ProjectTreeNode,
    b: ProjectTreeNode,
): Int {
    val byLabel = a.label.lowercase().compareTo(b.label.lowercase())
    return if (byLabel != 0) byLabel else a.id.compareTo(b.id)
}

private fun sessionComparator(order: RailSessionOrder): Comparator<ProjectTreeSession> =
    Comparator { a, b ->
        val primary =
            when (order) {
                RailSessionOrder.RECENT_ACTIVITY -> compareTimeDesc(activitySeconds(a), activitySeconds(b))
                RailSessionOrder.CREATED ->
                    compareTimeDesc(
                        a.startedAt?.takeIf { it > 0.0 },
                        b.startedAt?.takeIf { it > 0.0 },
                    )
                RailSessionOrder.NAME -> nameKey(a).compareTo(nameKey(b))
            }
        if (primary != 0) primary else a.id.compareTo(b.id)
    }

private fun compareTimeDesc(
    a: Double?,
    b: Double?,
): Int =
    when {
        a != null && b != null -> b.compareTo(a)
        a != null -> -1
        b != null -> 1
        else -> 0
    }

private fun nameKey(session: ProjectTreeSession): String =
    session.title?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "\uFFFF"

private fun activitySeconds(session: ProjectTreeSession): Double? =
    session.lastActive?.takeIf { it > 0.0 }
        ?: session.startedAt?.takeIf { it > 0.0 }
        ?: session.endedAt?.takeIf { it > 0.0 }

private fun ProjectTreeSession.isExcluded(): Boolean {
    return archived == true || source?.trim()?.lowercase() == "cron"
}

private fun ProjectTreeSession.isOld(nowSeconds: Long): Boolean {
    if (nowSeconds == Long.MAX_VALUE) return false
    val activity = activitySeconds(this) ?: return false
    return nowSeconds - activity >= RAIL_OLD_AFTER_SECONDS
}

private fun ProjectTreeNode.isHydrated(): Boolean =
    repos.any { repo -> repo.groups.any { lane -> lane.sessions.isNotEmpty() } }

private fun ProjectTreeNode.allSessions(): List<ProjectTreeSession> {
    val all = mutableListOf<ProjectTreeSession>()
    previewSessions.forEach { all += it }
    repos.forEach { repo -> repo.groups.forEach { lane -> all += lane.sessions } }
    shelfSessions.orEmpty().forEach { all += it }
    return all.distinctBy { it.id }
}

private fun ProjectTreeNode.previewPool(): List<ProjectTreeSession> =
    (previewSessions + shelfSessions.orEmpty()).distinctBy { it.id }

private fun ProjectTreeNode.hydratedPool(): List<ProjectTreeSession> {
    val all = mutableListOf<ProjectTreeSession>()
    repos.forEach { repo -> repo.groups.forEach { lane -> all += lane.sessions } }
    shelfSessions.orEmpty().forEach { all += it }
    return all.distinctBy { it.id }
}

private fun ProjectTreeSession.matches(preferences: RailPreferences): Boolean {
    if (isExcluded()) return false
    if (preferences.source != null && source != preferences.source) return false
    if (preferences.pinnedOnly && pinned != true) return false
    return true
}

private fun projectGroupRows(
    project: ProjectTreeNode,
    expanded: Boolean,
    currentSessionId: String?,
    preferences: RailPreferences,
    nowSeconds: Long,
    oldExpanded: Boolean,
    loading: Boolean,
): List<ProjectRailRow> {
    val hydrated = project.isHydrated()
    val previewComplete = !hydrated && project.hasMore == false
    val cursor = project.nextCursor
    val hasNextPage = project.hasMore == true && cursor != null
    val complete = (hydrated && project.hasMore != true) || previewComplete
    val pool =
        when {
            hydrated -> project.hydratedPool()
            previewComplete -> project.previewPool()
            else -> project.previewPool()
        }
    val visible = pool.filter { it.matches(preferences) }
    val pinned =
        visible.filter { it.pinned == true }
            .sortedWith(sessionComparator(preferences.sessionOrder))
    val old =
        visible.filter {
            it.pinned != true && it.isOld(nowSeconds)
        }.sortedWith(sessionComparator(preferences.sessionOrder))
    val fresh =
        visible.filter {
            it.pinned != true && !it.isOld(nowSeconds)
        }.sortedWith(sessionComparator(preferences.sessionOrder))
    val pinnedCount = visible.count { it.pinned == true }

    val rows = mutableListOf<ProjectRailRow>()
    rows +=
        ProjectRailRow.Header(
            projectId = project.id,
            label = project.label,
            icon = project.icon,
            count = if (expanded && complete) visible.size else project.sessionCount,
            pinnedCount = pinnedCount,
            tint = project.color,
            collapsed = !expanded,
        )
    if (!expanded) return applySpan(rows)

    fun addSession(session: ProjectTreeSession) {
        rows +=
            ProjectRailRow.Session(
                projectId = project.id,
                session = session,
                active = session.id == currentSessionId,
                tint = project.color,
            )
    }

    if (!hydrated && !previewComplete) {
        // Preview rows are never shown as if they were the whole project: the server says there
        // is more (LoadMore/Loading) or the listing was truncated (Truncated -> refresh).
        when {
            hasNextPage && loading -> rows += ProjectRailRow.Loading(project.id, tint = project.color)
            hasNextPage -> rows += ProjectRailRow.LoadMore(project.id, cursor = cursor, tint = project.color)
            else -> rows += ProjectRailRow.Truncated(project.id, tint = project.color)
        }
        return applySpan(rows)
    }

    pinned.forEach(::addSession)

    if (hydrated) {
        val pinnedIds = pinned.map { it.id }.toSet()
        val allLanes = project.repos.flatMap { repo -> repo.groups.map { repo to it } }
        val singleLane = project.repos.size == 1 && project.repos.single().groups.size == 1
        val isFreshVisible: (ProjectTreeSession) -> Boolean = {
            it.matches(preferences) && it.pinned != true && !it.isOld(nowSeconds)
        }
        for (repo in project.repos) {
            val lanesWithVisible =
                repo.groups.filter { lane ->
                    lane.sessions.any(isFreshVisible)
                }
            if (lanesWithVisible.isEmpty()) continue
            if (!singleLane) {
                rows +=
                    ProjectRailRow.Repo(
                        projectId = project.id,
                        label = repo.label,
                        count =
                            lanesWithVisible.sumOf { lane ->
                                lane.sessions.count(isFreshVisible)
                            },
                        tint = project.color,
                    )
            }
            for (lane in lanesWithVisible) {
                if (!singleLane) {
                    rows +=
                        ProjectRailRow.Lane(
                            projectId = project.id,
                            laneId = lane.id,
                            label = lane.label,
                            count =
                                lane.sessions.count {
                                    it.matches(
                                        preferences,
                                    ) && it.pinned != true && !it.isOld(nowSeconds)
                                },
                            tint = project.color,
                        )
                }
                lane.sessions
                    .filter { it.matches(preferences) }
                    .distinctBy { it.id }
                    .filter { it.id !in pinnedIds && it.pinned != true && !it.isOld(nowSeconds) }
                    .sortedWith(sessionComparator(preferences.sessionOrder))
                    .forEach(::addSession)
            }
        }
        // Pinned shelf sessions are already in `pinned`; an unpinned shelf row renders in the
        // project-level fresh block (single-lane) or as an extra row when not in any lane.
        val laneIds = allLanes.flatMap { it.second.sessions }.map { it.id }.toSet()
        fresh
            .filter { it.id !in laneIds && it.id !in pinnedIds }
            .forEach(::addSession)
    } else {
        fresh.forEach(::addSession)
    }

    if (old.isNotEmpty()) {
        rows +=
            ProjectRailRow.Old(
                projectId = project.id,
                count = old.size,
                expanded = oldExpanded,
                tint = project.color,
            )
        if (oldExpanded) old.forEach(::addSession)
    }

    if (hasNextPage) {
        if (loading) {
            rows += ProjectRailRow.Loading(project.id, tint = project.color)
        } else {
            rows +=
                ProjectRailRow.LoadMore(
                    projectId = project.id,
                    cursor = cursor,
                    remaining = (project.sessionCount - visible.size).coerceAtLeast(0),
                    tint = project.color,
                )
        }
    } else if (project.hasMore != false) {
        rows += ProjectRailRow.Truncated(project.id, tint = project.color)
    }
    return applySpan(rows)
}

private fun applySpan(rows: List<ProjectRailRow>): List<ProjectRailRow> {
    if (rows.isEmpty()) return rows
    return rows.mapIndexed { index, row ->
        row.withSpan(first = index == 0, last = index == rows.lastIndex)
    }
}
