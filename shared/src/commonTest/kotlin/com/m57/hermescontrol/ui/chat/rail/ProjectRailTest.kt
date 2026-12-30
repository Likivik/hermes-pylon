package com.m57.hermescontrol.ui.chat.rail

import com.m57.hermescontrol.data.ws.ProjectTree
import com.m57.hermescontrol.data.ws.ProjectTreeLane
import com.m57.hermescontrol.data.ws.ProjectTreeNode
import com.m57.hermescontrol.data.ws.ProjectTreeRepo
import com.m57.hermescontrol.data.ws.ProjectTreeSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProjectRailTest {
    private val now = 1_800_000_000L
    private val day = 24L * 60L * 60L

    private fun session(
        id: String,
        pinned: Boolean? = null,
        archived: Boolean? = null,
        source: String? = "local",
        lastActive: Double? = (now - 60L).toDouble(),
        startedAt: Double? = lastActive,
        title: String? = "Session $id",
        messageCount: Int = 0,
    ): ProjectTreeSession =
        ProjectTreeSession(
            id = id,
            title = title,
            source = source,
            pinned = pinned,
            archived = archived,
            lastActive = lastActive,
            startedAt = startedAt,
            messageCount = messageCount,
        )

    private fun project(
        id: String = "p-1",
        label: String = "Hermes",
        color: String? = "blue",
        count: Int = 0,
        preview: List<ProjectTreeSession> = emptyList(),
        shelf: List<ProjectTreeSession> = emptyList(),
        repos: List<ProjectTreeRepo> = emptyList(),
        hasMore: Boolean? = false,
        nextCursor: String? = null,
        noProject: Boolean = false,
        lastActive: Double = 0.0,
    ): ProjectTreeNode =
        ProjectTreeNode(
            id = id,
            label = label,
            color = color,
            icon = "rocket",
            isNoProject = noProject,
            lastActive = lastActive,
            sessionCount = count,
            repos = repos,
            previewSessions = preview,
            sessionIds = (preview + shelf).map { it.id }.distinct(),
            hasMore = hasMore,
            nextCursor = nextCursor,
            shelfSessions = shelf,
        )

    private fun lane(
        id: String = "g-1",
        sessions: List<ProjectTreeSession>,
    ): ProjectTreeLane =
        ProjectTreeLane(
            id = id,
            label = "main",
            isMain = true,
            isGit = true,
            sessions = sessions,
            sessionCount = sessions.size,
        )

    private fun repo(
        id: String = "r-1",
        lanes: List<ProjectTreeLane>,
    ): ProjectTreeRepo =
        ProjectTreeRepo(
            id = id,
            label = "hermes",
            groups = lanes,
            sessionCount = lanes.sumOf { it.sessionCount ?: 0 },
        )

    private fun hydrated(
        id: String = "p-1",
        label: String = "Hermes",
        sessions: List<ProjectTreeSession>,
        shelf: List<ProjectTreeSession> = emptyList(),
        hasMore: Boolean = false,
        nextCursor: String? = null,
        noProject: Boolean = false,
        lastActive: Double = 0.0,
    ): ProjectTreeNode =
        project(
            id = id,
            label = label,
            count = sessions.size,
            repos = listOf(repo(lanes = listOf(lane(sessions = sessions)))),
            shelf = shelf,
            hasMore = hasMore,
            nextCursor = nextCursor,
            noProject = noProject,
            lastActive = lastActive,
        )

    private fun rows(
        tree: ProjectTree,
        expanded: Set<String> = emptySet(),
        current: String? = null,
        prefs: RailPreferences = RailPreferences(),
        oldExpanded: Set<String> = emptySet(),
        loading: Set<String> = emptySet(),
    ): List<ProjectRailRow> =
        projectRailRows(
            tree = tree,
            expandedProjectIds = expanded,
            currentSessionId = current,
            preferences = prefs,
            nowSeconds = now,
            oldExpandedProjectIds = oldExpanded,
            loadingProjectIds = loading,
        ).rows

    private fun sessionIds(rows: List<ProjectRailRow>): List<String> =
        rows.filterIsInstance<ProjectRailRow.Session>().map { it.session.id }

    @Test
    fun `explicit project groups come first and ungrouped last under both group orders`() {
        val home = project(id = "home", label = "Home", noProject = true, lastActive = now.toDouble() - 10)
        val zeta = project(id = "zeta", label = "Zeta", lastActive = now.toDouble() - 20)
        val alpha = project(id = "alpha", label = "Alpha", lastActive = now.toDouble() - 5)
        val tree = ProjectTree(projects = listOf(home, zeta, alpha))

        val byName = rows(tree, prefs = RailPreferences(groupOrder = RailGroupOrder.NAME))
        assertEquals(
            listOf("alpha", "zeta", "home"),
            byName.filterIsInstance<ProjectRailRow.Header>().map { it.projectId },
        )

        val byRecent = rows(tree, prefs = RailPreferences(groupOrder = RailGroupOrder.RECENT))
        assertEquals(
            listOf("alpha", "zeta", "home"),
            byRecent.filterIsInstance<ProjectRailRow.Header>().map { it.projectId },
        )
    }

    @Test
    fun `archived and cron sessions are excluded while empty sessions remain`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        hydrated(
                            sessions =
                                listOf(
                                    session("archived", archived = true),
                                    session("cron", source = "cron"),
                                    session("empty", title = null, messageCount = 0),
                                ),
                        ),
                    ),
            )

        val result = rows(tree, expanded = setOf("p-1"))

        assertEquals(listOf("empty"), sessionIds(result))
        assertEquals(1, (result.first() as ProjectRailRow.Header).count)
    }

    @Test
    fun `pinned sessions are first and exempt from the old fold`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        hydrated(
                            sessions =
                                listOf(
                                    session("pinned-old", pinned = true, lastActive = (now - 30 * day).toDouble()),
                                    session("fresh", lastActive = (now - day).toDouble()),
                                    session("old", lastActive = (now - 8 * day).toDouble()),
                                ),
                        ),
                    ),
            )

        val collapsedOld = rows(tree, expanded = setOf("p-1"))
        assertEquals(listOf("pinned-old", "fresh"), sessionIds(collapsedOld))
        val old = assertIs<ProjectRailRow.Old>(collapsedOld.last { it is ProjectRailRow.Old })
        assertEquals(1, old.count)
        assertFalse(old.expanded)
        assertEquals(1, (collapsedOld.first() as ProjectRailRow.Header).pinnedCount)

        val expandedOld = rows(tree, expanded = setOf("p-1"), oldExpanded = setOf("p-1"))
        assertEquals(listOf("pinned-old", "fresh", "old"), sessionIds(expandedOld))
        assertTrue(expandedOld.filterIsInstance<ProjectRailRow.Old>().single().expanded)
    }

    @Test
    fun `unknown timestamps are fresh and the seven day boundary is deterministic`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        hydrated(
                            sessions =
                                listOf(
                                    session("unknown", lastActive = null, startedAt = null),
                                    session("boundary", lastActive = (now - 7 * day).toDouble()),
                                    session("just-fresh", lastActive = (now - 7 * day + 1).toDouble()),
                                ),
                        ),
                    ),
            )

        val result = rows(tree, expanded = setOf("p-1"))

        assertEquals(listOf("just-fresh", "unknown"), sessionIds(result))
        assertEquals(1, result.filterIsInstance<ProjectRailRow.Old>().single().count)
    }

    @Test
    fun `session orders are recent activity created and name`() {
        val sessions =
            listOf(
                session("a", lastActive = (now - 300).toDouble(), startedAt = (now - 100).toDouble(), title = "Bravo"),
                session("b", lastActive = (now - 100).toDouble(), startedAt = (now - 300).toDouble(), title = "alpha"),
                session(
                    "c",
                    lastActive = (now - 200).toDouble(),
                    startedAt = (now - 200).toDouble(),
                    title = "Charlie",
                ),
            )
        val tree = ProjectTree(projects = listOf(hydrated(sessions = sessions)))

        assertEquals(
            listOf("b", "c", "a"),
            sessionIds(
                rows(
                    tree,
                    expanded = setOf("p-1"),
                    prefs = RailPreferences(sessionOrder = RailSessionOrder.RECENT_ACTIVITY),
                ),
            ),
        )
        assertEquals(
            listOf("a", "c", "b"),
            sessionIds(
                rows(tree, expanded = setOf("p-1"), prefs = RailPreferences(sessionOrder = RailSessionOrder.CREATED)),
            ),
        )
        assertEquals(
            listOf("b", "a", "c"),
            sessionIds(
                rows(tree, expanded = setOf("p-1"), prefs = RailPreferences(sessionOrder = RailSessionOrder.NAME)),
            ),
        )
    }

    @Test
    fun `pinned only filter hides unpinned sessions and the old section`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        hydrated(
                            sessions =
                                listOf(
                                    session("pinned", pinned = true),
                                    session("old-pinned", pinned = true, lastActive = (now - 20 * day).toDouble()),
                                    session("plain"),
                                    session("old", lastActive = (now - 20 * day).toDouble()),
                                ),
                        ),
                    ),
            )

        val result = rows(tree, expanded = setOf("p-1"), prefs = RailPreferences(pinnedOnly = true))

        assertEquals(listOf("pinned", "old-pinned"), sessionIds(result))
        assertTrue(result.none { it is ProjectRailRow.Old })
        assertEquals(2, (result.first() as ProjectRailRow.Header).count)
    }

    @Test
    fun `source filter keeps matching empty sessions and exposes filter options`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        hydrated(
                            sessions =
                                listOf(
                                    session("local-empty", source = "local", title = null, messageCount = 0),
                                    session("tg", source = "telegram"),
                                    session("cron", source = "cron"),
                                    session("archived", source = "local", archived = true),
                                ),
                        ),
                    ),
            )

        val all = projectRailRows(tree, setOf("p-1"), null, RailPreferences(), now)
        assertEquals(listOf("local", "telegram"), all.sources)

        val filtered = rows(tree, expanded = setOf("p-1"), prefs = RailPreferences(source = "local"))
        assertEquals(listOf("local-empty"), sessionIds(filtered))
    }

    @Test
    fun `project multi-select includes the ungrouped sentinel and keeps unloaded projects out`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        hydrated(id = "p-1", label = "One", sessions = listOf(session("s-1"))),
                        hydrated(id = "p-2", label = "Two", sessions = listOf(session("s-2"))),
                        hydrated(id = "home", label = "Home", sessions = listOf(session("s-3")), noProject = true),
                    ),
            )

        val result =
            projectRailRows(
                tree = tree,
                expandedProjectIds = setOf("p-1", "p-2", "home"),
                currentSessionId = null,
                preferences = RailPreferences(selectedProjects = setOf("p-1", UNGROUPED_PROJECT_ID)),
                nowSeconds = now,
            )

        assertEquals(listOf("p-1", "home"), result.rows.filterIsInstance<ProjectRailRow.Header>().map { it.projectId })
        assertEquals(listOf("p-1", "p-2", UNGROUPED_PROJECT_ID), result.projects.map { it.id })
        assertEquals(listOf("s-1", "s-3"), sessionIds(result.rows))
    }

    @Test
    fun `an unloaded paged project never shows its preview as a complete list`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        project(
                            count = 9,
                            preview = listOf(session("s-1"), session("s-2")),
                            hasMore = true,
                            nextCursor = "cursor-1",
                        ),
                    ),
            )

        val idle = rows(tree, expanded = setOf("p-1"))
        assertEquals(
            listOf(ProjectRailRow.Header::class, ProjectRailRow.LoadMore::class),
            idle.map { it::class },
        )
        assertEquals("cursor-1", (idle[1] as ProjectRailRow.LoadMore).cursor)

        val loading = rows(tree, expanded = setOf("p-1"), loading = setOf("p-1"))
        assertEquals(
            listOf(ProjectRailRow.Header::class, ProjectRailRow.Loading::class),
            loading.map { it::class },
        )

        val truncated =
            rows(
                tree.copy(projects = listOf(project(count = 9, preview = listOf(session("s-1")), hasMore = null))),
                expanded = setOf("p-1"),
            )
        assertEquals(
            listOf(ProjectRailRow.Header::class, ProjectRailRow.Truncated::class),
            truncated.map { it::class },
        )

        val complete =
            rows(
                tree.copy(
                    projects =
                        listOf(
                            project(count = 2, preview = listOf(session("s-1"), session("s-2")), hasMore = false),
                        ),
                ),
                expanded = setOf("p-1"),
            )
        assertEquals(listOf("s-1", "s-2"), sessionIds(complete))
    }

    @Test
    fun `a hydrated paged project shows loaded rows plus the next page cursor`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        hydrated(
                            sessions = listOf(session("s-1"), session("s-2")),
                            shelf = listOf(session("s-2", pinned = true), session("s-3", pinned = true)),
                            hasMore = true,
                            nextCursor = "cursor-2",
                        ),
                    ),
            )

        val result = rows(tree, expanded = setOf("p-1"))

        assertEquals(listOf("s-3", "s-1", "s-2"), sessionIds(result))
        val more = assertIs<ProjectRailRow.LoadMore>(result.last())
        assertEquals("cursor-2", more.cursor)
    }

    @Test
    fun `auto load picks only expanded unloaded paged projects once`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        project(
                            id = "p-1",
                            count = 5,
                            preview = listOf(session("s-1")),
                            hasMore = true,
                            nextCursor = "c-1",
                        ),
                        project(
                            id = "p-2",
                            count = 5,
                            preview = listOf(session("s-2")),
                            hasMore = true,
                            nextCursor = "c-2",
                        ),
                        hydrated(id = "p-3", sessions = listOf(session("s-3")), hasMore = true, nextCursor = "c-3"),
                        project(id = "p-4", count = 5, preview = listOf(session("s-4")), hasMore = null),
                        project(
                            id = "p-5",
                            count = 5,
                            preview = listOf(session("s-5")),
                            hasMore = true,
                            nextCursor = "c-5",
                        ),
                        project(
                            id = "p-6",
                            count = 5,
                            preview = listOf(session("s-6")),
                            hasMore = true,
                            nextCursor = "c-6",
                        ),
                    ),
            )

        val requests =
            autoLoadProjects(
                tree = tree,
                expandedProjectIds = setOf("p-1", "p-2", "p-3", "p-4", "p-5", "p-6"),
                attemptedKeys = setOf("p-2|c-2", "p-5|c-5"),
                loadingProjectIds = setOf("p-6"),
            )

        assertEquals(listOf("p-1" to "c-1"), requests)
    }

    @Test
    fun `expanding the owner on switch adds it without collapsing other groups`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        project(id = "p-1", preview = listOf(session("s-1")), hasMore = false),
                        project(id = "p-2", preview = listOf(session("s-2")), hasMore = false),
                        project(id = "home", preview = listOf(session("s-3")), hasMore = false, noProject = true),
                    ),
            )

        assertEquals(setOf("p-1", "p-2"), expandOwner(setOf("p-1"), tree, "s-2"))
        assertEquals(setOf("p-1", "home"), expandOwner(setOf("p-1"), tree, "s-3"))
        assertEquals(setOf("p-1"), expandOwner(setOf("p-1"), tree, "missing"))
    }

    @Test
    fun `collapsed headers keep server counts and expanded complete headers count visible sessions`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        project(
                            count = 7,
                            preview = listOf(session("s-1", pinned = true)),
                            shelf = listOf(session("s-2", pinned = true), session("s-3")),
                            hasMore = false,
                        ),
                    ),
            )

        val collapsed = rows(tree)
        val header = assertIs<ProjectRailRow.Header>(collapsed.single())
        assertEquals(7, header.count)
        assertEquals(2, header.pinnedCount)
        assertTrue(header.collapsed)
        assertTrue(header.firstInGroup)
        assertTrue(header.lastInGroup)

        val expanded = rows(tree, expanded = setOf("p-1"))
        val expandedHeader = expanded.first() as ProjectRailRow.Header
        assertEquals(3, expandedHeader.count)
        assertFalse(expandedHeader.collapsed)
    }

    @Test
    fun `project filter toggle never leaves an empty selection and normalizes all back to null`() {
        val all = setOf("p-1", "p-2", UNGROUPED_PROJECT_ID)

        val minusOne = RailPreferences().withProjectToggled("p-2", all)
        assertEquals(setOf("p-1", UNGROUPED_PROJECT_ID), minusOne.selectedProjects)

        val backToAll = minusOne.withProjectToggled("p-2", all)
        assertEquals(null, backToAll.selectedProjects)

        val onlyOne = RailPreferences(selectedProjects = setOf("p-1")).withProjectToggled("p-1", all)
        assertEquals(null, onlyOne.selectedProjects)
    }

    @Test
    fun `an expanded project with no sessions still emits its header as the group span`() {
        val tree = ProjectTree(projects = listOf(project(count = 0)))

        val result = rows(tree, expanded = setOf("p-1"))

        val header = assertIs<ProjectRailRow.Header>(result.single())
        assertFalse(header.collapsed)
        assertTrue(header.firstInGroup)
        assertTrue(header.lastInGroup)
    }
}
