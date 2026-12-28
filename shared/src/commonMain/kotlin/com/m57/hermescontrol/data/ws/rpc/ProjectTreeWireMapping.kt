package com.m57.hermescontrol.data.ws.rpc

import com.m57.hermescontrol.data.ws.ProjectTree
import com.m57.hermescontrol.data.ws.ProjectTreeLane
import com.m57.hermescontrol.data.ws.ProjectTreeNode
import com.m57.hermescontrol.data.ws.ProjectTreeRepo
import com.m57.hermescontrol.data.ws.ProjectTreeSession
import com.m57.hermescontrol.data.ws.rpc.generated.ProjectTreeLane as WireProjectTreeLane
import com.m57.hermescontrol.data.ws.rpc.generated.ProjectTreeNode as WireProjectTreeNode
import com.m57.hermescontrol.data.ws.rpc.generated.ProjectTreeRepo as WireProjectTreeRepo
import com.m57.hermescontrol.data.ws.rpc.generated.ProjectTreeSession as WireProjectTreeSession
import com.m57.hermescontrol.data.ws.rpc.generated.ProjectsProjectSessionsParams as WireProjectsProjectSessionsParams
import com.m57.hermescontrol.data.ws.rpc.generated.ProjectsProjectSessionsResult as WireProjectsProjectSessionsResult
import com.m57.hermescontrol.data.ws.rpc.generated.ProjectsTreeParams as WireProjectsTreeParams
import com.m57.hermescontrol.data.ws.rpc.generated.ProjectsTreeResult as WireProjectsTreeResult

/**
 * Explicit wire → domain boundary for the server-owned project rail.
 *
 * The generated wire DTO owns the schema (counts are `Long`, lists nullable); the rail's domain
 * model keeps `Int` counts and non-null lists. The mapper is the one place where the two shapes
 * meet: nullable lists default to empty, and an integral count that does not fit `Int` fails
 * decode loudly instead of wrapping.
 */
internal fun WireProjectsTreeResult.toDomain(): ProjectTree =
    ProjectTree(
        projects = projects.map { it.toDomain() },
        activeId = activeId,
        scopedSessionIds = scopedSessionIds.orEmpty(),
    )

/** `projects.project_sessions` bundles the page under `project`; an absent project is null. */
internal fun WireProjectsProjectSessionsResult.toDomain(): ProjectTreeNode? = project?.toDomain()

internal fun WireProjectTreeNode.toDomain(): ProjectTreeNode =
    ProjectTreeNode(
        id = id,
        label = label,
        path = path,
        color = color,
        icon = icon,
        isAuto = isAuto,
        isNoProject = isNoProject,
        folders = folders,
        sessionCount = sessionCount.toCountInt(),
        lastActive = lastActive,
        totalTokens = totalTokens.toCountInt(),
        totalCostUsd = totalCostUsd,
        repos = repos.orEmpty().map { it.toDomain() },
        previewSessions = previewSessions.orEmpty().map { it.toDomain() },
        sessionIds = sessionIds.orEmpty(),
        hasMore = hasMore,
        nextCursor = nextCursor,
        shelfSessions = shelfSessions?.map { it.toDomain() },
    )

internal fun WireProjectTreeRepo.toDomain(): ProjectTreeRepo =
    ProjectTreeRepo(
        id = id,
        label = label,
        path = path,
        groups = groups.orEmpty().map { it.toDomain() },
        sessionCount = sessionCount.toCountInt(),
    )

internal fun WireProjectTreeLane.toDomain(): ProjectTreeLane =
    ProjectTreeLane(
        id = id,
        label = label,
        path = path,
        isMain = isMain,
        isKanban = isKanban,
        isGit = isGit,
        sessions = sessions.orEmpty().map { it.toDomain() },
        sessionCount = sessionCount?.toCountInt(),
    )

internal fun WireProjectTreeSession.toDomain(): ProjectTreeSession =
    ProjectTreeSession(
        id = id,
        title = title,
        preview = preview,
        source = source,
        model = model,
        startedAt = startedAt,
        endedAt = endedAt,
        lastActive = lastActive,
        messageCount = messageCount.toCountInt(),
        toolCallCount = toolCallCount.toCountInt(),
        inputTokens = inputTokens.toCountInt(),
        outputTokens = outputTokens.toCountInt(),
        isActive = isActive,
        cwd = cwd,
        gitBranch = gitBranch,
        gitRepoRoot = gitRepoRoot,
        projectId = projectId,
        parentSessionId = parentSessionId,
        pinned = pinned,
        unread = unread,
        archived = archived,
        actualCostUsd = actualCostUsd,
        estimatedCostUsd = estimatedCostUsd,
        handoffPlatform = handoffPlatform,
        handoffState = handoffState,
        lineageRootId = lineageRootId,
        lineageIds = lineageIds,
        continuationKind = continuationKind,
        profile = profile,
        resetFrom = resetFrom,
        branchedFrom = branchedFrom,
        forkAfterRowId = forkAfterRowId?.toCountInt(),
        firstBranchMessage = firstBranchMessage,
        titleSource = titleSource,
    )

internal fun ProjectsTreeParams.toWire(): WireProjectsTreeParams =
    WireProjectsTreeParams(perProjectLimit = perProjectLimit?.toLong())

internal fun ProjectsProjectSessionsParams.toWire(): WireProjectsProjectSessionsParams =
    WireProjectsProjectSessionsParams(
        projectId = projectId,
        limit = limit?.toLong(),
        cursor = cursor,
    )

private fun Long.toCountInt(): Int {
    require(this in Int.MIN_VALUE..Int.MAX_VALUE) { "wire count $this does not fit Int" }
    return toInt()
}
