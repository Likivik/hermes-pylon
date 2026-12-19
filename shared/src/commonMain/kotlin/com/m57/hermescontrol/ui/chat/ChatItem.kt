package com.m57.hermescontrol.ui.chat

/**
 * One classification for every transcript row, shared by dispatch, content type and activity grouping.
 *
 * Precedence matches the existing `chatMessageContentType` contract: an inline request wins over a
 * backend timeline label, and a timeline label wins over the underlying role.
 */
enum class ChatItemKind {
    USER_MESSAGE,
    ASSISTANT_MESSAGE,
    TOOL_ACTIVITY,
    APPROVAL,
    CLARIFY,
    SYSTEM_EVENT,
}

fun ChatMessage.chatItemKind(): ChatItemKind =
    when {
        approvalInfo != null -> ChatItemKind.APPROVAL
        clarifyInfo != null -> ChatItemKind.CLARIFY
        displayKind != null -> ChatItemKind.SYSTEM_EVENT
        role == MessageRole.TOOL -> ChatItemKind.TOOL_ACTIVITY
        role == MessageRole.USER -> ChatItemKind.USER_MESSAGE
        role == MessageRole.ASSISTANT -> ChatItemKind.ASSISTANT_MESSAGE
        else -> ChatItemKind.SYSTEM_EVENT
    }
