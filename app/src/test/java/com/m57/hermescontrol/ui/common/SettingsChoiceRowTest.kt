package com.m57.hermescontrol.ui.common

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", application = android.app.Application::class)
class SettingsChoiceRowTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun rendersTitleAndEveryOption() {
        compose.setContent {
            HermesControlTheme {
                SettingsChoiceRow(
                    title = "Visibility",
                    options = listOf("a" to "Shown", "b" to "Hidden"),
                    selected = "a",
                    onSelect = {},
                )
            }
        }

        compose.onNodeWithText("Visibility").assertIsDisplayed()
        compose.onNodeWithText("Shown").assertIsDisplayed()
        compose.onNodeWithText("Hidden").assertIsDisplayed()
    }

    @Test
    fun clickingAnOptionReportsItsValue() {
        var picked = ""
        compose.setContent {
            HermesControlTheme {
                SettingsChoiceRow(
                    title = "Visibility",
                    options = listOf("a" to "Shown", "b" to "Hidden"),
                    selected = "a",
                    onSelect = { picked = it },
                )
            }
        }

        compose.onNodeWithText("Hidden").performClick()

        assertEquals("b", picked)
    }
}
