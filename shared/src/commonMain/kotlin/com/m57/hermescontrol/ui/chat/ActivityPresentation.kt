package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.config.ChatItemVisibility
import com.m57.hermescontrol.data.config.ChatPrefs

data class ActivityPresentation(
    val showSummary: Boolean,
    val defaultExpanded: Boolean,
    val showReasoning: Boolean,
    val showTools: Boolean,
    val showChanges: Boolean,
)

/**
 * Policy for the turn activity strip. It is separate from row classification so the same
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
