package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.config.ChatItemVisibility
import com.m57.hermescontrol.data.config.ChatPrefs

/** How a reasoning block is presented. [NONE] means it is not rendered at all. */
enum class Fold { OPEN, FOLDED, NONE }

/** How a tool call is presented. */
enum class ToolMode {
    /** Nothing at all. */
    NONE,

    /** One progress line, for a tool that is still running. */
    PROGRESS,

    /** The normal, tappable bubble. */
    CARD,
}

/**
 * What one message should look like.
 *
 * [bubble] is false when the message renders nothing. The item stays in the list on purpose: the list
 * keeps its length, so row keys, search match indices and the scroll controller's item count stay
 * correct without knowing this feature exists.
 */
data class MessagePresentation(
    val bubble: Boolean = true,
    val reasoning: Fold = Fold.NONE,
    val tool: ToolMode = ToolMode.NONE,
    val toolExpanded: Boolean = false,
)

/**
 * The whole visibility policy, as one function so it can be tested as a table.
 *
 * `SYSTEM` is never suppressed: approvals are `SystemBubble` on a `SYSTEM` message, and a setting
 * that could hide one would leave the agent waiting on an answer nobody can see.
 */
fun presentationFor(
    message: ChatMessage,
    prefs: ChatPrefs,
): MessagePresentation =
    when (message.role) {
        MessageRole.TOOL -> toolPresentation(message, prefs.toolVisibility)
        MessageRole.ASSISTANT -> assistantPresentation(message, prefs.reasoningVisibility)
        MessageRole.SYSTEM, MessageRole.USER -> MessagePresentation(bubble = true)
    }

private fun assistantPresentation(
    message: ChatMessage,
    visibility: ChatItemVisibility,
): MessagePresentation {
    val fold =
        when (visibility) {
            ChatItemVisibility.SHOWN -> Fold.OPEN
            ChatItemVisibility.COLLAPSED -> Fold.FOLDED
            ChatItemVisibility.HIDDEN -> Fold.NONE
        }
    val hasText = message.content.isNotBlank()
    // An answer that is only hidden reasoning is not an answer: a card with a timestamp and a copy
    // button around nothing. Streaming is the exception — the typing indicator is the only sign that
    // work is happening.
    val renders = hasText || message.isStreaming || fold != Fold.NONE
    return MessagePresentation(bubble = renders, reasoning = fold)
}

private fun toolPresentation(
    message: ChatMessage,
    visibility: ChatItemVisibility,
): MessagePresentation =
    when (visibility) {
        ChatItemVisibility.HIDDEN ->
            if (message.toolStatus == ToolStatus.RUNNING) {
                MessagePresentation(bubble = true, tool = ToolMode.PROGRESS)
            } else {
                MessagePresentation(bubble = false, tool = ToolMode.NONE)
            }

        ChatItemVisibility.COLLAPSED -> MessagePresentation(bubble = true, tool = ToolMode.CARD)
        ChatItemVisibility.SHOWN ->
            MessagePresentation(bubble = true, tool = ToolMode.CARD, toolExpanded = true)
    }
