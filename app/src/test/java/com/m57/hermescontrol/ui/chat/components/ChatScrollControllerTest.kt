package com.m57.hermescontrol.ui.chat.components

import com.m57.hermescontrol.ui.chat.SubagentIndicator
import com.m57.hermescontrol.ui.chat.TodoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatScrollControllerTest {
    private class FakeScrollableState(initialAtBottom: Boolean = true) : ChatScrollableState {
        private val bottom = MutableStateFlow(initialAtBottom)
        override val isAtBottom: Boolean get() = bottom.value

        override fun atBottomChanges(): Flow<Boolean> = bottom

        var requestBottomCount: Int = 0
        val scrolls = mutableListOf<Triple<Int, Int, Boolean>>()

        override fun requestBottom() {
            requestBottomCount++
        }

        override suspend fun scrollToItem(
            index: Int,
            offset: Int,
            animated: Boolean,
        ) {
            scrolls += Triple(index, offset, animated)
        }

        fun setAtBottom(value: Boolean) {
            bottom.value = value
        }
    }

    private fun TestScope.controllerFor(state: FakeScrollableState): ChatScrollController =
        ChatScrollController(state, CoroutineScope(UnconfinedTestDispatcher(testScheduler) + SupervisorJob()))

    @Test
    fun tailChangeAtBottomRequestsBottomOncePerKey() =
        runTest {
            val state = FakeScrollableState(initialAtBottom = true)
            val controller = controllerFor(state)
            advanceUntilIdle()

            controller.onTailChanged("tail-1")
            controller.onTailChanged("tail-1")
            assertEquals(1, state.requestBottomCount)

            controller.onTailChanged("tail-2")
            assertEquals(2, state.requestBottomCount)
        }

    @Test
    fun tailChangeAwayFromBottomIssuesNothing() =
        runTest {
            val state = FakeScrollableState(initialAtBottom = true)
            val controller = controllerFor(state)
            advanceUntilIdle()

            state.setAtBottom(false)
            advanceUntilIdle()
            assertFalse(controller.isFollowingBottom)

            controller.onTailChanged("tail-1")
            advanceUntilIdle()

            assertEquals(0, state.requestBottomCount)
            assertTrue(state.scrolls.isEmpty())
        }

    @Test
    fun followingIsDerivedFromLivePosition() =
        runTest {
            val state = FakeScrollableState(initialAtBottom = true)
            val controller = controllerFor(state)
            advanceUntilIdle()
            assertTrue(controller.isFollowingBottom)
            assertFalse(controller.showFab(contentPresent = true))

            state.setAtBottom(false)
            advanceUntilIdle()
            assertFalse(controller.isFollowingBottom)
            assertTrue(controller.showFab(contentPresent = true))
            assertFalse(controller.showFab(contentPresent = false))

            state.setAtBottom(true)
            advanceUntilIdle()
            assertTrue(controller.isFollowingBottom)
            assertFalse(controller.showFab(contentPresent = true))
        }

    @Test
    fun userSentScrollsToBottomAnimated() =
        runTest {
            val state = FakeScrollableState(initialAtBottom = false)
            val controller = controllerFor(state)
            advanceUntilIdle()

            controller.userSent()
            advanceUntilIdle()

            assertEquals(listOf(Triple(0, 0, true)), state.scrolls)
        }

    @Test
    fun resumeFollowingScrollsToBottomAnimated() =
        runTest {
            val state = FakeScrollableState(initialAtBottom = false)
            val controller = controllerFor(state)
            advanceUntilIdle()

            controller.resumeFollowing()
            advanceUntilIdle()

            assertEquals(listOf(Triple(0, 0, true)), state.scrolls)
        }

    @Test
    fun jumpToItemScrollsToTimelineIndex() =
        runTest {
            val state = FakeScrollableState(initialAtBottom = false)
            val controller = controllerFor(state)
            advanceUntilIdle()

            controller.jumpToItem(index = 7)
            controller.jumpToItem(index = 3, animated = false)
            advanceUntilIdle()

            assertEquals(listOf(Triple(7, 0, true), Triple(3, 0, false)), state.scrolls)
        }

    @Test
    fun tailKeyIncludesStickySubagentLayout() {
        val base =
            tailContentKey(
                messages = emptyList<Any>(),
                streamingMessage = null,
                isThinking = false,
                subagentIndicators = emptyList(),
                todos = emptyList(),
                clarifyRequest = null,
            )
        val running =
            SubagentIndicator(
                type = "subagent.start",
                goal = "ship it",
                status = "running",
            )
        val withSubagent =
            tailContentKey(
                messages = emptyList<Any>(),
                streamingMessage = null,
                isThinking = false,
                subagentIndicators = listOf(running),
                todos = listOf(TodoItem(id = "t1", content = "step", status = "in_progress")),
                clarifyRequest = null,
            )
        assertTrue(base != withSubagent)
    }
}
