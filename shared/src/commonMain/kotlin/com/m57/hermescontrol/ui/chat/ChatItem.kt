package com.m57.hermescontrol.ui.chat

/**
 * Stable row taxonomy shared by list keys/content types, grouping, activity, search and rendering.
 * Every value is projected from one [TranscriptRow] resolved in [resolveTranscriptRow].
 */
enum class ChatItemKind {
    USER_MESSAGE,
    ASSISTANT_MESSAGE,
    TOOL_ACTIVITY,
    APPROVAL,
    CLARIFY,
    SYSTEM_EVENT,
}

/**
 * The single classification of one transcript row.
 *
 * Precedence: approval → clarify → backend timeline tag → untagged fallback → role. Approval and
 * clarify are inline requests and win over any tag or role; a tagged row is never a user bubble;
 * untagged background-process and max-iterations rows become timeline markers; every other row is
 * an ordinary role bubble. [bubble] is false for rows that render nothing (tools); their list slot
 * is still kept so keys, search indices and scroll counts stay stable.
 */
sealed interface TranscriptRow {
    val message: ChatMessage
    val kind: ChatItemKind
    val bubble: Boolean

    data class Approval(override val message: ChatMessage) : TranscriptRow {
        override val kind: ChatItemKind = ChatItemKind.APPROVAL
        override val bubble: Boolean = true
    }

    data class Clarify(override val message: ChatMessage) : TranscriptRow {
        override val kind: ChatItemKind = ChatItemKind.CLARIFY
        override val bubble: Boolean = true
    }

    data class Timeline(
        override val message: ChatMessage,
        val event: SystemTimelineEvent,
    ) : TranscriptRow {
        override val kind: ChatItemKind = ChatItemKind.SYSTEM_EVENT
        override val bubble: Boolean = true
    }

    data class ToolActivity(override val message: ChatMessage) : TranscriptRow {
        override val kind: ChatItemKind = ChatItemKind.TOOL_ACTIVITY
        override val bubble: Boolean = false
    }

    data class User(override val message: ChatMessage) : TranscriptRow {
        override val kind: ChatItemKind = ChatItemKind.USER_MESSAGE
        override val bubble: Boolean = true
    }

    data class Assistant(override val message: ChatMessage) : TranscriptRow {
        override val kind: ChatItemKind = ChatItemKind.ASSISTANT_MESSAGE
        override val bubble: Boolean = message.content.isNotBlank() || message.isStreaming
    }

    data class System(override val message: ChatMessage) : TranscriptRow {
        override val kind: ChatItemKind = ChatItemKind.SYSTEM_EVENT
        override val bubble: Boolean = true
    }
}

fun resolveTranscriptRow(message: ChatMessage): TranscriptRow =
    when {
        message.approvalInfo != null -> TranscriptRow.Approval(message)
        message.clarifyInfo != null -> TranscriptRow.Clarify(message)
        message.displayKind != null -> TranscriptRow.Timeline(message, taggedTimelineEvent(message))
        message.role == MessageRole.USER -> {
            val fallback = untaggedTimelineEvent(message)
            if (fallback != null) TranscriptRow.Timeline(message, fallback) else TranscriptRow.User(message)
        }
        message.role == MessageRole.TOOL -> TranscriptRow.ToolActivity(message)
        message.role == MessageRole.ASSISTANT -> TranscriptRow.Assistant(message)
        else -> TranscriptRow.System(message)
    }

/** Whether two adjacent rows belong to the same visual bubble group. */
fun sameTranscriptGroup(
    previous: ChatMessage,
    current: ChatMessage,
): Boolean = resolveTranscriptRow(previous).kind == resolveTranscriptRow(current).kind

/**
 * Whether a session already has an established transcript (authoritative rows or non-system rows).
 * Used by the resume guard so a lone timeline marker cannot block a resume snapshot.
 */
fun hasEstablishedTranscript(messages: List<ChatMessage>): Boolean =
    messages.any { message ->
        message.origin is MessageOrigin.Rest ||
            resolveTranscriptRow(message).kind != ChatItemKind.SYSTEM_EVENT
    }
