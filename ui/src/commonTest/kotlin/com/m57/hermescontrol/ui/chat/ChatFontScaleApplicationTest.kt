package com.m57.hermescontrol.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.theme.rememberPylonType
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The chat screen owns the font scale; a bubble must not apply it again.
 *
 * Both the screen and the bubble used to apply it, so 150% drew 225% text (measured: a Text at
 * 1.5× inside a second wrapper renders 2.25× its base height). This test fails while any bubble
 * applies a scale of its own.
 */
@OptIn(ExperimentalTestApi::class)
class ChatFontScaleApplicationTest {
    private val message =
        ChatMessage(
            role = MessageRole.ASSISTANT,
            content = "Scaling probe",
            reasoningText = "Reasoning",
        )

    @Test
    fun bubble_adds_no_scale_of_its_own() =
        runComposeUiTest {
            setContent {
                Column {
                    HermesControlTheme(chatFontScale = 1.0f) {
                        CompositionLocalProvider(LocalPylonType provides rememberPylonType()) {
                            ChatBubble(message = message, isDarkTheme = true)
                        }
                    }
                    HermesControlTheme(chatFontScale = 1.5f) {
                        CompositionLocalProvider(LocalPylonType provides rememberPylonType()) {
                            ChatBubble(message = message, isDarkTheme = true)
                        }
                    }
                }
            }

            waitForIdle()

            val nodes = onAllNodesWithText("Scaling probe").fetchSemanticsNodes()
            assertTrue(nodes.size >= 2, "expected one bubble at each scale, found ${nodes.size}")

            val ratio = nodes[1].boundsInRoot.height / nodes[0].boundsInRoot.height
            assertTrue(
                abs(ratio - 1.0f) < 0.05f,
                "a bubble must not scale itself (screen owns it); got ${ratio}x",
            )
        }
}
