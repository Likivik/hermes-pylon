package com.m57.hermescontrol

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Dp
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
 * The rail label contract: a session name takes the lines it needs, up to THREE, then ellipsises.
 *
 * Chat-list behaviour, not a fixed three-line box: a short name is one line, a longer one grows, and
 * a fourth line never happens. The single-line version clipped mid-glyph at roughly nine characters;
 * a hard three-line reservation would waste two lines on every short name.
 */
@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class RailNameWrapTest {
    private val tag = "rail_name_s1"

    private fun labelHeight(title: String): Dp {
        var height = 0.dp
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    SessionRail(
                        state =
                            RailUiModel(
                                sessions = listOf(SessionUi(id = "s1", title = title, messageCount = 3)),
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
            height = bounds.bottom - bounds.top
        }
        return height
    }

    // One labelSmall line is ~14 dp at this density; three lines plus slack stays under 52 dp.
    private val oneLineCeiling = 20.dp
    private val threeLineCeiling = 52.dp

    @Test
    fun shortNameStaysOnOneLine() {
        val height = labelHeight("Notes")
        assertTrue(height <= oneLineCeiling, "short name reserved extra lines: $height")
    }

    @Test
    fun aLongerNameGrowsPastOneLine() {
        val short = labelHeight("Notes")
        val longer = labelHeight("Plan the SillyTavern alternative with research")
        assertTrue(longer > short, "label did not grow with its text: $short -> $longer")
        assertTrue(longer <= threeLineCeiling, "label past three lines: $longer")
    }

    @Test
    fun aVeryLongNameStopsAtThreeLines() {
        val long = "Plan the SillyTavern alternative with research and a second pass over the notes"
        val longer = labelHeight(long)
        val muchLonger = labelHeight("$long $long")
        assertTrue(longer >= oneLineCeiling, "long name stayed on one line: $longer")
        assertTrue(longer <= threeLineCeiling, "long name past three lines: $longer")
        assertTrue(
            muchLonger <= threeLineCeiling,
            "a much longer name broke the three-line cap: $muchLonger",
        )
    }
}
