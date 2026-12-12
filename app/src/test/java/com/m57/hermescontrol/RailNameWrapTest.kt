package com.m57.hermescontrol

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.ui.chat.RailMeta
import com.m57.hermescontrol.ui.chat.SessionUi
import com.m57.hermescontrol.ui.chat.rail.RailUiModel
import com.m57.hermescontrol.ui.chat.rail.SessionRail
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * The rail label contract: at 56 dp a session name may occupy TWO lines and then ellipsise.
 *
 * The single-line version clipped mid-glyph at roughly nine characters, which is what a rail full of
 * "Plan SillyTavern…" titles looked like. Two lines is the fix; more than two is a rail eaten by
 * labels, so the bound is as important as the wrap.
 */
@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class RailNameWrapTest {
    private val longTitle = "Plan the SillyTavern alternative with research"
    private val tag = "rail_name_s1"

    @Test
    fun longNameUsesTwoLinesAndStopsThere() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    SessionRail(
                        state =
                            RailUiModel(
                                sessions = listOf(SessionUi(id = "s1", title = longTitle, messageCount = 3)),
                                currentSessionId = "s1",
                                pinnedSessionIds = emptySet(),
                                railMeta = mapOf("s1" to RailMeta("🎨")),
                                order = listOf("s1"),
                                archiveOpen = false,
                            ),
                        onEvent = {},
                    )
                }
            }

            val bounds = onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val height = bounds.bottom - bounds.top
            // One labelSmall line is ~14 dp at this density; two lines plus the ellipsis line stays
            // under 34 dp. Below 15 dp means it never wrapped — the bug this test exists for.
            assertTrue(height >= 15.dp, "label stayed on one line: $height")
            assertTrue(height <= 34.dp, "label grew past two lines: $height")
        }
}
