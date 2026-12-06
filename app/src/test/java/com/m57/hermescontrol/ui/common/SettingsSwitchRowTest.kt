package com.m57.hermescontrol.ui.common

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", application = android.app.Application::class)
class SettingsSwitchRowTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun tapping_the_row_reports_the_new_value() {
        var seen = emptyList<Boolean>()
        compose.setContent {
            SettingsSwitchRow(
                title = "Auto reconnect",
                description = "Reconnect when the gateway drops",
                checked = false,
                onCheckedChange = { seen = seen + it },
            )
        }

        compose.onNodeWithText("Auto reconnect").performClick()

        assertEquals(listOf(true), seen)
    }

    @Test
    fun the_description_is_optional() {
        compose.setContent {
            SettingsSwitchRow(title = "Only a title", checked = true, onCheckedChange = {})
        }

        compose.onNodeWithText("Only a title").assertExists()
    }
}
