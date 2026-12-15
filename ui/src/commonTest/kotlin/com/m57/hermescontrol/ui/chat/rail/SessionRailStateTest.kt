package com.m57.hermescontrol.ui.chat.rail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.ui.chat.SessionUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * An empty rail must say so.
 *
 * The rail returned before composing anything when it had no rows, whatever the reason. A slow first
 * load and an account with no sessions therefore looked identical: a feature that had been removed.
 * Each status now owns a body, and this test pins which one appears.
 */
@OptIn(ExperimentalTestApi::class)
class SessionRailStateTest {
    @Test
    fun an_empty_account_says_there_are_no_sessions() = assertTagPresent(RailLoadStatus.Empty, "rail_empty")

    @Test
    fun the_first_load_shows_skeletons_not_a_blank_strip() = assertTagPresent(RailLoadStatus.Loading, "rail_loading")

    @Test
    fun a_failed_load_keeps_its_retry_pill() =
        assertTagPresent(
            RailLoadStatus.Unavailable(reason = "offline"),
            "rail_unavailable",
        )

    @Test
    fun rows_replace_every_empty_body() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    Box(modifier = Modifier.size(120.dp, 600.dp)) {
                        SessionRail(
                            state =
                                RailUiModel(
                                    sessions = listOf(SessionUi(id = "s1", title = "Probe")),
                                    status = RailLoadStatus.Ready,
                                ),
                            onEvent = {},
                        )
                    }
                }
            }
            assertEquals(1, onAllNodesWithTag("rail_item_s1").fetchSemanticsNodes().size)
            assertEquals(0, onAllNodesWithTag("rail_empty").fetchSemanticsNodes().size)
            assertEquals(0, onAllNodesWithTag("rail_loading").fetchSemanticsNodes().size)
        }

    private fun assertTagPresent(
        status: RailLoadStatus,
        tag: String,
    ) = runComposeUiTest {
        setContent {
            HermesControlTheme {
                Box(modifier = Modifier.size(120.dp, 600.dp)) {
                    SessionRail(state = RailUiModel(status = status), onEvent = {})
                }
            }
        }
        assertTrue(
            onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty(),
            "expected $tag for status $status",
        )
    }
}
