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
import kotlin.test.assertTrue

/**
 * A rail name grows to three lines and then ellipsises.
 *
 * The rail row may spend at most three `labelSmall` lines on a name: one line at this width holds
 * roughly nine characters, and a fourth line stops the rail being a list. This test is the guard the
 * KDoc has been citing for months — it now exists.
 */
@OptIn(ExperimentalTestApi::class)
class RailNameWrapTest {
    private val longName =
        "Investigate why the session rail drops names on narrow phones and fix the wrapping rules"

    @Test
    fun a_long_name_stops_at_three_lines() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    Box(modifier = Modifier.size(96.dp, 600.dp)) {
                        SessionRail(
                            state =
                                RailUiModel(
                                    sessions = listOf(SessionUi(id = "s1", title = longName)),
                                    status = RailLoadStatus.Ready,
                                ),
                            onEvent = {},
                        )
                    }
                }
            }
            val b = onNodeWithTag("rail_name_s1", useUnmergedTree = true).getUnclippedBoundsInRoot()
            val nameHeight = (b.bottom - b.top).value
            // labelSmall is 16 sp of leading: three lines is 48 dp, a fourth would be 64 dp.
            assertTrue(nameHeight <= 50f, "name took $nameHeight — more than three lines")
            assertTrue(nameHeight > 30f, "name took $nameHeight — did not wrap at all")
        }

    @Test
    fun a_short_name_does_not_reserve_three_lines() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    Box(modifier = Modifier.size(96.dp, 600.dp)) {
                        SessionRail(
                            state =
                                RailUiModel(
                                    sessions = listOf(SessionUi(id = "s1", title = "Taxes")),
                                    status = RailLoadStatus.Ready,
                                ),
                            onEvent = {},
                        )
                    }
                }
            }
            val b = onNodeWithTag("rail_name_s1", useUnmergedTree = true).getUnclippedBoundsInRoot()
            val nameHeight = (b.bottom - b.top).value
            assertTrue(nameHeight < 30f, "short name took $nameHeight — space is pre-reserved")
        }
}
