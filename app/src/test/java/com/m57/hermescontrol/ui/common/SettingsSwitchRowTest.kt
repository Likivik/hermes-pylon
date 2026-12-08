package com.m57.hermescontrol.ui.common

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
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
class SettingsSwitchRowTest {
    @Test
    fun tapping_the_row_reports_the_new_value() =
        runComposeUiTest {
            var seen = emptyList<Boolean>()
            setContent {
                SettingsSwitchRow(
                    title = "Auto reconnect",
                    description = "Reconnect when the gateway drops",
                    checked = false,
                    onCheckedChange = { seen = seen + it },
                )
            }

            onNodeWithText("Auto reconnect").performClick()

            assertEquals(listOf(true), seen)
        }

    @Test
    fun the_description_is_optional() =
        runComposeUiTest {
            setContent {
                SettingsSwitchRow(title = "Only a title", checked = true, onCheckedChange = {})
            }

            onNodeWithText("Only a title").assertExists()
        }
}
