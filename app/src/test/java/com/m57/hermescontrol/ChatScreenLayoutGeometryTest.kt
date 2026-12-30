package com.m57.hermescontrol

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.ui.chat.ChatScreenLayout
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * Geometry contract for [ChatScreenLayout]: the frosted chrome-only fix must not move the top
 * bar, rail, composer, wash or transcript. Placement order and sizes are asserted from bounds,
 * not from blur rendering.
 */
@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w460dp-h920dp-420dpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class ChatScreenLayoutGeometryTest {
    @Test
    fun topBarRailComposerAndTranscriptKeepPlacement() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    ChatScreenLayout(
                        modifier = Modifier.fillMaxSize(),
                        topBar = {
                            Box(modifier = Modifier.fillMaxWidth().height(56.dp).testTag("bar"))
                        },
                        topBanners = {},
                        bottomBar = {
                            Box(modifier = Modifier.fillMaxWidth().height(72.dp).testTag("composer"))
                        },
                        transcript = { insets ->
                            LazyColumn(
                                modifier = Modifier.fillMaxSize().testTag("list"),
                                contentPadding = PaddingValues(top = insets.top + 8.dp, bottom = 8.dp),
                            ) {
                                items(100) { index ->
                                    Text(
                                        text = "Row $index",
                                        modifier = Modifier.testTag(if (index == 0) "first_item" else "row_$index"),
                                    )
                                }
                            }
                        },
                        wash = { insets ->
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(insets.topBar)
                                        .background(MaterialTheme.colorScheme.surface)
                                        .testTag("wash"),
                            )
                        },
                        rail = { insets ->
                            Box(modifier = Modifier.fillMaxSize().padding(top = insets.top, bottom = insets.bottom)) {
                                Box(modifier = Modifier.fillMaxSize().testTag("rail_inner"))
                            }
                        },
                    )
                }
            }

            val root = onRoot().getUnclippedBoundsInRoot()
            val bar = onNodeWithTag("bar").getUnclippedBoundsInRoot()
            val composer = onNodeWithTag("composer").getUnclippedBoundsInRoot()
            val rail = onNodeWithTag("rail_inner").getUnclippedBoundsInRoot()
            val list = onNodeWithTag("list").getUnclippedBoundsInRoot()
            val wash = onNodeWithTag("wash").getUnclippedBoundsInRoot()

            assertSame("bar", root.left, bar.left)
            assertSame("bar", root.top, bar.top)
            assertSame("bar right", root.right, bar.right)
            assertSame("bar height", 56f, bar.bottom.value - bar.top.value)
            assertSame("composer left", root.left, composer.left)
            assertSame("composer right", root.right, composer.right)
            assertSame("composer bottom", root.bottom, composer.bottom)
            assertSame("composer height", 72f, composer.bottom.value - composer.top.value)
            assertSame("rail left", root.left, rail.left)
            assertSame("rail top", bar.bottom.value, rail.top.value)
            assertSame("rail bottom", composer.top.value, rail.bottom.value)
            assertSame("rail width", root.right.value - root.left.value, rail.right.value - rail.left.value)
            assertSame("transcript full width", root.left, list.left)
            assertSame("transcript full height", root.bottom, list.bottom)
            assertSame("wash left", root.left, wash.left)
            assertSame("wash top", root.top, wash.top)
            assertSame("wash height", bar.bottom.value - bar.top.value, wash.bottom.value - wash.top.value)

            val firstTop = onNodeWithTag("first_item").getUnclippedBoundsInRoot().top
            assertSame("first item starts below bar + 8dp", bar.bottom.value + 8f, firstTop.value)

            onNodeWithTag("list").performScrollToIndex(30)
            onNodeWithTag("list").performTouchInput {
                swipe(
                    start = center,
                    end = Offset(center.x, center.y - 150f),
                    durationMillis = 200,
                )
            }
            val scrolledTop = onNodeWithTag("row_30").getUnclippedBoundsInRoot().top
            assertTrue(
                scrolledTop.value < bar.bottom.value,
                "scrolled row top=$scrolledTop barBottom=$bar.bottom must travel under the bar",
            )
        }

    private fun assertSame(
        label: String,
        expected: Float,
        actual: Float,
        tolerance: Float = 0.05f,
    ) {
        assertTrue(
            kotlin.math.abs(expected - actual) <= tolerance,
            "$label: expected $expected but was $actual",
        )
    }

    private fun assertSame(
        label: String,
        expected: androidx.compose.ui.unit.Dp,
        actual: androidx.compose.ui.unit.Dp,
    ) = assertSame(label, expected.value, actual.value)
}
