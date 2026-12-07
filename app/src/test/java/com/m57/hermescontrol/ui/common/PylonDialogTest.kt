package com.m57.hermescontrol.ui.common

import androidx.compose.material3.Text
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
class PylonDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun the_confirm_button_reports_the_click() {
        var confirmed = 0
        compose.setContent {
            PylonDialog(
                onDismissRequest = {},
                title = "Delete key",
                confirmLabel = "Delete",
                onConfirm = { confirmed++ },
            ) { Text("This cannot be undone.") }
        }

        compose.onNodeWithText("Delete").performClick()

        assertEquals(1, confirmed)
    }

    @Test
    fun without_a_dismiss_label_there_is_no_dismiss_button() {
        compose.setContent {
            PylonDialog(onDismissRequest = {}, confirmLabel = "OK", onConfirm = {}) { Text("body") }
        }

        compose.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test
    fun dismiss_label_renders_and_reports() {
        var dismissed = 0
        compose.setContent {
            PylonDialog(
                onDismissRequest = {},
                confirmLabel = "Delete",
                onConfirm = {},
                dismissLabel = "Cancel",
                onDismiss = { dismissed++ },
            ) { Text("body") }
        }

        compose.onNodeWithText("Cancel").performClick()

        assertEquals(1, dismissed)
    }
}
