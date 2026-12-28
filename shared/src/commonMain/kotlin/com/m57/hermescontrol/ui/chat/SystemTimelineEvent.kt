package com.m57.hermescontrol.ui.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A neutral timeline classification for backend-authored conversation scaffolding. */
data class SystemTimelineEvent(
    val kind: String,
    val model: String? = null,
    val displayText: String? = null,
)

private const val MAX_ITERATIONS_SYSTEM_MARKER =
    "You've reached the maximum number of tool-calling iterations allowed."

private val BACKGROUND_PROCESS_NOTIFICATION_REGEX =
    Regex("""^\[IMPORTANT: Background process [\s\S]*\]$""")

/**
 * Classifies timeline events without changing the stored message. Backend tags
 * take precedence and every non-null tag is fail-safe: unknown tags still
 * become neutral system events. Prefix fallbacks mirror stable backend shapes
 * whose display tag is stripped on persistence: the max-iterations nudge and the
 * full background-process notification wrapper. Full-match only — trailing or
 * leading text keeps the row a user message.
 */
fun classifySystemTimelineEvent(message: ChatMessage): SystemTimelineEvent? {
    message.displayKind?.let { kind ->
        return SystemTimelineEvent(
            kind = kind,
            model = modelFromTimelineContent(message.content),
            displayText = message.displayText,
        )
    }
    if (message.role != MessageRole.USER) return null
    val content = message.content.trim()
    if (content.startsWith(MAX_ITERATIONS_SYSTEM_MARKER)) {
        return SystemTimelineEvent(kind = "max_iterations_reached")
    }
    if (BACKGROUND_PROCESS_NOTIFICATION_REGEX.matches(content)) {
        return SystemTimelineEvent(kind = "process_complete")
    }
    return null
}

/** Reads the short marker text from `display_metadata`; tolerates a raw JSON string from older backends. */
fun displayTextFromMetadata(metadata: JsonElement?): String? {
    val objectValue =
        when (metadata) {
            is JsonObject -> metadata
            is JsonPrimitive ->
                if (metadata.isString) {
                    // inventory: intentional-ignore — malformed older metadata falls back to the label.
                    runCatching { Json.parseToJsonElement(metadata.content) as? JsonObject }.getOrNull()
                } else {
                    null
                }
            else -> null
        } ?: return null
    val text = (objectValue["display_text"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
    return text.trim().takeIf { it.isNotEmpty() }
}

fun modelFromTimelineContent(content: String): String? =
    Regex("""changed to ([A-Za-z0-9_.\-]+)""")
        .find(content)
        ?.groupValues
        ?.getOrNull(1)
        ?.removeSuffix(".")
        ?.takeIf { it.isNotBlank() }
