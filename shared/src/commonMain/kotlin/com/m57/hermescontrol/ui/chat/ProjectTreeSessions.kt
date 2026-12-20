package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.ws.ProjectTree
import com.m57.hermescontrol.data.ws.ProjectTreeSession

/** Flat index over server-owned tree rows for title/delete/count lookups, never rail ordering. */
fun ProjectTree.findSession(sessionId: String): ProjectTreeSession? {
    projects.forEach { project ->
        project.previewSessions.firstOrNull { it.id == sessionId }?.let { return it }
        project.repos.forEach { repo ->
            repo.groups.forEach { lane ->
                lane.sessions.firstOrNull { it.id == sessionId }?.let { return it }
            }
        }
        project.shelfSessions.orEmpty().firstOrNull { it.id == sessionId }?.let { return it }
    }
    return null
}

fun ProjectTreeSession.toSessionUi(): SessionUi =
    SessionUi(
        id = id,
        title = title?.takeIf { it.isNotBlank() } ?: "Untitled",
        messageCount = messageCount,
        lastActive = (lastActive ?: startedAt)?.toLong() ?: 0L,
        source = source,
    )

fun ProjectTree.flatSessions(): List<SessionUi> {
    val result = LinkedHashMap<String, SessionUi>()
    for (project in projects) {
        project.previewSessions.forEach { if (it.id !in result) result[it.id] = it.toSessionUi() }
        project.repos.forEach { repo ->
            repo.groups.forEach { lane ->
                lane.sessions.forEach { if (it.id !in result) result[it.id] = it.toSessionUi() }
            }
        }
        project.shelfSessions.orEmpty().forEach { if (it.id !in result) result[it.id] = it.toSessionUi() }
    }
    return result.values.toList()
}
