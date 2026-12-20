package com.m57.hermescontrol.ui.chat.rail

import com.m57.hermescontrol.data.ws.ProjectTreeStatus

/**
 * Turn one project-tree outcome into the rail's visible state.
 *
 * Kept pure so the mapping is unit-tested without a ViewModel: the whole point
 * of the status is that a failure never looks like "no sessions".
 */
fun railLoadStatusOf(status: ProjectTreeStatus): RailLoadStatus =
    when (status) {
        ProjectTreeStatus.Loading -> RailLoadStatus.Loading
        ProjectTreeStatus.Ready -> RailLoadStatus.Ready
        ProjectTreeStatus.Empty -> RailLoadStatus.Empty
        is ProjectTreeStatus.Stale -> RailLoadStatus.Unavailable(reason = status.reason)
        is ProjectTreeStatus.Unavailable -> RailLoadStatus.Unavailable(reason = status.reason)
    }
