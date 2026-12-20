package com.m57.hermescontrol.ui.sessions

import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionTreeItem
import com.m57.hermescontrol.data.model.flattenSessionTree

data class SessionSections(
    val pinned: List<SessionTreeItem>,
    val recent: List<SessionTreeItem>,
)

/** Partitions by the server-owned `pinned` flag; never by a local id store. */
fun buildSessionSections(sessions: List<SessionInfo>): SessionSections {
    val flattened = flattenSessionTree(sessions)
    return SessionSections(
        pinned = flattened.filter { it.session.pinned == true },
        recent = flattened.filter { it.session.pinned != true },
    )
}

fun mergeSessionRows(
    existing: List<SessionInfo>,
    incoming: List<SessionInfo>,
): List<SessionInfo> {
    if (incoming.isEmpty()) return existing
    val incomingIds = incoming.mapTo(mutableSetOf()) { it.id }
    return existing.filterNot { it.id in incomingIds } + incoming
}
