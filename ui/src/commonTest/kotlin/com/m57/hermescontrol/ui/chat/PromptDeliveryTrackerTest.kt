package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.ws.ConnectionBinding
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PromptDeliveryTrackerTest {
    private fun binding() = ConnectionBinding.fixture("profile-a")

    private fun PromptDeliveryTracker.trackPrompt(
        messageId: String = "m1",
        requestId: String = "r1",
        sessionId: String = "s1",
        text: String = "hello",
    ) = track(messageId, requestId, sessionId, text, binding())

    @Test
    fun admission_result_acknowledges_and_settles_the_attempt() {
        val tracker = PromptDeliveryTracker()
        tracker.trackPrompt()
        assertEquals(PromptDeliveryState.PENDING, tracker.stateOf("m1"))

        assertEquals("m1", tracker.acknowledge("r1"))
        assertNull(tracker.stateOf("m1"))
        // A refusal arriving after the admission receipt is moot, not surfaced.
        assertEquals(PromptRefusal.AlreadySettled, tracker.refuse("r1", retryable = true))
    }

    @Test
    fun turn_event_receipt_settles_pending_and_refused_prompts_of_that_session_only() {
        val tracker = PromptDeliveryTracker()
        tracker.trackPrompt(messageId = "m1", requestId = "r1", sessionId = "s1")
        tracker.trackPrompt(messageId = "m2", requestId = "r2", sessionId = "s2")
        tracker.trackPrompt(messageId = "m3", requestId = "r3", sessionId = "s1")
        assertIs<PromptRefusal.Retryable>(tracker.refuse("r3", retryable = true))

        assertEquals(listOf("m1", "m3"), tracker.receipt("s1"))
        assertNull(tracker.stateOf("m1"))
        assertNull(tracker.stateOf("m3"))
        assertEquals(PromptDeliveryState.PENDING, tracker.stateOf("m2"))
        assertEquals(emptyList(), tracker.receipt("s1"))
    }

    @Test
    fun retryable_refusal_keeps_byte_identical_params_and_retry_rebinds_request_id() {
        val tracker = PromptDeliveryTracker()
        tracker.trackPrompt(messageId = "m1", requestId = "r1", sessionId = "s1", text = "hi")

        val refusal = tracker.refuse("r1", retryable = true)
        val retryable = assertIs<PromptRefusal.Retryable>(refusal)
        assertEquals("m1", retryable.prompt.messageId)
        assertEquals("s1", retryable.prompt.sessionId)
        assertEquals("hi", retryable.prompt.text)
        assertEquals(PromptDeliveryState.REFUSED_RETRYABLE, tracker.stateOf("m1"))
        // The old request id no longer resolves.
        assertEquals(PromptRefusal.NotTracked, tracker.refuse("r1", retryable = true))

        val snapshot = assertNotNull(tracker.beginRetry("m1"))
        assertEquals(retryable.prompt.copy(requestId = "r1"), snapshot)
        assertEquals(PromptDeliveryState.PENDING, tracker.stateOf("m1"))
        assertNull(tracker.beginRetry("m1"))

        tracker.retrySent("m1", "r2")
        assertEquals("m1", tracker.acknowledge("r2"))
        assertEquals(PromptRefusal.AlreadySettled, tracker.refuse("r2", retryable = true))
    }

    @Test
    fun failed_resend_restores_the_retry_chip() {
        val tracker = PromptDeliveryTracker()
        tracker.trackPrompt()
        assertIs<PromptRefusal.Retryable>(tracker.refuse("r1", retryable = true))
        assertNotNull(tracker.beginRetry("m1"))
        tracker.retrySent("m1", "r2")
        tracker.retrySendFailed("m1")
        assertEquals(PromptDeliveryState.REFUSED_RETRYABLE, tracker.stateOf("m1"))
    }

    @Test
    fun non_retryable_refusal_is_surfaced_and_dropped() {
        val tracker = PromptDeliveryTracker()
        tracker.trackPrompt()
        assertEquals(PromptRefusal.Surfaced, tracker.refuse("r1", retryable = false))
        assertNull(tracker.stateOf("m1"))
        assertEquals(PromptRefusal.NotTracked, tracker.refuse("r1", retryable = false))
    }

    @Test
    fun newer_prompt_supersedes_only_refused_chips_in_the_same_session() {
        val tracker = PromptDeliveryTracker()
        tracker.trackPrompt(messageId = "m1", requestId = "r1", sessionId = "s1")
        tracker.trackPrompt(messageId = "m2", requestId = "r2", sessionId = "s2")
        tracker.trackPrompt(messageId = "m3", requestId = "r3", sessionId = "s1")
        assertIs<PromptRefusal.Retryable>(tracker.refuse("r1", retryable = true))
        assertIs<PromptRefusal.Retryable>(tracker.refuse("r3", retryable = true))

        assertEquals(listOf("m1", "m3"), tracker.supersedeSession("s1"))
        assertNull(tracker.stateOf("m1"))
        assertNull(tracker.beginRetry("m1"))
        assertEquals(PromptDeliveryState.PENDING, tracker.stateOf("m2"))
    }

    @Test
    fun untracked_request_is_not_tracked_and_clear_resets_everything() {
        val tracker = PromptDeliveryTracker()
        assertEquals(PromptRefusal.NotTracked, tracker.refuse("missing", retryable = true))
        tracker.trackPrompt()
        tracker.clear()
        assertNull(tracker.stateOf("m1"))
        assertTrue(tracker.receipt("s1").isEmpty())
        assertEquals(PromptRefusal.NotTracked, tracker.refuse("r1", retryable = true))
    }
}
