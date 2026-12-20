package com.m57.hermescontrol.ui.chat.rail

import com.m57.hermescontrol.data.ws.ProjectTreeStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RailStatusMappingTest {
    @Test
    fun loadingStaysLoading() {
        assertEquals(RailLoadStatus.Loading, railLoadStatusOf(ProjectTreeStatus.Loading))
    }

    @Test
    fun readyAndEmptyPassThrough() {
        assertEquals(RailLoadStatus.Ready, railLoadStatusOf(ProjectTreeStatus.Ready))
        assertEquals(RailLoadStatus.Empty, railLoadStatusOf(ProjectTreeStatus.Empty))
    }

    @Test
    fun staleAndUnavailableBothBecomeVisibleUnavailable() {
        val stale = assertIs<RailLoadStatus.Unavailable>(railLoadStatusOf(ProjectTreeStatus.Stale("boom")))
        assertEquals("boom", stale.reason)
        val unavailable =
            assertIs<RailLoadStatus.Unavailable>(railLoadStatusOf(ProjectTreeStatus.Unavailable("no tree")))
        assertEquals("no tree", unavailable.reason)
    }
}
