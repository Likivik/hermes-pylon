package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@MediumTest
class ChatScrollControllerComposeTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private fun positionOf(state: LazyListState): Pair<Int, Int> =
        state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset

    @Test
    fun tailGrowthAtBottomSticksToIndexZero() {
        var appendTail: (() -> Unit)? = null
        var listStateRef: (() -> LazyListState)? = null

        composeTestRule.setContent {
            var count by remember { mutableIntStateOf(20) }
            val listState = rememberLazyListState()
            val controller = rememberChatScrollController(listState, rememberCoroutineScope())
            SideEffect { controller.onTailChanged(count) }
            appendTail = { count += 1 }
            listStateRef = { listState }
            LazyColumn(
                state = listState,
                modifier = Modifier.height(120.dp),
                reverseLayout = true,
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                // Reverse timeline: the newest (highest id) row sits at index 0, the bottom edge.
                items((0 until count).toList().reversed(), key = { it }) {
                    Box(Modifier.heightIn(min = 40.dp))
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { appendTail!!() }
        composeTestRule.waitForIdle()

        composeTestRule.runOnIdle {
            assertEquals(0, listStateRef!!().firstVisibleItemIndex)
            assertEquals(0, listStateRef!!().firstVisibleItemScrollOffset)
        }
    }

    @Test
    fun tailGrowthWhileScrolledUpLeavesAnchorAlone() {
        var appendTail: (() -> Unit)? = null
        var listStateRef: (() -> LazyListState)? = null

        composeTestRule.setContent {
            var count by remember { mutableIntStateOf(20) }
            val listState = rememberLazyListState()
            val controller = rememberChatScrollController(listState, rememberCoroutineScope())
            SideEffect { controller.onTailChanged(count) }
            appendTail = { count += 1 }
            listStateRef = { listState }
            LazyColumn(
                state = listState,
                modifier = Modifier.height(120.dp),
                reverseLayout = true,
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items((0 until count).toList().reversed(), key = { it }) {
                    Box(Modifier.heightIn(min = 40.dp))
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle {
            runBlocking { listStateRef!!().scrollToItem(15, 0) }
        }
        composeTestRule.waitForIdle()
        val anchorBefore = composeTestRule.runOnIdle { positionOf(listStateRef!!()) }
        composeTestRule.runOnIdle { appendTail!!() }
        composeTestRule.waitForIdle()
        val anchorAfter = composeTestRule.runOnIdle { positionOf(listStateRef!!()) }

        assertEquals(anchorBefore, anchorAfter)
    }
}
