package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.config.ChatPrefs

enum class ActivityPhase { THINKING, TOOL_RUNNING, STREAMING_ANSWER, DONE }

data class ActivityStep(
    val key: String,
    val toolName: String?,
    val status: ToolStatus?,
    val timestamp: Long,
    val progressPreview: String? = null,
    val rawPayload: String? = null,
    val risk: ToolOutputRiskData? = null,
)

data class TurnActivity(
    val key: String,
    val anchorKey: String?,
    val phase: ActivityPhase,
    val toolName: String? = null,
    val runningCount: Int = 0,
    val stepCount: Int = 0,
    val turnStart: Long,
    val completedAt: Long? = null,
    val hasFailure: Boolean = false,
    val reasoningText: String = "",
    val steps: List<ActivityStep> = emptyList(),
    val changes: List<FileChange> = emptyList(),
)

/**
 * Derives one activity summary per assistant turn.
 *
 * The projector is pure: it sees only rows, the live streaming row and the thinking flag. It never
 * reads the clock and never formats English strings; elapsed time and localization belong to the
 * renderer.
 */
@Suppress("UNUSED_PARAMETER")
fun turnActivities(
    messages: List<ChatMessage>,
    streamingMessage: ChatMessage?,
    isThinking: Boolean,
    prefs: ChatPrefs,
): List<TurnActivity> {
    val turns = mutableListOf<TurnBuilder>()
    var current: TurnBuilder? = null
    for (message in messages) {
        val row = resolveTranscriptRow(message)
        if (row is TranscriptRow.User) {
            val next = TurnBuilder(key = message.key, userTimestamp = message.timestamp)
            next.messages += message
            turns += next
            current = next
        } else {
            if (current == null) {
                current = TurnBuilder(key = message.key, userTimestamp = null)
                turns += current
            }
            current.messages += message
        }
    }

    if (turns.isEmpty() && (streamingMessage != null || isThinking)) {
        turns +=
            TurnBuilder(
                key = streamingMessage?.key ?: "thinking",
                userTimestamp = streamingMessage?.timestamp,
            )
    }
    val lastIndex = turns.lastIndex
    return turns.mapIndexedNotNull { index, turn ->
        turn.toActivity(
            isActive = index == lastIndex && (streamingMessage != null || isThinking),
            streamingMessage = streamingMessage,
            isThinking = isThinking,
        )
    }
}

private class TurnBuilder(
    val key: String,
    val userTimestamp: Long?,
) {
    val messages = mutableListOf<ChatMessage>()

    fun toActivity(
        isActive: Boolean,
        streamingMessage: ChatMessage?,
        isThinking: Boolean,
    ): TurnActivity? {
        val steps =
            messages
                .filter { resolveTranscriptRow(it) is TranscriptRow.ToolActivity }
                .map { message ->
                    ActivityStep(
                        key = message.key,
                        toolName = message.toolName,
                        status = message.toolStatus,
                        timestamp = message.timestamp,
                        progressPreview = message.progressPreview,
                        rawPayload = message.content,
                        risk = message.toolOutputRiskData,
                    )
                }
        val assistants = messages.filter { resolveTranscriptRow(it) is TranscriptRow.Assistant }
        val stream = streamingMessage.takeIf { isActive }
        val reasoning =
            buildList {
                assistants.forEach { message ->
                    if (message.reasoningText.isNotBlank()) add(message.reasoningText.trim())
                }
                if (stream != null && stream.reasoningText.isNotBlank()) {
                    val alreadyHasReasoning =
                        assistants.any { it.key == stream.key && it.reasoningText.isNotBlank() }
                    if (!alreadyHasReasoning) add(stream.reasoningText.trim())
                }
            }.distinct().joinToString("\n\n")

        val hasContent = steps.isNotEmpty() || reasoning.isNotBlank() || (isActive && isThinking)
        if (!hasContent) return null

        val runningCount = steps.count { it.status == ToolStatus.RUNNING }
        val phase =
            when {
                runningCount > 0 -> ActivityPhase.TOOL_RUNNING
                isActive && isThinking -> ActivityPhase.THINKING
                isActive && stream != null -> ActivityPhase.STREAMING_ANSWER
                else -> ActivityPhase.DONE
            }
        val timestamps =
            buildList {
                userTimestamp?.let(::add)
                steps.forEach { add(it.timestamp) }
                assistants.forEach { add(it.timestamp) }
                stream?.let { add(it.timestamp) }
            }
        val turnStart = timestamps.minOrNull() ?: 0L
        val completedAt = if (phase == ActivityPhase.DONE) timestamps.maxOrNull() else null
        val firstToolKey = steps.firstOrNull()?.key
        val reasoningAssistantKey = assistants.lastOrNull { it.reasoningText.isNotBlank() }?.key
        val streamingReasoningKey = stream?.takeIf { it.reasoningText.isNotBlank() }?.key
        val anchorKey = firstToolKey ?: reasoningAssistantKey ?: streamingReasoningKey
        val toolName =
            steps.lastOrNull { it.status == ToolStatus.RUNNING }?.toolName
                ?: steps.lastOrNull { it.status == ToolStatus.FAILED }?.toolName
                ?: steps.lastOrNull()?.toolName
        return TurnActivity(
            key = key,
            anchorKey = anchorKey,
            phase = phase,
            toolName = toolName,
            runningCount = runningCount,
            stepCount = steps.size,
            turnStart = turnStart,
            completedAt = completedAt,
            hasFailure = steps.any { it.status == ToolStatus.FAILED },
            reasoningText = reasoning,
            steps = steps,
            changes = parseFileChanges(steps),
        )
    }
}
