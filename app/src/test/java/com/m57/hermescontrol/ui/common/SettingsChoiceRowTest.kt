package com.m57.hermescontrol.ui.common

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class SettingsChoiceRowTest {
    @Test
    fun rendersTitleAndEveryOption() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    SettingsChoiceRow(
                        title = "Visibility",
                        options = listOf("a" to "Shown", "b" to "Hidden"),
                        selected = "a",
                        onSelect = {},
                    )
                }
            }

            onNodeWithText("Visibility").assertIsDisplayed()
            onNodeWithText("Shown").assertIsDisplayed()
            onNodeWithText("Hidden").assertIsDisplayed()
        }

    @Test
    fun clickingAnOptionReportsItsValue() =
        runComposeUiTest {
            var picked = ""
            setContent {
                HermesControlTheme {
                    SettingsChoiceRow(
                        title = "Visibility",
                        options = listOf("a" to "Shown", "b" to "Hidden"),
                        selected = "a",
                        onSelect = { picked = it },
                    )
                }
            }

            onNodeWithText("Hidden").performClick()

            assertEquals("b", picked)
        }
}
