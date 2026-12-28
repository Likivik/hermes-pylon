package com.m57.hermescontrol.ui.chat

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SystemTimelineEventTest {
    @Test
    fun everyTaggedMessageIsTimelineEventIncludingUnknownKind() {
        val event = classifySystemTimelineEvent(message("hello", displayKind = "future_kind"))
        assertEquals("future_kind", event?.kind)
    }

    @Test
    fun maxIterationsNudgeIsTimelineEvent() {
        val content =
            "You've reached the maximum number of tool-calling iterations allowed. " +
                "Please provide a final response."
        assertEquals(
            "max_iterations_reached",
            classifySystemTimelineEvent(message(content))?.kind,
        )
    }

    @Test
    fun genuineUserMessageRemainsUserMessage() {
        assertNull(classifySystemTimelineEvent(message("Please explain [CONTEXT clues]")))
        assertNull(classifySystemTimelineEvent(message("[System: quoted text]")))
    }

    @Test
    fun nonUserPrefixIsNotReclassifiedWithoutTag() {
        assertNull(
            classifySystemTimelineEvent(
                message("[System: quoted text]", role = MessageRole.ASSISTANT),
            ),
        )
    }

    @Test
    fun fullBackgroundProcessNotificationIsTimelineEvent() {
        val content =
            "[IMPORTANT: Background process proc_1 completed normally (exit code 0).\n" +
                "Command: nix build ...\nOutput:\n]"
        val event = classifySystemTimelineEvent(message(content))
        assertEquals("process_complete", event?.kind)
        assertNull(event?.displayText)
    }

    @Test
    fun backgroundNotificationMustMatchTheWholeMessage() {
        val content = "[IMPORTANT: Background process proc_1 finished] extra text"
        assertNull(classifySystemTimelineEvent(message(content)))
        assertNull(classifySystemTimelineEvent(message("[IMPORTANT: something else]")))
        assertNull(classifySystemTimelineEvent(message("[IMPORTANT: Background process proc_1 finished")))
    }

    @Test
    fun taggedProcessCompleteCarriesDisplayText() {
        val event =
            classifySystemTimelineEvent(
                message(
                    "[IMPORTANT: Background process proc_1 finished]",
                    displayKind = "process_complete",
                    displayText = "Background Process Finished: nix build",
                ),
            )
        assertEquals("process_complete", event?.kind)
        assertEquals("Background Process Finished: nix build", event?.displayText)
    }

    @Test
    fun displayTextFromMetadataReadsObjectAndRawJsonString() {
        val metadata = buildJsonObject { put("display_text", "Background Process Finished: verify") }
        assertEquals("Background Process Finished: verify", displayTextFromMetadata(metadata))
        assertEquals(
            "Background Process Finished: verify",
            displayTextFromMetadata(JsonPrimitive("""{"display_text":"Background Process Finished: verify"}""")),
        )
        assertNull(displayTextFromMetadata(buildJsonObject { put("display_text", "   ") }))
        assertNull(displayTextFromMetadata(JsonPrimitive("not json")))
        assertNull(displayTextFromMetadata(null))
    }

    private fun message(
        content: String,
        role: MessageRole = MessageRole.USER,
        displayKind: String? = null,
        displayText: String? = null,
    ) = ChatMessage(role = role, content = content, displayKind = displayKind, displayText = displayText)
}
