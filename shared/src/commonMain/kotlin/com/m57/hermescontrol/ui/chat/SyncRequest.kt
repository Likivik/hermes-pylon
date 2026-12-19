package com.m57.hermescontrol.ui.chat

/**
 * Whether a catch-up read should run, and from which key.
 *
 * WS is the live tail. A REST catch-up runs on reconnect (and as the dead-man's-switch poll while the
 * socket is down), never on a timer while WS is connected. A sync must never fight another history
 * operation: while a load is in flight, while the agent is typing, or while a message is streaming, a
 * catch-up would either duplicate rows or yank the transcript out from under the user.
 *
 * The request is key-addressed: rows newer than [afterKey] (the newest key already loaded). A transcript
 * with no loaded rows has no anchor, so there is nothing to catch up from — a fresh read owns that case.
 */
data class SyncRequest(
    val afterKey: String,
    val limit: Int,
)

/**
 * @param newestKey the newest key already loaded, or `null` when the transcript is empty.
 * @return the catch-up request, or `null` when this is a bad moment to sync.
 */
fun planSync(
    isSyncing: Boolean,
    isLoading: Boolean,
    isLoadingOlder: Boolean,
    isAgentTyping: Boolean,
    isStreaming: Boolean,
    newestKey: String?,
    pageSize: Int,
): SyncRequest? {
    if (isSyncing || isLoading || isLoadingOlder || isAgentTyping || isStreaming) return null
    if (newestKey == null) return null
    return SyncRequest(afterKey = newestKey, limit = pageSize)
}
