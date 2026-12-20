package com.m57.hermescontrol.ui.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownUpstreamRenderingTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun tableCellsRenderInlineMarkdown() {
        composeTestRule.setContent {
            HermesControlTheme {
                MarkdownText(
                    text = "| **Header** |\n| --- |\n| [**bold `code`**](https://example.com) |",
                    textColor = Color.Black,
                )
            }
        }
        composeTestRule.onNodeWithText("Header").assertIsDisplayed()
        composeTestRule.onNodeWithText("bold code").assertIsDisplayed()
        composeTestRule.onNodeWithText("**Header**").assertDoesNotExist()
    }
}
