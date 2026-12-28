package com.m57.hermescontrol.data.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

data class SessionMessagesResponse(
    val session_id: String? = null,
    val profile: String? = null,
    val messages: List<SessionMessage>,
    val pagination: SessionMessagePagination? = null,
)

data class SessionMessagePagination(
    val limit: Int? = null,
    val offset: Int = 0,
    val order: String? = null,
    val returned: Int = 0,
    val total: Int? = null,
    val has_more: Boolean? = null,
    val next_cursor: String? = null,
)

data class SessionMessage(
    val id: Int? = null,
    val role: String? = null,
    val content: String? = null,
    val timestamp: JsonElement? = null,
    val type: String? = null,
    val toolCallId: String? = null,
    val toolName: String? = null,
    val reasoning: String? = null,
    val legacyReasoningText: String? = null,
    val displayKind: String? = null,
    val displayMetadata: JsonElement? = null,
    /**
     * The store's stable message identity, minted at insert (`message_uid` on the wire).
     *
     * Deliberately kept apart from [id]: [id] is the SQLite rowid and is load-bearing as an integer
     * (`serverMessageIndex` parses it for paging), while this is the one thing that does not move when
     * compaction writes the same logical message to a new row.
     */
    val messageUid: String? = null,
) {
    val timestampText: String?
        get() = (timestamp as? JsonPrimitive)?.content

    val contentText: String
        get() = content.orEmpty()

    val reasoningText: String
        get() = reasoning ?: legacyReasoningText.orEmpty()
}
