package com.m57.hermescontrol.ui.chat.rail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.ui.chat.ChatSplitLayout
import com.m57.hermescontrol.ui.chat.SessionUi
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The drawer keeps its screen-wide drag, and the rail must not swallow it.
 *
 * The rail lives on the same leading edge the drawer's drag crosses, so the two have to coexist:
 * a horizontal drag that starts on a rail item still opens the drawer, while a vertical drag inside
 * the rail scrolls the rail and leaves the drawer shut.
 */
@OptIn(ExperimentalTestApi::class)
class RailDrawerCoexistenceTest {
    private val oneSession =
        RailUiModel(
            sessions = listOf(SessionUi(id = "s1", title = "Probe")),
            status = RailLoadStatus.Ready,
        )

    @Test
    fun a_horizontal_drag_from_the_rail_still_opens_the_drawer() =
        drawerTest { state ->
            // A drag that only crosses the 56 dp item is under the drawer's open threshold and
            // snaps back — correct behaviour, useless as a test. This one travels far enough to
            // settle open, which is what proves the rail did not eat the gesture.
            onNodeWithTag("rail_item_s1").performTouchInput {
                swipe(start = center, end = center + Offset(width * 6f, 0f), durationMillis = 200)
            }
            waitForIdle()
            assertEquals(DrawerValue.Open, state.currentValue)
        }

    @Test
    fun a_vertical_drag_inside_the_rail_leaves_the_drawer_shut() =
        drawerTest { state ->
            onNodeWithTag("rail_item_s1").performTouchInput { swipeUp() }
            waitForIdle()
            assertEquals(DrawerValue.Closed, state.currentValue)
        }

    private fun drawerTest(body: androidx.compose.ui.test.ComposeUiTest.(DrawerState) -> Unit) =
        runComposeUiTest {
            lateinit var drawerState: DrawerState
            setContent {
                HermesControlTheme {
                    drawerState = rememberDrawerState(DrawerValue.Closed)
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        gesturesEnabled = true,
                        drawerContent = {
                            Box(modifier = Modifier.size(280.dp, 600.dp))
                        },
                    ) {
                        Box(modifier = Modifier.size(360.dp, 600.dp)) {
                            ChatSplitLayout(rail = oneSession, onRailEvent = {}) {
                                Box(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            body(drawerState)
        }
}
