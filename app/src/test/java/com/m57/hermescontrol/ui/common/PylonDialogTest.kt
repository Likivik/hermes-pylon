package com.m57.hermescontrol.ui.common

import androidx.compose.material3.Text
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
class PylonDialogTest {
    @Test
    fun the_confirm_button_reports_the_click() =
        runComposeUiTest {
            var confirmed = 0
            setContent {
                PylonDialog(
                    onDismissRequest = {},
                    title = "Delete key",
                    confirmLabel = "Delete",
                    onConfirm = { confirmed++ },
                ) { Text("This cannot be undone.") }
            }

            onNodeWithText("Delete").performClick()

            assertEquals(1, confirmed)
        }

    @Test
    fun without_a_dismiss_label_there_is_no_dismiss_button() =
        runComposeUiTest {
            setContent {
                PylonDialog(onDismissRequest = {}, confirmLabel = "OK", onConfirm = {}) { Text("body") }
            }

            onNodeWithText("Cancel").assertDoesNotExist()
        }

    @Test
    fun dismiss_label_renders_and_reports() =
        runComposeUiTest {
            var dismissed = 0
            setContent {
                PylonDialog(
                    onDismissRequest = {},
                    confirmLabel = "Delete",
                    onConfirm = {},
                    dismissLabel = "Cancel",
                    onDismiss = { dismissed++ },
                ) { Text("body") }
            }

            onNodeWithText("Cancel").performClick()

            assertEquals(1, dismissed)
        }
}
