package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.ws.rpc.generated.CompleteSlashParams
import com.m57.hermescontrol.data.ws.rpc.generated.CompleteSlashResult
import com.m57.hermescontrol.data.ws.rpc.generated.CompletionItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SlashCompletionControllerTest {
    private val items =
        listOf(
            CompletionItem(text = "/review", display = "/review", meta = "review changes"),
            CompletionItem(text = "/resume", display = "/resume", meta = "resume session"),
        )

    @Test
    fun non_slash_text_stays_hidden_and_never_calls_the_gateway() =
        runTest {
            var calls = 0
            val controller =
                SlashCompletionController(backgroundScope, { _ ->
                    calls++
                    CompleteSlashResult(items = items, replaceFrom = 0)
                })
            controller.onTextChanged("hello", sessionId = "s1", profile = "p1")
            advanceTimeBy(500)
            runCurrent()
            assertFalse(controller.state.value.isVisible)
            assertEquals(0, calls)
        }

    @Test
    fun slash_text_debounces_150ms_then_calls_once_with_text_session_profile() =
        runTest {
            val seen = mutableListOf<CompleteSlashParams>()
            val controller =
                SlashCompletionController(backgroundScope, { params ->
                    seen += params
                    CompleteSlashResult(items = items, replaceFrom = 0)
                })
            controller.onTextChanged("/re", sessionId = "sess-1", profile = "prof-1")
            advanceTimeBy(100)
            runCurrent()
            assertTrue(seen.isEmpty(), "debounce must hold the call")
            assertFalse(controller.state.value.isVisible)

            advanceTimeBy(60)
            runCurrent()
            assertEquals(1, seen.size)
            assertEquals("/re", seen.single().text)
            assertEquals("sess-1", seen.single().sessionId)
            assertEquals("prof-1", seen.single().profile)
            assertTrue(controller.state.value.isVisible)
            assertEquals(items, controller.state.value.items)
        }

    @Test
    fun rapid_typing_is_latest_wins_and_stale_responses_do_not_overwrite() =
        runTest {
            val calls = mutableListOf<String>()
            val first = CompletableDeferred<CompleteSlashResult?>()
            val second = CompletableDeferred<CompleteSlashResult?>()
            val controller =
                SlashCompletionController(backgroundScope, { params ->
                    val text = params.text.orEmpty()
                    calls += text
                    when (text) {
                        "/r" -> first.await()
                        else -> second.await()
                    }
                })
            controller.onTextChanged("/r", sessionId = "s1", profile = null)
            advanceTimeBy(160)
            runCurrent()
            assertEquals(listOf("/r"), calls)

            // A newer input arrives while the first request is still in flight.
            controller.onTextChanged("/re", sessionId = "s1", profile = null)
            advanceTimeBy(160)
            runCurrent()
            assertEquals(listOf("/r", "/re"), calls)

            // The stale answer lands late and must not win.
            first.complete(CompleteSlashResult(items = listOf(CompletionItem(text = "/old")), replaceFrom = 0))
            runCurrent()
            assertFalse(controller.state.value.isVisible)

            second.complete(CompleteSlashResult(items = items, replaceFrom = 0))
            runCurrent()
            assertEquals(items, controller.state.value.items)
        }

    @Test
    fun empty_items_hide_the_dropdown() =
        runTest {
            val controller =
                SlashCompletionController(backgroundScope, { _ ->
                    CompleteSlashResult(items = emptyList(), replaceFrom = 0)
                })
            controller.onTextChanged("/zzz", sessionId = "s1", profile = null)
            advanceTimeBy(160)
            runCurrent()
            assertFalse(controller.state.value.isVisible)
        }

    @Test
    fun rpc_error_hides_the_dropdown() =
        runTest {
            val controller =
                SlashCompletionController(backgroundScope, { _ ->
                    throw IllegalStateException("boom")
                })
            controller.onTextChanged("/re", sessionId = "s1", profile = null)
            advanceTimeBy(160)
            runCurrent()
            assertFalse(controller.state.value.isVisible)
        }

    @Test
    fun accepting_an_item_replaces_text_from_replace_from_and_hides() =
        runTest {
            val controller =
                SlashCompletionController(backgroundScope, { _ ->
                    CompleteSlashResult(items = items, replaceFrom = 0)
                })
            controller.onTextChanged("/re", sessionId = "s1", profile = null)
            advanceTimeBy(160)
            runCurrent()
            assertEquals("/review", controller.accept(0)?.text)
            assertFalse(controller.state.value.isVisible)

            controller.onTextChanged("/re and more", sessionId = "s1", profile = null)
            advanceTimeBy(160)
            runCurrent()
            // replaceFrom=0 replaces from the start; use a second controller for a mid-text case.
            assertTrue(controller.state.value.isVisible)
            assertEquals("/resume", controller.accept(1)?.text)
        }

    @Test
    fun accept_replaces_from_replace_from_inside_the_text() =
        runTest {
            val controller =
                SlashCompletionController(backgroundScope, { _ ->
                    CompleteSlashResult(items = items, replaceFrom = 4)
                })
            controller.onTextChanged("hey /re", sessionId = "s1", profile = null)
            advanceTimeBy(160)
            runCurrent()
            assertEquals("hey /review", controller.accept(0)?.text)
            assertFalse(controller.state.value.isVisible)
        }

    @Test
    fun escape_hides_without_touching_the_text() =
        runTest {
            val controller =
                SlashCompletionController(backgroundScope, { _ ->
                    CompleteSlashResult(items = items, replaceFrom = 0)
                })
            controller.onTextChanged("/re", sessionId = "s1", profile = null)
            advanceTimeBy(160)
            runCurrent()
            assertTrue(controller.state.value.isVisible)
            controller.dismiss()
            assertFalse(controller.state.value.isVisible)
            assertEquals(null, controller.accept(0))
        }

    @Test
    fun selection_moves_clamped_within_items() =
        runTest {
            val controller =
                SlashCompletionController(backgroundScope, { _ ->
                    CompleteSlashResult(items = items, replaceFrom = 0)
                })
            controller.onTextChanged("/re", sessionId = "s1", profile = null)
            advanceTimeBy(160)
            runCurrent()
            controller.moveSelection(1)
            assertEquals(1, controller.state.value.selectedIndex)
            controller.moveSelection(1)
            assertEquals(1, controller.state.value.selectedIndex)
            controller.moveSelection(-1)
            assertEquals(0, controller.state.value.selectedIndex)
            controller.moveSelection(-1)
            assertEquals(0, controller.state.value.selectedIndex)
        }
}
