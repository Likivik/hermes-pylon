package com.m57.hermescontrol.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.data.ws.ProjectTreeSession
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.ui.chat.rail.ProjectRailRow
import com.m57.hermescontrol.ui.chat.rail.RailLoadStatus
import com.m57.hermescontrol.ui.chat.rail.RailUiModel
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The rail is part of the chat shell at every width.
 *
 * It used to be a wide-window affordance: a phone got a drawer and no rail at all, which read as
 * "the feature is gone". These three sizes are the ones that mattered — phone portrait, a small
 * desktop window, and a full desktop — and all three must show the same rail.
 *
 * The size is imposed on the container rather than read from the device, so the test runs on any
 * target: `ChatSplitLayout` fills whatever box it is given.
 */
@OptIn(ExperimentalTestApi::class)
class ChatSplitLayoutTest {
    private val oneSession =
        RailUiModel(
            rows =
                listOf(
                    ProjectRailRow.Header(
                        projectId = "p-1",
                        label = "Probe",
                        icon = null,
                        count = 1,
                        pinnedCount = 0,
                        tint = "blue",
                        collapsed = false,
                        firstInGroup = true,
                    ),
                    ProjectRailRow.Session(
                        projectId = "p-1",
                        session = ProjectTreeSession(id = "s1", title = "Probe"),
                        active = false,
                        tint = "blue",
                        lastInGroup = true,
                    ),
                ),
            status = RailLoadStatus.Ready,
        )

    @Test
    fun the_rail_shows_at_phone_width() = assertRailVisible(360, 800)

    @Test
    fun the_rail_shows_at_a_small_window_width() = assertRailVisible(700, 800)

    @Test
    fun the_rail_shows_at_desktop_width() = assertRailVisible(1280, 900)

    private fun assertRailVisible(
        widthDp: Int,
        heightDp: Int,
    ) = runComposeUiTest {
        setContent {
            HermesControlTheme {
                Box(modifier = Modifier.size(widthDp.dp, heightDp.dp)) {
                    ChatSplitLayout(
                        rail = oneSession,
                        onRailEvent = {},
                    ) {
                        Box(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        val railNodes = onAllNodesWithTag("rail_item_s1").fetchSemanticsNodes()
        assertTrue(railNodes.isNotEmpty(), "no rail item at ${widthDp}dp wide")
    }
}
