package com.m57.hermescontrol.ui.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w460dp-h920dp-420dpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class HermesScaffoldInsetsTest {
    @Test
    fun firstItemStartsBelowTopBarAndScrollsUnderIt() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    HermesScaffold(title = { Text("Test screen") }) { insets ->
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().testTag("list"),
                            contentPadding =
                                PaddingValues(
                                    top = insets.top + androidx.compose.ui.unit.Dp(8f),
                                    bottom = androidx.compose.ui.unit.Dp(8f),
                                ),
                        ) {
                            items(100) { index ->
                                Text(
                                    text = "Row $index",
                                    modifier = Modifier.testTag(if (index == 0) "first_item" else "row_$index"),
                                )
                            }
                        }
                    }
                }
            }

            onNodeWithTag("pylon_top_bar").assertExists()
            val barBottom = onNodeWithTag("pylon_top_bar").getUnclippedBoundsInRoot().bottom
            val firstTop = onNodeWithTag("first_item").getUnclippedBoundsInRoot().top
            assertTrue(firstTop >= barBottom, "first item top=$firstTop must be below bar bottom=$barBottom")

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
                scrolledTop < barBottom,
                "scrolled row top=$scrolledTop barBottom=$barBottom must travel under the bar",
            )
        }
}
