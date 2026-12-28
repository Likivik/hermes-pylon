package com.m57.hermescontrol.ui.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Backend timeline tag vocabulary. Unknown future tags keep their raw wire value. */
enum class TimelineKind(val wireValue: String?) {
    MODEL_SWITCH("model_switch"),
    PERSONALITY_SWITCH("personality_switch"),
    AUTO_CONTINUE("auto_continue"),
    ASYNC_DELEGATION_COMPLETE("async_delegation_complete"),
    PROCESS_COMPLETE("process_complete"),
    SKILL_INVOCATION("skill_invocation"),
    INTERNAL_NOTIFICATION("internal_notification"),
    MAX_ITERATIONS_REACHED("max_iterations_reached"),
    UNKNOWN(null),
    ;

    companion object {
        fun fromWire(raw: String): TimelineKind = entries.firstOrNull { it.wireValue == raw } ?: UNKNOWN
    }
}

/** A neutral timeline classification for backend-authored conversation scaffolding. */
data class SystemTimelineEvent(
    val kind: TimelineKind,
    val rawKind: String = kind.wireValue.orEmpty(),
    val model: String? = null,
    val displayText: String? = null,
)

private const val MAX_ITERATIONS_SYSTEM_MARKER =
    "You've reached the maximum number of tool-calling iterations allowed."

private val BACKGROUND_PROCESS_NOTIFICATION_REGEX =
    Regex("""^\[IMPORTANT: Background process [\s\S]*\]$""")

/**
 * Builds the timeline event for a backend-tagged row. Every non-null tag is fail-safe: unknown tags
 * still become neutral system events and keep their raw wire value.
 */
internal fun taggedTimelineEvent(message: ChatMessage): SystemTimelineEvent {
    val raw = requireNotNull(message.displayKind)
    return SystemTimelineEvent(
        kind = TimelineKind.fromWire(raw),
        rawKind = raw,
        model = modelFromTimelineContent(message.content),
        displayText = message.displayText,
    )
}

/**
 * Untagged rows whose display tag was stripped on persistence. Full-match only — trailing or leading
 * text keeps the row a user message.
 */
internal fun untaggedTimelineEvent(message: ChatMessage): SystemTimelineEvent? {
    if (message.role != MessageRole.USER) return null
    val content = message.content.trim()
    if (content.startsWith(MAX_ITERATIONS_SYSTEM_MARKER)) {
        return SystemTimelineEvent(
            kind = TimelineKind.MAX_ITERATIONS_REACHED,
            rawKind = TimelineKind.MAX_ITERATIONS_REACHED.wireValue.orEmpty(),
        )
    }
    if (BACKGROUND_PROCESS_NOTIFICATION_REGEX.matches(content)) {
        return SystemTimelineEvent(
            kind = TimelineKind.PROCESS_COMPLETE,
            rawKind = TimelineKind.PROCESS_COMPLETE.wireValue.orEmpty(),
        )
    }
    return null
}

/**
 * Reads the short marker text from `display_metadata`. Accepts a JSON object, a raw JSON string,
 * or a decoded resume map; older malformed metadata falls back to the marker label.
 */
fun displayTextFromMetadata(metadata: Any?): String? {
    val objectValue =
        when (metadata) {
            is JsonObject -> metadata
            is Map<*, *> -> metadata
            is JsonPrimitive -> if (metadata.isString) parseMetadataObject(metadata.content) else null
            is String -> parseMetadataObject(metadata)
            else -> null
        } ?: return null
    val rawText =
        when (val value = objectValue["display_text"]) {
            is JsonPrimitive -> value.content.takeIf { value.isString }
            is String -> value
            else -> null
        } ?: return null
    return rawText.trim().takeIf { it.isNotEmpty() }
}

private fun parseMetadataObject(raw: String): Map<*, *>? =
    // inventory: intentional-ignore — malformed older metadata falls back to the label.
    runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()

fun modelFromTimelineContent(content: String): String? =
    Regex("""changed to ([A-Za-z0-9_.\-]+)""")
        .find(content)
        ?.groupValues
        ?.getOrNull(1)
        ?.removeSuffix(".")
        ?.takeIf { it.isNotBlank() }
