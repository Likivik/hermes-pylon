package com.m57.hermescontrol.data.ws

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProjectTreeRepositoryTest {
    private fun sampleTree(projectId: String = "p-1"): ProjectTree =
        ProjectTree(
            projects =
                listOf(
                    ProjectTreeNode(
                        id = projectId,
                        label = "Hermes",
                        sessionCount = 3,
                        previewSessions = listOf(ProjectTreeSession(id = "s-1")),
                    ),
                ),
            activeId = projectId,
            scopedSessionIds = listOf("s-1"),
        )

    private fun TestScope.repository(
        fetchTree: suspend () -> ProjectTree,
        fetchProjectPage: suspend (String, String?) -> ProjectTreeNode? = { _, _ -> null },
        profile: () -> String? = { "default" },
        now: () -> Long = { 0L },
    ): ProjectTreeRepository =
        ProjectTreeRepository(
            fetchTree = fetchTree,
            fetchProjectPage = fetchProjectPage,
            launch = { block -> this.launch { block() } },
            now = now,
            backoffMs = { 1_000L },
            minIntervalMs = 1_000L,
            profileKey = profile,
        )

    private fun hydratedPage(
        lanes: List<ProjectTreeSession>,
        hasMore: Boolean,
        nextCursor: String?,
    ): ProjectTreeNode =
        ProjectTreeNode(
            id = "p-1",
            label = "Hermes",
            sessionCount = lanes.size,
            repos =
                listOf(
                    ProjectTreeRepo(
                        id = "r-1",
                        label = "hermes",
                        groups =
                            listOf(
                                ProjectTreeLane(
                                    id = "g-1",
                                    label = "main",
                                    isMain = true,
                                    isGit = true,
                                    sessions = lanes,
                                    sessionCount = lanes.size,
                                ),
                            ),
                        sessionCount = lanes.size,
                    ),
                ),
            previewSessions = emptyList(),
            sessionIds = lanes.map { it.id },
            hasMore = hasMore,
            nextCursor = nextCursor,
            shelfSessions = emptyList(),
        )

    @Test
    fun `refresh publishes the server tree as ready`() =
        runTest {
            val repo = repository(fetchTree = { sampleTree() })

            repo.refresh(force = true)
            advanceUntilIdle()

            assertEquals(ProjectTreeStatus.Ready, repo.state.value.status)
            assertEquals("p-1", repo.state.value.tree?.projects?.single()?.id)
            assertEquals("default", repo.state.value.profileKey)
        }

    @Test
    fun `forced refresh during flight runs one coalesced follow-up`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            var calls = 0
            val repo =
                repository(
                    fetchTree = {
                        calls += 1
                        if (calls == 1) gate.await()
                        sampleTree()
                    },
                )

            repo.refresh(force = true)
            runCurrent()
            repo.refresh(force = true)
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(2, calls)
            assertEquals(ProjectTreeStatus.Ready, repo.state.value.status)
        }

    @Test
    fun `refresh failure keeps the last tree and marks it stale`() =
        runTest {
            var fail = false
            val repo =
                repository(
                    fetchTree = {
                        if (fail) error("gateway offline")
                        sampleTree()
                    },
                )

            repo.refresh(force = true)
            advanceUntilIdle()
            fail = true
            repo.refresh(force = true)
            advanceUntilIdle()

            val state = repo.state.value
            assertEquals(ProjectTreeStatus.Stale("gateway offline"), state.status)
            assertEquals("p-1", state.tree?.projects?.single()?.id)
        }

    @Test
    fun `profile change clears the previous snapshot before refetching`() =
        runTest {
            var profile = "a"
            val repo =
                repository(
                    fetchTree = { sampleTree(projectId = profile) },
                    profile = { profile },
                )

            repo.refresh(force = true)
            advanceUntilIdle()
            profile = "b"
            repo.onProfileChanged()
            assertNull(repo.state.value.tree)
            advanceUntilIdle()

            assertEquals("b", repo.state.value.tree?.projects?.single()?.id)
            assertEquals("b", repo.state.value.profileKey)
        }

    @Test
    fun `loading a project hydrates lanes and appends older pages without duplicates`() =
        runTest {
            val pages =
                mapOf(
                    null to
                        hydratedPage(
                            listOf(ProjectTreeSession(id = "s-1"), ProjectTreeSession(id = "s-2")),
                            hasMore = true,
                            nextCursor = "c-1",
                        ),
                    "c-1" to
                        hydratedPage(
                            listOf(ProjectTreeSession(id = "s-2"), ProjectTreeSession(id = "s-3")),
                            hasMore = false,
                            nextCursor = null,
                        ),
                )
            val repo =
                repository(
                    fetchTree = { sampleTree() },
                    fetchProjectPage = { _, cursor -> pages[cursor] },
                )

            repo.refresh(force = true)
            advanceUntilIdle()
            repo.loadProjectPage(projectId = "p-1", cursor = null)
            advanceUntilIdle()
            repo.loadProjectPage(projectId = "p-1", cursor = "c-1")
            advanceUntilIdle()

            val project = repo.state.value.tree?.projects?.single()
            val lane = project?.repos?.single()?.groups?.single()
            assertEquals(listOf("s-1", "s-2", "s-3"), lane?.sessions?.map { it.id })
            assertEquals(false, project?.hasMore)
            assertNull(project?.nextCursor)
        }

    @Test
    fun `a failed project page refreshes the tree and clears the pending cursor`() =
        runTest {
            var treeCalls = 0
            var pageCalls = 0
            val repo =
                repository(
                    fetchTree = {
                        treeCalls += 1
                        sampleTree()
                    },
                    fetchProjectPage = { _, _ ->
                        pageCalls += 1
                        error("cursor expired")
                    },
                )

            repo.refresh(force = true)
            advanceUntilIdle()
            repo.loadProjectPage(projectId = "p-1", cursor = "stale")
            advanceUntilIdle()

            assertEquals(2, treeCalls)
            assertEquals(1, pageCalls)
            assertEquals(ProjectTreeStatus.Ready, repo.state.value.status)
        }
}
