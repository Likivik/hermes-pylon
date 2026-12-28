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
        val message = message("hello", displayKind = "future_kind")
        val row = resolveTranscriptRow(message)
        assertEquals(TranscriptRow.Timeline(message, SystemTimelineEvent(TimelineKind.UNKNOWN, "future_kind")), row)
        val event = (row as TranscriptRow.Timeline).event
        assertEquals(TimelineKind.UNKNOWN, event.kind)
        assertEquals("future_kind", event.rawKind)
    }

    @Test
    fun knownWireKindsMapToTypedKinds() {
        TimelineKind.entries.forEach { kind ->
            val wire = kind.wireValue ?: return@forEach
            val event = (resolveTranscriptRow(message("x", displayKind = wire)) as TranscriptRow.Timeline).event
            assertEquals(kind, event.kind)
            assertEquals(wire, event.rawKind)
        }
    }

    @Test
    fun maxIterationsNudgeIsTimelineEvent() {
        val content =
            "You've reached the maximum number of tool-calling iterations allowed. " +
                "Please provide a final response."
        val row = resolveTranscriptRow(message(content))
        assertEquals(TimelineKind.MAX_ITERATIONS_REACHED, (row as TranscriptRow.Timeline).event.kind)
    }

    @Test
    fun genuineUserMessageRemainsUserMessage() {
        val plain = message("Please explain [CONTEXT clues]")
        val bracket = message("[System: quoted text]")
        assertEquals(TranscriptRow.User(plain), resolveTranscriptRow(plain))
        assertEquals(TranscriptRow.User(bracket), resolveTranscriptRow(bracket))
    }

    @Test
    fun nonUserPrefixIsNotReclassifiedWithoutTag() {
        val assistant = message("[System: quoted text]", role = MessageRole.ASSISTANT)
        assertEquals(TranscriptRow.Assistant(assistant), resolveTranscriptRow(assistant))
    }

    @Test
    fun fullBackgroundProcessNotificationIsTimelineEvent() {
        val content =
            "[IMPORTANT: Background process proc_1 completed normally (exit code 0).\n" +
                "Command: nix build ...\nOutput:\n]"
        val event = (resolveTranscriptRow(message(content)) as TranscriptRow.Timeline).event
        assertEquals(TimelineKind.PROCESS_COMPLETE, event.kind)
        assertNull(event.displayText)
    }

    @Test
    fun backgroundNotificationMustMatchTheWholeMessage() {
        listOf(
            "[IMPORTANT: Background process proc_1 finished] extra text",
            "[IMPORTANT: something else]",
            "[IMPORTANT: Background process proc_1 finished",
        ).forEach { content ->
            val row = message(content)
            assertEquals(TranscriptRow.User(row), resolveTranscriptRow(row))
        }
    }

    @Test
    fun taggedProcessCompleteCarriesDisplayText() {
        val event =
            (
                resolveTranscriptRow(
                    message(
                        "[IMPORTANT: Background process proc_1 finished]",
                        displayKind = "process_complete",
                        displayText = "Background Process Finished: nix build",
                    ),
                ) as TranscriptRow.Timeline
            ).event
        assertEquals(TimelineKind.PROCESS_COMPLETE, event.kind)
        assertEquals("Background Process Finished: nix build", event.displayText)
    }

    @Test
    fun displayTextFromMetadataReadsObjectRawJsonStringAndDecodedMap() {
        val metadata = buildJsonObject { put("display_text", "Background Process Finished: verify") }
        assertEquals("Background Process Finished: verify", displayTextFromMetadata(metadata))
        assertEquals(
            "Background Process Finished: verify",
            displayTextFromMetadata(JsonPrimitive("""{"display_text":"Background Process Finished: verify"}""")),
        )
        assertEquals(
            "Background Process Finished: verify",
            displayTextFromMetadata(mapOf("display_text" to "Background Process Finished: verify")),
        )
        assertEquals(
            "Background Process Finished: verify",
            displayTextFromMetadata("""{"display_text":"Background Process Finished: verify"}"""),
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
