package com.m57.hermescontrol.data.ws

import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.LogRecord
import com.m57.hermescontrol.util.LogSeverity
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Contract-gap tests for unknown / malformed WebSocket event frames.
 *
 * The browser console shows `(EventParser) EventParser WARN Unknown WebSocket
 * event type 4` (also 3, 2). The trailing number is Chrome's console repeat
 * count, not an event type: the old message never interpolated the type, so
 * every unknown frame printed an identical line and the console grouped
 * repeated identical logs. That also meant the console could not say *which*
 * type was unknown, and a burst of one new notification type produced a wall
 * of warnings.
 *
 * The frame payloads below mirror the checked-in fixtures under
 * `shared/src/commonTest/fixtures/ws/unknown.event.*.json`.
 */
class EventParserUnknownEventTest {
    private companion object {
        const val MESSAGE = "Unknown WebSocket event type"

        const val UNKNOWN_STRING_FRAME =
            """{"jsonrpc":"2.0","method":"event","params":{"type":"future.notification","session_id":"runtime-1","payload":{"session_id":"runtime-1","text":"hello"}}}"""

        const val NUMERIC_TYPE_FRAME =
            """{"jsonrpc":"2.0","method":"event","params":{"type":4,"session_id":"runtime-1","payload":{}}}"""

        const val NULL_TYPE_FRAME =
            """{"jsonrpc":"2.0","method":"event","params":{"type":null,"payload":{}}}"""

        const val MISSING_PARAMS_FRAME = """{"jsonrpc":"2.0","method":"event"}"""

        const val UNSAFE_TYPE_FRAME =
            """{"jsonrpc":"2.0","method":"event","params":{"type":"token=abc123\nspoofed","payload":{}}}"""
    }

    @BeforeTest
    fun resetUnknownWarningDedupe() {
        EventParser.resetUnknownEventWarnings()
    }

    private fun parse(raw: String): WsEvent =
        EventParser.parse(HermesJson.instance.decodeFromString<JsonRpcResponse>(raw), raw)

    private fun unknownWarnings(): List<LogRecord> =
        HermesLog.records.value.filter {
            it.component == "EventParser" && it.severity == LogSeverity.WARN && it.message == MESSAGE
        }

    private fun warningsFor(eventTypeLabel: String): List<LogRecord> =
        unknownWarnings().filter { it.attributes["event_type"] == eventTypeLabel }

    @Test
    fun unknown_string_event_type_maps_to_unknown_and_warns_once_with_its_type() {
        // Four identical frames mirror the observed console "4" repeat count.
        repeat(4) {
            val event = parse(UNKNOWN_STRING_FRAME)
            assertTrue(event is WsEvent.Unknown, "unknown event type must remain Unknown")
            assertEquals(UNKNOWN_STRING_FRAME, event.raw, "raw frame must be preserved")
        }

        val warnings = warningsFor("future.notification")
        assertEquals(1, warnings.size, "one unknown type must warn once, not once per frame")
        assertEquals("EventParser", warnings.single().component)
        assertTrue(
            warnings.single().render().contains("event_type=future.notification"),
            "warning must carry the raw event type in a structured field: ${warnings.single().render()}",
        )
    }

    @Test
    fun numeric_event_type_maps_to_unknown_without_crashing() {
        val event = parse(NUMERIC_TYPE_FRAME)

        assertTrue(event is WsEvent.Unknown, "numeric event type must remain Unknown")
        assertEquals(NUMERIC_TYPE_FRAME, event.raw)
        val warnings = warningsFor("4")
        assertEquals(1, warnings.size, "numeric type must be reported once with its value")
        assertTrue(warnings.single().render().contains("event_type=4"))
    }

    @Test
    fun missing_or_null_event_type_maps_to_unknown_without_warning_spam() {
        repeat(3) {
            assertTrue(parse(NULL_TYPE_FRAME) is WsEvent.Unknown)
        }
        assertTrue(parse(MISSING_PARAMS_FRAME) is WsEvent.Unknown)
        assertTrue(parse(MISSING_PARAMS_FRAME) is WsEvent.Unknown)

        assertEquals(1, warningsFor("<missing>").size, "missing/null shapes share one deduped warning")
    }

    @Test
    fun unsafe_event_type_is_not_echoed_raw() {
        val event = parse(UNSAFE_TYPE_FRAME)

        assertTrue(event is WsEvent.Unknown)
        val warnings = unknownWarnings().filter { it.attributes["event_type"]?.startsWith("<redacted") == true }
        assertEquals(1, warnings.size)
        val rendered = warnings.single().render()
        assertTrue(rendered.contains("event_type=<redacted len=20>"), "type should be masked: $rendered")
        assertFalse(rendered.contains("abc123"), "secret-looking content must not reach the log: $rendered")
        assertFalse(rendered.contains("spoofed"), "contents must not reach the log: $rendered")
    }

    @Test
    fun distinct_unknown_types_each_warn_once_and_repeats_stay_quiet() {
        val alpha =
            """{"jsonrpc":"2.0","method":"event","params":{"type":"future.alpha","payload":{}}}"""
        val beta =
            """{"jsonrpc":"2.0","method":"event","params":{"type":"future.beta","payload":{}}}"""

        repeat(2) { assertTrue(parse(alpha) is WsEvent.Unknown) }
        repeat(3) { assertTrue(parse(beta) is WsEvent.Unknown) }

        assertEquals(1, warningsFor("future.alpha").size)
        assertEquals(1, warningsFor("future.beta").size)
    }
}
