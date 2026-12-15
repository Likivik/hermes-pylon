package com.m57.hermescontrol.ui.chat.rail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.ui.chat.SessionUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Rail geometry: a 64 dp cell, a 56 dp name, and a marker that lives outside the cell.
 *
 * These are the numbers the redesign was argued from — a 56 dp cell with 4 dp of inner side padding
 * gave the name 48 dp and cost it a line on most titles. They are asserted as measured bounds, not
 * as constants, so a stray modifier that re-introduces padding fails here.
 */
@OptIn(ExperimentalTestApi::class)
class RailMetricsTest {
    private val oneSession =
        RailUiModel(
            sessions = listOf(SessionUi(id = "s1", title = "A name long enough to wrap")),
            currentSessionId = "s1",
            status = RailLoadStatus.Ready,
        )

    @Test
    fun the_cell_takes_the_full_column() =
        railTest {
            val cell = onNodeWithTag("rail_item_s1").getUnclippedBoundsInRoot()
            assertEquals(64f, (cell.right - cell.left).value, 0.5f, "cell width")
        }

    @Test
    fun the_surface_is_exactly_the_content_column() =
        railTest {
            val surface = onNodeWithTag("rail_surface").getUnclippedBoundsInRoot()
            assertEquals(64f, (surface.right - surface.left).value, 0.5f, "surface width")
        }

    @Test
    fun the_7dp_gutter_is_outside_the_surface() =
        railTest {
            // The rail sits in a 96 dp box: the surface starts at the 7 dp margin and the cell
            // starts where the surface starts — no internal horizontal padding left anywhere.
            val surface = onNodeWithTag("rail_surface").getUnclippedBoundsInRoot()
            val cell = onNodeWithTag("rail_item_s1").getUnclippedBoundsInRoot()
            assertEquals(7f, surface.left.value, 0.5f, "gutter")
            assertEquals(surface.left.value, cell.left.value, 0.5f, "cell flush with surface")
        }

    @Test
    fun the_name_gets_the_cell_minus_its_own_padding() =
        railTest {
            val name = onNodeWithTag("rail_name_s1", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertEquals(56f, (name.right - name.left).value, 0.5f, "name width")
        }

    @Test
    fun the_active_marker_sits_outside_the_cell() =
        railTest {
            val cell = onNodeWithTag("rail_item_s1").getUnclippedBoundsInRoot()
            val bar = onNodeWithTag("rail_active_bar", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue(bar.left < cell.left, "marker left ${bar.left} should be left of cell ${cell.left}")
            assertEquals(4f, (bar.right - bar.left).value, 0.5f, "marker width")
        }

    private fun railTest(body: androidx.compose.ui.test.ComposeUiTest.() -> Unit) =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    Box(modifier = Modifier.size(96.dp, 600.dp)) {
                        SessionRail(state = oneSession, onEvent = {})
                    }
                }
            }
            body()
        }
}
