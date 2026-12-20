package com.m57.hermescontrol.data.ws

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed interface ProjectTreeStatus {
    data object Loading : ProjectTreeStatus

    data object Ready : ProjectTreeStatus

    data object Empty : ProjectTreeStatus

    data class Stale(val reason: String) : ProjectTreeStatus

    data class Unavailable(val reason: String) : ProjectTreeStatus
}

data class ProjectTreeState(
    val tree: ProjectTree? = null,
    val profileKey: String? = null,
    val status: ProjectTreeStatus = ProjectTreeStatus.Loading,
    val refreshing: Boolean = false,
    val loadingProjectIds: Set<String> = emptySet(),
)

class ProjectTreeRepository(
    private val fetchTree: suspend () -> ProjectTree = { ProjectTreeClient().fetchTree() },
    private val fetchProjectPage: suspend (projectId: String, cursor: String?) -> ProjectTreeNode? =
        { projectId, cursor -> ProjectTreeClient().fetchProjectPage(projectId, cursor) },
    private val launch: (suspend () -> Unit) -> Job,
    private val now: () -> Long,
    private val backoffMs: (Int) -> Long,
    private val minIntervalMs: Long,
    private val profileKey: () -> String? = { null },
) {
    private val _state = MutableStateFlow(ProjectTreeState(profileKey = profileKey()))
    val state: StateFlow<ProjectTreeState> = _state.asStateFlow()

    private var seq: Long = 0L
    private var inFlight: Boolean = false
    private var pendingForce: Boolean = false
    private var failures: Int = 0
    private var nextAllowedAt: Long = 0L
    private var lastProfileKey: String? = profileKey()
    private val loadingProjectIds = mutableSetOf<String>()

    fun refresh(force: Boolean) {
        if (inFlight) {
            if (force) pendingForce = true
            return
        }
        val nowMs = now()
        if (!force && nowMs < nextAllowedAt) return
        inFlight = true
        val token = ++seq
        val requestedProfile = profileKey()
        _state.update { it.copy(refreshing = true) }
        launch {
            try {
                val tree = fetchTree()
                if (token != seq) return@launch
                if (requestedProfile != profileKey()) {
                    pendingForce = true
                    return@launch
                }
                failures = 0
                nextAllowedAt = now() + minIntervalMs
                _state.value =
                    ProjectTreeState(
                        tree = tree,
                        profileKey = requestedProfile,
                        status = if (tree.projects.isEmpty()) ProjectTreeStatus.Empty else ProjectTreeStatus.Ready,
                    )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token != seq) return@launch
                failures += 1
                nextAllowedAt = now() + backoffMs(failures)
                val reason = e.message?.takeIf { it.isNotBlank() } ?: "Project tree refresh failed"
                _state.update { current ->
                    if (current.tree != null && current.profileKey == requestedProfile) {
                        current.copy(status = ProjectTreeStatus.Stale(reason), refreshing = false)
                    } else {
                        ProjectTreeState(
                            profileKey = requestedProfile,
                            status = ProjectTreeStatus.Unavailable(reason),
                        )
                    }
                }
            } finally {
                inFlight = false
                _state.update { if (it.refreshing) it.copy(refreshing = false) else it }
                if (pendingForce || requestedProfile != profileKey()) {
                    pendingForce = false
                    refresh(force = true)
                }
            }
        }
    }

    fun onProfileChanged() {
        val newProfile = profileKey()
        if (newProfile == lastProfileKey) return
        lastProfileKey = newProfile
        seq += 1
        failures = 0
        nextAllowedAt = 0L
        pendingForce = true
        _state.value = ProjectTreeState(profileKey = newProfile)
        refresh(force = true)
    }

    fun loadProjectPage(
        projectId: String,
        cursor: String?,
    ) {
        if (!loadingProjectIds.add(projectId)) return
        _state.update { it.copy(loadingProjectIds = it.loadingProjectIds + projectId) }
        launch {
            try {
                val page = fetchProjectPage(projectId, cursor)
                if (page == null) error("Project not found: $projectId")
                _state.update { current ->
                    val tree = current.tree ?: return@update current
                    val projects =
                        tree.projects.map { project ->
                            if (project.id == projectId) mergeProjectPage(project, page) else project
                        }
                    current.copy(tree = tree.copy(projects = projects))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Any page failure can mean a stale/expired cursor. Refetching the tree is the
                // only safe recovery; the server owns cursor validity.
                refresh(force = true)
            } finally {
                loadingProjectIds.remove(projectId)
                _state.update { it.copy(loadingProjectIds = it.loadingProjectIds - projectId) }
            }
        }
    }

    private fun mergeProjectPage(
        existing: ProjectTreeNode,
        page: ProjectTreeNode,
    ): ProjectTreeNode {
        val existingLanes =
            existing.repos.flatMap { it.groups }.associateBy { lane -> lane.id }
        val repos =
            page.repos.map { repo ->
                repo.copy(
                    groups =
                        repo.groups.map { lane ->
                            val combined = LinkedHashMap<String, ProjectTreeSession>()
                            existingLanes[lane.id]?.sessions.orEmpty().forEach { combined[it.id] = it }
                            lane.sessions.forEach { combined[it.id] = it }
                            lane.copy(sessions = combined.values.toList())
                        },
                )
            }
        val sessionIds = LinkedHashSet<String>()
        existing.sessionIds.forEach { sessionIds += it }
        page.sessionIds.forEach { sessionIds += it }
        return page.copy(
            repos = repos,
            sessionIds = sessionIds.toList(),
            shelfSessions = if (page.shelfSessions.isNullOrEmpty()) existing.shelfSessions else page.shelfSessions,
        )
    }
}
