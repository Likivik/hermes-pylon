package com.m57.hermescontrol.ui.chat.rail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.data.ws.ProjectTree
import com.m57.hermescontrol.data.ws.ProjectTreeLane
import com.m57.hermescontrol.data.ws.ProjectTreeNode
import com.m57.hermescontrol.data.ws.ProjectTreeRepo
import com.m57.hermescontrol.data.ws.ProjectTreeSession
import com.m57.hermescontrol.theme.HermesControlTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SessionRailControlsTest {
    private val now = 1_800_000_000L
    private val day = 24L * 60L * 60L

    private fun session(
        id: String,
        pinned: Boolean? = null,
        source: String = "local",
        lastActive: Double = (now - 60L).toDouble(),
    ): ProjectTreeSession =
        ProjectTreeSession(
            id = id,
            title = "Session $id",
            source = source,
            pinned = pinned,
            lastActive = lastActive,
            startedAt = lastActive,
        )

    private fun project(
        id: String,
        label: String,
        sessions: List<ProjectTreeSession>,
        noProject: Boolean = false,
        hasMore: Boolean = false,
        nextCursor: String? = null,
        previewOnly: Boolean = false,
    ): ProjectTreeNode {
        val lane =
            ProjectTreeLane(
                id = "g-$id",
                label = "main",
                sessions = if (previewOnly) emptyList() else sessions,
                sessionCount = sessions.size,
            )
        return ProjectTreeNode(
            id = id,
            label = label,
            isNoProject = noProject,
            sessionCount = sessions.size,
            repos =
                listOf(
                    ProjectTreeRepo(id = "r-$id", label = "repo", groups = listOf(lane), sessionCount = sessions.size),
                ),
            previewSessions = if (previewOnly) sessions else emptyList(),
            sessionIds = sessions.map { it.id },
            hasMore = hasMore,
            nextCursor = nextCursor,
        )
    }

    private fun model(
        prefs: RailPreferences = RailPreferences(),
        expanded: Set<String> = setOf("p-1"),
        oldExpanded: Set<String> = emptySet(),
        loading: Set<String> = emptySet(),
    ): RailUiModel {
        val tree =
            ProjectTree(
                projects =
                    listOf(
                        project(
                            id = "p-1",
                            label = "Project One",
                            sessions =
                                listOf(
                                    session("s-pin", pinned = true, lastActive = (now - 30 * day).toDouble()),
                                    session("s-fresh", source = "local"),
                                    session("s-old", lastActive = (now - 8 * day).toDouble()),
                                    session("s-tg", source = "telegram"),
                                ),
                        ),
                        project(
                            id = "home",
                            label = "Home",
                            sessions = listOf(session("s-home")),
                            noProject = true,
                        ),
                    ),
            )
        val built =
            projectRailRows(
                tree = tree,
                expandedProjectIds = expanded,
                currentSessionId = null,
                preferences = prefs,
                nowSeconds = now,
                oldExpandedProjectIds = oldExpanded,
                loadingProjectIds = loading,
            )
        return RailUiModel(
            rows = built.rows,
            preferences = prefs,
            projects = built.projects,
            sources = built.sources,
            status = RailLoadStatus.Ready,
        )
    }

    @Test
    fun `pin badge replaces the old dot and the old section toggles`() =
        runComposeUiTest {
            val events = mutableListOf<RailEvent>()
            setContent {
                HermesControlTheme {
                    Box(modifier = Modifier.size(80.dp, 700.dp)) {
                        SessionRail(state = model(), onEvent = { events += it })
                    }
                }
            }

            assertTrue(onAllNodesWithTag("pinned_badge", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
            assertTrue(onAllNodesWithTag("pinned_dot", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

            onNodeWithTag("rail_old_p-1").performClick()
            assertEquals(listOf<RailEvent>(RailEvent.ToggleOld("p-1")), events)
        }

    @Test
    fun `expanded header is compact and shares the group span`() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    Box(modifier = Modifier.size(80.dp, 700.dp)) {
                        SessionRail(state = model(expanded = setOf("p-1")), onEvent = {})
                    }
                }
            }

            val expandedHeight = onNodeWithTag("rail_project_p-1").fetchSemanticsNode().size.height
            val collapsedHeight = onNodeWithTag("rail_project_home").fetchSemanticsNode().size.height
            assertTrue(expandedHeight * 2 <= collapsedHeight, "expanded $expandedHeight vs collapsed $collapsedHeight")

            assertTrue(onAllNodesWithTag("rail_fade_top").fetchSemanticsNodes().isNotEmpty())
            assertTrue(onAllNodesWithTag("rail_fade_bottom").fetchSemanticsNodes().isNotEmpty())
        }

    @Test
    fun `controls menu emits expand collapse and sort events`() =
        runComposeUiTest {
            val events = mutableListOf<RailEvent>()
            setContent {
                HermesControlTheme {
                    Box(modifier = Modifier.size(80.dp, 700.dp)) {
                        SessionRail(state = model(expanded = emptySet()), onEvent = { events += it })
                    }
                }
            }

            fun openAndClick(tag: String) {
                onNodeWithTag("rail_controls").performClick()
                onNodeWithTag(tag).performClick()
            }

            openAndClick("rail_expand_all")
            openAndClick("rail_collapse_all")
            openAndClick("rail_group_name")
            openAndClick("rail_session_created")
            openAndClick("rail_session_name")
            openAndClick("rail_pinned_only")
            openAndClick("rail_source_telegram")
            openAndClick("rail_project_all")
            openAndClick("rail_project_option___ungrouped__")

            assertEquals(
                listOf(
                    RailEvent.ExpandAll,
                    RailEvent.CollapseAll,
                    RailEvent.SetGroupOrder(RailGroupOrder.NAME),
                    RailEvent.SetSessionOrder(RailSessionOrder.CREATED),
                    RailEvent.SetSessionOrder(RailSessionOrder.NAME),
                    RailEvent.SetPinnedOnly(true),
                    RailEvent.SetSource("telegram"),
                    RailEvent.SetProjectFilter(null),
                    RailEvent.SetProjectFilter(setOf("p-1")),
                ),
                events,
            )
        }

    @Test
    fun `active session out of view is not scrolled without an external reveal request`() =
        runComposeUiTest {
            val sessions = (1..30).map { index -> session("s-$index", lastActive = (now - 60L - index).toDouble()) }
            val tree = ProjectTree(projects = listOf(project(id = "p-1", label = "Long", sessions = sessions)))
            val built = projectRailRows(tree, setOf("p-1"), "s-30", RailPreferences(), now)
            val state = RailUiModel(rows = built.rows, currentSessionId = "s-30", status = RailLoadStatus.Ready)

            setContent {
                HermesControlTheme {
                    Box(modifier = Modifier.size(80.dp, 220.dp)) {
                        SessionRail(state = state, onEvent = {})
                    }
                }
            }
            waitForIdle()

            assertTrue(onAllNodesWithTag("rail_item_s-1").fetchSemanticsNodes().isNotEmpty())
            assertTrue(
                onAllNodesWithTag("rail_item_s-30").fetchSemanticsNodes().isEmpty(),
                "active row changed the rail scroll position without an external navigation request",
            )
        }

    @Test
    fun `external reveal request scrolls its session into view`() =
        runComposeUiTest {
            val sessions = (1..30).map { index -> session("s-$index", lastActive = (now - 60L - index).toDouble()) }
            val tree = ProjectTree(projects = listOf(project(id = "p-1", label = "Long", sessions = sessions)))
            val built = projectRailRows(tree, setOf("p-1"), "s-30", RailPreferences(), now)
            val state =
                RailUiModel(
                    rows = built.rows,
                    currentSessionId = "s-30",
                    revealRequest = RailRevealRequest(sessionId = "s-30", sequence = 1),
                    status = RailLoadStatus.Ready,
                )

            setContent {
                HermesControlTheme {
                    Box(modifier = Modifier.size(80.dp, 220.dp)) {
                        SessionRail(state = state, onEvent = {})
                    }
                }
            }
            waitForIdle()

            assertTrue(
                onAllNodesWithTag("rail_item_s-30").fetchSemanticsNodes().isNotEmpty(),
                "external navigation did not reveal its target row",
            )
        }
}
