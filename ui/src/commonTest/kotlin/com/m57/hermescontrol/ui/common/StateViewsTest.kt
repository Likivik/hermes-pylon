package com.m57.hermescontrol.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.util.HermesLog
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class StateViewsTest {
    @BeforeTest
    fun reset() {
        HermesLog.ring.clear()
        HermesLog.clearInstalledSinks()
    }

    @AfterTest
    fun tearDown() {
        HermesLog.ring.clear()
        HermesLog.clearInstalledSinks()
    }

    @Test
    fun expectedFailureShowsMessageWithoutDiagnosticsOrCopy() =
        runComposeUiTest {
            val failure = UiFailure.expected("Plugin not found")
            setContent {
                ErrorState(failure = failure)
            }
            waitForIdle()

            onNodeWithText("Plugin not found").assertExists()
            onNodeWithTag("error_diagnostic_id").assertDoesNotExist()
            onNodeWithTag("error_copy_details_button").assertDoesNotExist()
            assertEquals(0, HermesLog.records.value.size)
        }

    @Test
    fun reportedFailureShowsShortIdAndCopiesWithoutLogging() =
        runComposeUiTest {
            val failure =
                UiFailure.unexpected(
                    component = "ui",
                    operation = "load plugins",
                    error = IllegalArgumentException("Failed to parse literal '4…'"),
                    message = "Failed to load plugins",
                )
            val id = assertNotNull(failure.diagnosticId)
            val shortId = assertNotNull(failure.shortDiagnosticId)
            var retries = 0
            setContent {
                ErrorState(failure = failure, onRetry = { retries++ })
            }
            waitForIdle()

            onNodeWithText("Failed to load plugins").assertExists()
            onNodeWithText("Diagnostic ID: $shortId").assertExists()
            onNodeWithText("Copy details").assertExists()
            assertEquals(1, HermesLog.records.value.size)

            onNodeWithTag("error_copy_details_button").performClick()
            onNodeWithTag("error_copy_details_button").performClick()
            onNodeWithTag("error_retry_button").performClick()
            waitForIdle()

            assertEquals(1, retries)
            assertEquals(1, HermesLog.records.value.size)
            assertEquals(id, HermesLog.records.value.single().diagnosticId)
        }

    @Test
    fun reportedFailureFitsWithin390dpLayout() =
        runComposeUiTest {
            val failure =
                UiFailure.unexpected(
                    component = "ui",
                    operation = "load plugins",
                    error = IllegalArgumentException("Failed to parse literal '4…'"),
                    message = "Failed to load plugins because the gateway returned a malformed response.",
                )
            setContent {
                Box(
                    Modifier
                        .width(390.dp)
                        .height(700.dp)
                        .testTag("error_layout_root"),
                ) {
                    ErrorState(failure = failure, onRetry = {})
                }
            }
            waitForIdle()

            val root = onNodeWithTag("error_layout_root").fetchSemanticsNode().boundsInRoot
            val tags =
                listOf(
                    "error_message",
                    "error_diagnostic_id",
                    "error_retry_button",
                    "error_copy_details_button",
                )
            tags.forEach { tag ->
                val bounds = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
                assertTrue(bounds.width > 0f, "$tag has no width")
                assertTrue(bounds.left >= root.left - 0.5f, "$tag starts outside the 390dp layout: $bounds vs $root")
                assertTrue(bounds.right <= root.right + 0.5f, "$tag ends outside the 390dp layout: $bounds vs $root")
            }
        }
}
