package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.config.ChatItemVisibility
import com.m57.hermescontrol.data.config.ChatPrefs

/**
 * What one message should look like in the transcript list.
 *
 * [bubble] is false when the message renders nothing. The item stays in the list on purpose: the
 * list keeps its length, so row keys, search match indices and the scroll controller's item count
 * stay correct without knowing this feature exists.
 */
data class MessagePresentation(
    val bubble: Boolean = true,
)

/**
 * Visibility for ordinary transcript rows.
 *
 * Tool rows and reasoning are no longer per-message cards; they live inside the turn activity strip
 * and are governed by [activityPresentationFor]. This function therefore only answers whether a
 * plain message bubble exists. `SYSTEM` is never suppressed: approvals arrive as `SystemBubble` on a
 * `SYSTEM` message, and hiding one would leave the agent waiting on an answer nobody can see.
 */
@Suppress("UNUSED_PARAMETER")
fun presentationFor(
    message: ChatMessage,
    prefs: ChatPrefs,
): MessagePresentation =
    when (message.role) {
        MessageRole.TOOL -> MessagePresentation(bubble = false)
        MessageRole.ASSISTANT ->
            MessagePresentation(bubble = message.content.isNotBlank() || message.isStreaming)
        MessageRole.SYSTEM, MessageRole.USER -> MessagePresentation(bubble = true)
    }

data class ActivityPresentation(
    val showSummary: Boolean,
    val defaultExpanded: Boolean,
    val showReasoning: Boolean,
    val showTools: Boolean,
    val showChanges: Boolean,
)

/**
 * Policy for the turn activity strip. It is separate from message presentation so the same
 * reasoning/tool settings keep their meaning, but the strip is one disclosure instead of a card per
 * item. Failures survive the hidden setting; a live phase always renders its line regardless.
 */
fun activityPresentationFor(
    activity: TurnActivity,
    prefs: ChatPrefs,
): ActivityPresentation {
    val hasReasoning = activity.reasoningText.isNotBlank()
    val hasTools = activity.steps.isNotEmpty()
    val showReasoning = hasReasoning && prefs.reasoningVisibility != ChatItemVisibility.HIDDEN
    val showTools = hasTools && prefs.toolVisibility != ChatItemVisibility.HIDDEN
    val showChanges = activity.changes.any { it.status == ToolStatus.COMPLETED }
    val showSummary = showReasoning || showTools || activity.hasFailure || showChanges
    val defaultExpanded =
        (hasReasoning && prefs.reasoningVisibility == ChatItemVisibility.SHOWN) ||
            (hasTools && prefs.toolVisibility == ChatItemVisibility.SHOWN)
    return ActivityPresentation(
        showSummary = showSummary,
        defaultExpanded = defaultExpanded,
        showReasoning = showReasoning,
        showTools = showTools,
        showChanges = showChanges,
    )
}
