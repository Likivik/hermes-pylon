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
        /** Reader-computed "older rows exist" answer; when null the legacy window arithmetic is used. */
        val hasOlder: Boolean? = null,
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
        /** Reader-computed "older rows exist" answer; when null the legacy window arithmetic is used. */
        val hasOlder: Boolean? = null,
    ) : TranscriptIntent

    /**
     * The reader reached the bottom (or explicitly resumed following): everything currently loaded is seen.
     * Unread is derived from [TranscriptState.lastSeenKey], so this is the only writer of that anchor.
     */
    data class MarkedSeen(val key: String?) : TranscriptIntent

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

            is TranscriptIntent.OlderLoaded -> reduceOlderLoaded(state, intent)

            TranscriptIntent.ProfileSwitched -> reduceProfileSwitched(state)

            TranscriptIntent.SessionModelConfirmed ->
                state.copy(contextUsage = state.contextUsage?.copy(maxTokens = null))

            is TranscriptIntent.MarkedSeen -> state.copy(lastSeenKey = intent.key)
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
            lastSeenKey = null,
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

        // Cascade-tier precedence (D3): an authoritative row supersedes a provisional row with the same
        // key (the join replaces it in place), and provisional rows the authoritative page covers are
        // dropped rather than merged as peers — a cache/resume placeholder must never survive as a
        // sibling of the server's own row. A row that arrived while the load was in flight (an
        // optimistic send, or a streamed reply not yet marked provisional) is newer than the page and is
        // retained. The baseline rows are what the page exists to replace.
        val refreshed =
            TranscriptMerge.join(
                sessionId = intent.sessionId,
                held = state.messages,
                incoming = intent.authoritative,
                placement = MergePlacement.Replace,
                retainUnmatchedHeld = { message ->
                    !message.provisional && message.id !in intent.baselineIds && message.id !in intent.cachedIds
                },
            )
        val hasOlder =
            intent.hasOlder
                ?: if (intent.useLatestPaging) {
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
            lastSeenKey = reanchorLastSeenKey(state.messages, refreshed, state.lastSeenKey),
        )
    }

    private fun reduceOlderLoaded(
        state: TranscriptState,
        intent: TranscriptIntent.OlderLoaded,
    ): TranscriptState {
        // Rows join by key; an older page that repeats a row already held contributes no new row.
        val merged =
            TranscriptMerge.join(
                sessionId = intent.sessionId,
                held = state.messages,
                incoming = intent.older,
                placement = MergePlacement.PrependOlder,
            )
        // A page that adds nothing is the top of the history, however full the gateway says the window
        // was. Without this the flag stays armed and every scroll to the top re-requests the same window.
        val added = merged.size > state.messages.size
        val hasOlder =
            added &&
                (
                    intent.hasOlder
                        ?: if (intent.useLatestPaging) {
                            intent.returned >= intent.limit
                        } else {
                            intent.effectiveOffset > 0
                        }
                )
        return state.copy(
            messages = merged,
            todos = hydrateTodosFromMessages(merged).ifEmpty { state.todos },
            hasOlderMessages = hasOlder,
            // Older prepends land in front of the anchor by construction, so lastSeenKey is unchanged.
            lastSeenKey = reanchorLastSeenKey(state.messages, merged, state.lastSeenKey),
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
