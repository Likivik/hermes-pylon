package com.m57.hermescontrol.ui.chat.components

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import com.m57.hermescontrol.theme.HermesControlTheme
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The fold a visibility setting asks for actually happens.
 *
 * The card still owns the tap: this only pins the state it starts in, which is what `SHOWN` and
 * `COLLAPSED` mean.
 */
@OptIn(ExperimentalTestApi::class)
class ReasoningCardFoldTest {
    private val text = "first thought\nsecond thought"

    @Test
    fun shown_starts_expanded() {
        var visible = false
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    ReasoningCard(reasoningText = text, initiallyExpanded = true)
                }
            }
            visible = onAllNodesWithText("first thought", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(visible, "initiallyExpanded = true rendered the header without the reasoning")
    }

    @Test
    fun collapsed_starts_folded() {
        var visible = true
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    ReasoningCard(reasoningText = text, initiallyExpanded = false)
                }
            }
            visible = onAllNodesWithText("first thought", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(visible, "collapsed rendered the reasoning body, so the fold does nothing")
    }
}
