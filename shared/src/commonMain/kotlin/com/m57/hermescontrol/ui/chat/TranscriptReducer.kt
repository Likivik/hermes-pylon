package com.m57.hermescontrol.ui.chat

/**
 * Transcript transitions as data, resolved by one pure function.
 *
 * The load path in `ChatViewModel` interleaves IO, job cancellation and generation fences with state
 * writes. Those concerns have to stay where they are — a pure function cannot decide whether a
 * response is stale. What it *can* own is the state arithmetic once the answer is known:
 *
 * ```
 * if (!isHistoryRefreshCurrent(fence, owner)) return   // concurrency, stays in the ViewModel
 * state = TranscriptReducer.reduce(state, HistoryLoaded(…))   // arithmetic, testable without coroutines
 * ```
 *
 * Keeping that boundary explicit is the point of the split: ordering bugs stay with the fences, and
 * state-shape bugs become unit tests.
 */
sealed interface TranscriptIntent {
    /** A full refresh began: the screen is loading again and the previous error is stale. */
    data object LoadStarted : TranscriptIntent

    /**
     * The authoritative page arrived and passed every fence.
     *
     * @param authoritative messages the server says are the current page
     * @param baselineIds ids already on screen *before* this load started. This is the only way to
     *   tell "a message that was already here" from "a message that arrived during the load": a
     *   message missing from this set survives the page by design.
     * @param cachedIds ids painted from the local cache during this load
     * @param hasResumeHistory whether the on-screen transcript contains resume placeholders
     * @param useLatestPaging whether the backend answered with `order=latest` paging
     * @param returned how many rows the server said it returned for this page
     * @param offset the page offset actually applied
     * @param pageSize the page size used to decide whether an older page may exist
     */
    data class HistoryLoaded(
        val sessionId: String,
        val authoritative: List<ChatMessage>,
        val baselineIds: Set<String>,
        val cachedIds: Set<String>,
        val hasResumeHistory: Boolean,
        val useLatestPaging: Boolean,
        val returned: Int,
        val offset: Int,
        val pageSize: Int,
    ) : TranscriptIntent

    /**
     * The refresh failed. Two different situations, deliberately two different outcomes: with content
     * on screen the transcript is still usable and gets a stale marker; with nothing on screen the
     * user gets an error.
     */
    data class HistoryFailed(
        val reason: String,
        val nowMs: Long,
    ) : TranscriptIntent

    /** A request for an older page began. */
    data object OlderLoadStarted : TranscriptIntent

    /**
     * The older page did not join onto what is on screen, so it was not spliced.
     *
     * Paging stops rather than showing two unrelated ranges side by side. What is already on screen is kept:
     * a broken seam means rows were skipped, and offering "load older" again would only re-slice the gap.
     */
    data object OlderSeamBroken : TranscriptIntent

    /**
     * An older page arrived and passed every fence: prepend it, drop ids that are already on screen.
     *
     * @param older the page, oldest-first as the server returned it
     * @param limit the page size requested, used to decide whether another page may exist
     * @param effectiveOffset the offset the server actually applied
     */
    data class OlderLoaded(
        val sessionId: String,
        val overlap: Int,
        val older: List<ChatMessage>,
        val useLatestPaging: Boolean,
        val returned: Int,
        val effectiveOffset: Int,
        val limit: Int,
    ) : TranscriptIntent

    /**
     * The account changed. Everything from the old account goes.
     *
     * **Cleared:** the session, its messages, its indicators and todos, the paging flags, the title and the
     * context usage. The whole transcript is the old account's; keeping any of it would show one account's
     * conversation under another's name.
     */
    data object ProfileSwitched : TranscriptIntent

    /**
     * The session confirmed its model, so the measured context window is no longer known.
     *
     * **Set:** [TranscriptState.contextUsage] loses its `maxTokens` only. The usage counts themselves are
     * still real, so they stay; only the ceiling, which belonged to the model that just went away, is dropped.
     */
    data object SessionModelConfirmed : TranscriptIntent
}

object TranscriptReducer {
    fun reduce(
        state: TranscriptState,
        intent: TranscriptIntent,
    ): TranscriptState =
        when (intent) {
            TranscriptIntent.LoadStarted ->
                state.copy(isLoading = true, errorMessage = null)

            is TranscriptIntent.HistoryLoaded -> reduceLoaded(state, intent)

            is TranscriptIntent.HistoryFailed -> reduceFailed(state, intent)

            TranscriptIntent.OlderLoadStarted ->
                state.copy(isLoadingOlder = true)

            TranscriptIntent.OlderSeamBroken ->
                state.copy(isLoadingOlder = false, hasOlderMessages = false)

            is TranscriptIntent.OlderLoaded -> reduceOlderLoaded(state, intent)

            TranscriptIntent.ProfileSwitched -> reduceProfileSwitched(state)

            TranscriptIntent.SessionModelConfirmed ->
                state.copy(contextUsage = state.contextUsage?.copy(maxTokens = null))
        }

    /**
     * The account changed: everything from the old one goes, and the title resets.
     *
     * Wiped on purpose: the session and its transcript, the paging flags, the typing indicator and the context
     * usage. What survives is nothing — a transcript is one account's conversation and cannot be shown under
     * another account's name. The composer and the overlays answer for themselves on the same intent.
     */
    private fun reduceProfileSwitched(state: TranscriptState): TranscriptState =
        state.copy(
            currentSessionId = null,
            isSessionReady = false,
            isLoading = false,
            isLoadingOlder = false,
            hasOlderMessages = false,
            messages = emptyList(),
            subagentIndicators = emptyList(),
            todos = emptyList(),
            chatTitle = "Hermes",
            isAgentTyping = false,
            contextUsage = null,
        )

    private fun reduceLoaded(
        state: TranscriptState,
        intent: TranscriptIntent.HistoryLoaded,
    ): TranscriptState {
        // A resume placeholder is not history: when the server has nothing for this session yet, the
        // placeholder must survive instead of being replaced by an empty page.
        if (intent.authoritative.isEmpty() && intent.hasResumeHistory) {
            return state.copy(isLoading = false, isLoadingOlder = false, staleSince = null)
        }

        // A row that arrived while this load was in flight (streaming, optimistic send) is newer than
        // the page and must not be dropped by it. A row from the baseline or the cache is what the page
        // exists to replace. Which rows are the same message is TranscriptMerge's question, not this
        // file's — the only thing decided here is which unmatched rows are worth keeping.
        val refreshed =
            TranscriptMerge.join(
                sessionId = intent.sessionId,
                held = state.messages,
                incoming = intent.authoritative,
                placement = MergePlacement.Replace,
                retainUnmatchedHeld = { message ->
                    message.id !in intent.baselineIds && message.id !in intent.cachedIds
                },
            )
        val hasOlder =
            if (intent.useLatestPaging) {
                intent.returned >= intent.pageSize && intent.authoritative.isNotEmpty()
            } else {
                intent.offset > 0 && intent.authoritative.isNotEmpty()
            }
        return state.copy(
            messages = refreshed,
            todos = hydrateTodosFromMessages(refreshed).ifEmpty { state.todos },
            isLoading = false,
            hasOlderMessages = hasOlder,
            // The server just spoke: whatever was stale is now current.
            isLoadingOlder = false,
            staleSince = null,
        )
    }

    private fun reduceOlderLoaded(
        state: TranscriptState,
        intent: TranscriptIntent.OlderLoaded,
    ): TranscriptState {
        // A page boundary repeats the rows it overlaps. The join drops those and keeps the page in
        // front of what is held; it no longer relies on ids agreeing between two reads.
        val merged =
            TranscriptMerge.join(
                sessionId = intent.sessionId,
                held = state.messages,
                incoming = intent.older,
                placement = MergePlacement.PrependOlder,
                overlap = intent.overlap,
            )
        val hasOlder =
            if (intent.useLatestPaging) {
                intent.returned >= intent.limit && intent.older.isNotEmpty()
            } else {
                intent.effectiveOffset > 0 && intent.older.isNotEmpty()
            }
        return state.copy(
            messages = merged,
            todos = hydrateTodosFromMessages(merged).ifEmpty { state.todos },
            hasOlderMessages = hasOlder,
        )
    }

    private fun reduceFailed(
        state: TranscriptState,
        intent: TranscriptIntent.HistoryFailed,
    ): TranscriptState =
        if (state.messages.isEmpty()) {
            state.copy(
                isLoading = false,
                isLoadingOlder = false,
                errorMessage = "Failed to load messages: ${intent.reason}",
            )
        } else {
            state.copy(
                isLoading = false,
                isLoadingOlder = false,
                errorMessage = null,
                // Keep the FIRST failure time: a repeated refresh should not keep resetting how long
                // the user has been looking at possibly-stale content.
                staleSince = state.staleSince ?: intent.nowMs,
            )
        }
}
