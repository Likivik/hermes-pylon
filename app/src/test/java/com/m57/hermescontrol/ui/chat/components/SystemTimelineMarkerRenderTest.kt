package com.m57.hermescontrol.ui.chat.components

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.ui.chat.SystemTimelineEvent
import com.m57.hermescontrol.ui.chat.TimelineKind
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w460dp-h920dp-420dpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class SystemTimelineMarkerRenderTest {
    @Test
    fun processCompleteShowsDisplayTextWhenPresent() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    SystemTimelineMarker(
                        SystemTimelineEvent(
                            kind = TimelineKind.PROCESS_COMPLETE,
                            displayText = "Background Process Finished: verify",
                        ),
                    )
                }
            }
            onNodeWithTag("system_timeline_event").assertExists()
            onNodeWithText("Background Process Finished: verify").assertIsDisplayed()
        }

    @Test
    fun processCompleteFallsBackToFriendlyLabel() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    SystemTimelineMarker(SystemTimelineEvent(kind = TimelineKind.PROCESS_COMPLETE))
                }
            }
            onNodeWithText("Background process finished").assertIsDisplayed()
        }
}
