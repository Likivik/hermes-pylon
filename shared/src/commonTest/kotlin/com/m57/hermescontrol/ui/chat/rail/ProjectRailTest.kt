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
    private fun session(
        id: String,
        pinned: Boolean? = null,
    ): ProjectTreeSession = ProjectTreeSession(id = id, title = "Session $id", pinned = pinned)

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
    ): ProjectTreeNode =
        ProjectTreeNode(
            id = id,
            label = label,
            color = color,
            icon = "rocket",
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

    @Test
    fun `a collapsed project emits one header with exact counts and pin total`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        project(
                            count = 7,
                            preview = listOf(session("s-1", pinned = true)),
                            shelf = listOf(session("s-2", pinned = true), session("s-3")),
                        ),
                    ),
            )

        val rows = projectRailRows(tree = tree, expandedProjectIds = emptySet(), currentSessionId = null)

        val header = assertIs<ProjectRailRow.Header>(rows.single())
        assertEquals("Hermes", header.label)
        assertEquals("blue", header.tint)
        assertEquals(7, header.count)
        assertEquals(2, header.pinnedCount)
        assertTrue(header.collapsed)
        assertTrue(header.firstInGroup)
        assertTrue(header.lastInGroup)
    }

    @Test
    fun `an expanded hydrated single-lane project skips repo and lane headers`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        project(
                            count = 2,
                            repos =
                                listOf(
                                    repo(lanes = listOf(lane(sessions = listOf(session("s-1"), session("s-2"))))),
                                ),
                        ),
                    ),
            )

        val rows = projectRailRows(tree = tree, expandedProjectIds = setOf("p-1"), currentSessionId = "s-2")

        assertEquals(
            listOf(
                ProjectRailRow.Header::class,
                ProjectRailRow.Session::class,
                ProjectRailRow.Session::class,
            ),
            rows.map {
                it::class
            },
        )
        assertTrue(rows.first().firstInGroup)
        assertFalse(rows.first().lastInGroup)
        assertFalse(rows[1].firstInGroup)
        assertFalse(rows[1].lastInGroup)
        assertTrue(rows[2].firstInGroup.not())
        assertTrue(rows[2].lastInGroup)
        assertEquals(listOf("s-1", "s-2"), rows.filterIsInstance<ProjectRailRow.Session>().map { it.session.id })
        assertTrue(rows.filterIsInstance<ProjectRailRow.Session>().last().active)
    }

    @Test
    fun `an expanded project with multiple lanes emits repo and lane headers`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        project(
                            count = 3,
                            repos =
                                listOf(
                                    repo(
                                        lanes =
                                            listOf(
                                                lane("g-1", listOf(session("s-1"))),
                                                lane("g-2", listOf(session("s-2"), session("s-3"))),
                                            ),
                                    ),
                                ),
                        ),
                    ),
            )

        val rows = projectRailRows(tree = tree, expandedProjectIds = setOf("p-1"), currentSessionId = null)

        assertEquals(
            listOf(
                ProjectRailRow.Header::class,
                ProjectRailRow.Repo::class,
                ProjectRailRow.Lane::class,
                ProjectRailRow.Session::class,
                ProjectRailRow.Lane::class,
                ProjectRailRow.Session::class,
                ProjectRailRow.Session::class,
            ),
            rows.map { it::class },
        )
        assertEquals(2, rows.filterIsInstance<ProjectRailRow.Lane>().size)
    }

    @Test
    fun `unhydrated preview rows render without inventing repo or lane headers`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        project(
                            count = 2,
                            preview = listOf(session("s-1"), session("s-2")),
                            repos =
                                listOf(
                                    repo(lanes = listOf(lane(sessions = emptyList()))).copy(
                                        sessionCount = 2,
                                        groups = listOf(lane(sessions = emptyList()).copy(sessionCount = 2)),
                                    ),
                                ),
                        ),
                    ),
            )

        val rows = projectRailRows(tree = tree, expandedProjectIds = setOf("p-1"), currentSessionId = null)

        assertEquals(
            listOf(
                ProjectRailRow.Header::class,
                ProjectRailRow.Session::class,
                ProjectRailRow.Session::class,
            ),
            rows.map {
                it::class
            },
        )
        assertEquals(listOf("s-1", "s-2"), rows.filterIsInstance<ProjectRailRow.Session>().map { it.session.id })
    }

    @Test
    fun `shelf rows are shown without duplicating loaded rows`() {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        project(
                            count = 3,
                            repos =
                                listOf(
                                    repo(lanes = listOf(lane(sessions = listOf(session("s-1"), session("s-2"))))),
                                ),
                            shelf = listOf(session("s-2", pinned = true), session("s-3", pinned = true)),
                            hasMore = false,
                        ),
                    ),
            )

        val rows = projectRailRows(tree = tree, expandedProjectIds = setOf("p-1"), currentSessionId = null)

        assertEquals(listOf("s-1", "s-2", "s-3"), rows.filterIsInstance<ProjectRailRow.Session>().map { it.session.id })
        assertTrue(rows.filterIsInstance<ProjectRailRow.Session>().last().session.pinned == true)
    }

    @Test
    fun `load more and truncated rows follow the server paging state`() {
        val more =
            project(
                id = "p-1",
                count = 5,
                preview = listOf(session("s-1")),
                hasMore = true,
                nextCursor = "cursor-1",
            )
        val truncated =
            project(
                id = "p-2",
                label = "Truncated",
                count = 1,
                preview = listOf(session("s-2")),
                hasMore = null,
            )
        val tree = ProjectTree(projects = listOf(more, truncated), activeId = "p-1")

        val rows = projectRailRows(tree = tree, expandedProjectIds = setOf("p-1", "p-2"), currentSessionId = null)

        val loadMore = assertIs<ProjectRailRow.LoadMore>(rows.first { it is ProjectRailRow.LoadMore })
        assertEquals("p-1", loadMore.projectId)
        assertEquals("cursor-1", loadMore.cursor)
        val truncatedRow = assertIs<ProjectRailRow.Truncated>(rows.first { it is ProjectRailRow.Truncated })
        assertEquals("p-2", truncatedRow.projectId)
    }

    @Test
    fun `an expanded project with no sessions still emits its header as the group span`() {
        val tree = ProjectTree(projects = listOf(project(count = 0)))

        val rows = projectRailRows(tree = tree, expandedProjectIds = setOf("p-1"), currentSessionId = null)

        val header = assertIs<ProjectRailRow.Header>(rows.single())
        assertFalse(header.collapsed)
        assertTrue(header.firstInGroup)
        assertTrue(header.lastInGroup)
    }

    @Test
    fun `default expansion opens the current session project and falls back to active id`() {
        val first = project(id = "p-1", preview = listOf(session("s-1")))
        val second = project(id = "p-2", label = "Second")

        assertEquals(
            setOf("p-1"),
            defaultExpandedProjectIds(ProjectTree(projects = listOf(first, second), activeId = "p-2"), "s-1"),
        )
        assertEquals(
            setOf("p-2"),
            defaultExpandedProjectIds(ProjectTree(projects = listOf(first, second), activeId = "p-2"), "unknown"),
        )
        assertEquals(
            emptySet(),
            defaultExpandedProjectIds(ProjectTree(projects = listOf(first, second), activeId = null), null),
        )
    }
}
