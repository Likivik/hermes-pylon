package com.m57.hermescontrol.ui.chat

/**
 * Whether a background sync should run, and from where.
 *
 * A sync must never fight another history operation: while a load is in flight, while the agent is
 * typing, or while a message is streaming, a sync would either duplicate rows or yank the transcript
 * out from under the user. Those five guards lived as one long boolean inside `syncCurrentSession`,
 * next to the offset arithmetic, and could only be exercised through the ViewModel.
 *
 * The offset itself has two modes, same as older-load:
 *  - `latest`: sync always asks from the newest end, offset 0;
 *  - otherwise: sync continues after the highest server index already in the transcript.
 *
 * The mode follows the transcript's own handles: rows mapped from `latest` paging carry `msg.id`
 * handles that are meaningless as list offsets, so any such row keeps the sync on the newest end —
 * the ViewModel's `latestPaging` flag can lag the rows (a sync merge does not raise it).
 *
 * A transcript with no server rows yet has no far edge to continue from. Asking the loaded offset
 * there opened a session at the *beginning* of its history and crawled forward one page per poll, so
 * an empty window seeds from the newest end instead — the same request as the refresh probe.
 */
data class SyncRequest(
    val offset: Int,
    val limit: Int,
    val useLatestPaging: Boolean,
)

/**
 * @param serverIndexes the server-side indexes of messages already in the transcript, if any.
 * @return the page to request, or `null` when this is a bad moment to sync.
 */
fun planSync(
    isSyncing: Boolean,
    isLoading: Boolean,
    isLoadingOlder: Boolean,
    isAgentTyping: Boolean,
    isStreaming: Boolean,
    latestPaging: Boolean,
    serverIndexes: List<Int>,
    pageSize: Int,
    serverHandlesLatest: Boolean = false,
): SyncRequest? {
    if (isSyncing || isLoading || isLoadingOlder || isAgentTyping || isStreaming) return null

    val seedsNewest = latestPaging || serverHandlesLatest || serverIndexes.isEmpty()

    val offset =
        if (seedsNewest) {
            0
        } else {
            checkNotNull(serverIndexes.maxOrNull()) + 1
        }

    return SyncRequest(offset = offset, limit = pageSize, useLatestPaging = seedsNewest)
}
