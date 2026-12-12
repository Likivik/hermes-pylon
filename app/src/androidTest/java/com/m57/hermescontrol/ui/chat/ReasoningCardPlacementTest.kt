package com.m57.hermescontrol.ui.chat

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReasoningCardPlacementTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun reasoningCard_isInsideAssistantBubble() {
        composeTestRule.setContent {
            HermesControlTheme {
                ChatBubble(
                    message =
                        ChatMessage(
                            role = MessageRole.ASSISTANT,
                            content = "Answer",
                            reasoningText = "Reasoning",
                        ),
                    isDarkTheme = true,
                    // The default presentation is Fold.NONE, i.e. reasoning hidden: the card only
                    // exists for a message whose visibility policy shows it.
                    presentation = MessagePresentation(bubble = true, reasoning = Fold.FOLDED),
                )
            }
        }

        composeTestRule
            .onNode(
                hasTestTag("reasoning_card") and
                    hasAnyAncestor(hasTestTag("chat_bubble_assistant")),
            ).assertExists()
    }
}
