package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.util.HermesLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** How long a refresh waits for the screen's fence to appear before it gives up. */
private const val FENCE_WAIT_STEPS = 50

private const val FENCE_WAIT_STEP_MS = 100L

/**
 * One change the history area wants made to the transcript.
 *
 * The class below never touches `_uiState`. It decides *what* happened; the ViewModel decides what that
 * means for the screen. That is the whole point of the seam: the ordering rules become testable without a
 * live socket, and a page that loses its race is a value the reducer ignores rather than a field poked
 * from inside a coroutine.
 */
internal sealed interface ChatHistoryUpdate {
    data object OlderStarted : ChatHistoryUpdate

    data class OlderLoaded(
        val older: List<ChatMessage>,
        val useLatestPaging: Boolean,
        val returned: Int,
        val effectiveOffset: Int,
        val limit: Int,
        val hasOlder: Boolean,
    ) : ChatHistoryUpdate

    data object OlderFinished : ChatHistoryUpdate

    data object SyncStarted : ChatHistoryUpdate

    data class SyncMerged(val sessionId: String, val incoming: List<ChatMessage>) : ChatHistoryUpdate

    data object SyncFinished : ChatHistoryUpdate

    data class MessageCountKnown(val sessionId: String, val count: Int) : ChatHistoryUpdate

    data object LoadStarted : ChatHistoryUpdate

    data class LoadSucceeded(
        val sessionId: String,
        val messages: List<ChatMessage>,
        val offset: Int,
        val useLatestPaging: Boolean,
        val returned: Int,
        val baselineIds: Set<String>,
        val hasOlder: Boolean,
    ) : ChatHistoryUpdate

    data class LoadFailed(val reason: String) : ChatHistoryUpdate

    data object LoadFinished : ChatHistoryUpdate
}

/**
 * The fenced async executor for history reads: first window, older pages and catch-up.
 *
 * The REST reading itself (key-addressed API, per-session edge cursors, `hasOlder`) belongs to
 * [HistoryReader]; this class owns only the fences, owner tokens and jobs that make a late answer inert.
 * Every external fact arrives as a lambda so a test can supply a fake for each one.
 */
internal class ChatHistory(
    private val io: CoroutineDispatcher,
    private val launch: (suspend () -> Unit) -> Job,
    private val reader: HistoryReader,
    private val persist: suspend (
        messages: List<ChatMessage>,
        sessionId: String,
        revision: Long,
        stillCurrent: () -> Boolean,
    ) -> Boolean,
    private val captureFence: (sessionId: String) -> HistoryLoadFence?,
    /**
     * The transcript as it stands, so an older page can be checked against the edge it should join to.
     * Empty means "nothing on screen", which has no edge to verify.
     */
    private val readMessages: () -> List<ChatMessage> = { emptyList() },
    private val write: (ChatHistoryUpdate) -> Unit,
) {
    private var olderCounter = 0L
    private var activeOlderOwner: Long? = null
    private var olderJob: Job? = null

    private var refreshCounter = 0L
    private var activeRefreshOwner: Long? = null
    private var refreshJob: Job? = null

    private var syncCounter = 0L
    private var activeSyncOwner: Long? = null
    private var syncJob: Job? = null

    /** True while a sync is in flight; the guard for "do not start another". */
    val isSyncing: Boolean get() = activeSyncOwner != null

    /**
     * The session whose top has already been reached.
     *
     * A paging window past the end answers with nothing new. Without this latch every further scroll to
     * the top asks for that window again: the answer — no new rows — is indistinguishable from "the page
     * is not applied yet". One flag per session ends it, and a fresh page load clears it.
     */
    private var exhaustedSessionId: String? = null

    /** Key-addressed "load older": rows before the current oldest key of the loaded span. */
    fun loadOlder(
        sessionId: String,
        hasOlderMessages: Boolean,
        isLoadingOlder: Boolean,
        pageSize: Int,
    ) {
        if (exhaustedSessionId == sessionId) return
        if (!hasOlderMessages || isLoadingOlder) return
        val fence = captureFence(sessionId) ?: return

        val owner = ++olderCounter
        activeOlderOwner = owner
        write(ChatHistoryUpdate.OlderStarted)

        olderJob =
            launch {
                try {
                    val result = reader.older(sessionId, pageSize)
                    if (activeOlderOwner != owner || fence.check() != null) return@launch
                    when (result) {
                        is HistoryRead.Drift ->
                            reanchor(sessionId, pageSize, fence, owner = { activeOlderOwner == owner })
                        is HistoryRead.Loaded -> {
                            val page = result.page
                            val heldKeys = readMessages().mapTo(HashSet()) { it.key }
                            val added = page.rows.filter { it.key !in heldKeys }
                            if (added.isEmpty()) exhaustedSessionId = sessionId
                            val outcome = ingest(fence, page.rows) { activeOlderOwner == owner }
                            if (outcome !is IngestOutcome.Accepted) return@launch
                            write(
                                ChatHistoryUpdate.OlderLoaded(
                                    older = added,
                                    useLatestPaging = page.useLatestPaging,
                                    returned = page.returned,
                                    effectiveOffset = page.offset,
                                    limit = pageSize,
                                    hasOlder = page.hasOlder && added.isNotEmpty(),
                                ),
                            )
                        }

                        is HistoryRead.Failed, HistoryRead.Aborted -> Unit
                    }
                } finally {
                    release(owner)
                }
            }
    }

    /** Cancels the in-flight older load, if any. Used when the session is replaced under it. */
    fun retireOlder() {
        val owner = activeOlderOwner ?: return
        if (activeOlderOwner != owner) return
        activeOlderOwner = null
        olderJob?.cancel()
        olderJob = null
        write(ChatHistoryUpdate.OlderFinished)
    }

    /**
     * A key-addressed catch-up read: rows newer than the newest loaded key.
     *
     * Runs on reconnect and, while the socket is down, as the fallback poll. Key-based upsert makes a
     * re-delivered row idempotent, so the read never duplicates history.
     */
    fun sync(
        sessionId: String,
        isLoading: Boolean,
        isLoadingOlder: Boolean,
        isAgentTyping: Boolean,
        isStreaming: Boolean,
        newestKey: String?,
        pageSize: Int,
    ) {
        val request =
            planSync(
                isSyncing = isSyncing,
                isLoading = isLoading,
                isLoadingOlder = isLoadingOlder,
                isAgentTyping = isAgentTyping,
                isStreaming = isStreaming,
                newestKey = newestKey,
                pageSize = pageSize,
            ) ?: return
        val fence = captureFence(sessionId) ?: return

        val owner = ++syncCounter
        activeSyncOwner = owner
        write(ChatHistoryUpdate.SyncStarted)

        syncJob =
            launch {
                try {
                    val result = reader.after(sessionId, request.afterKey, request.limit)
                    if (activeSyncOwner != owner || fence.check() != null) return@launch
                    when (result) {
                        is HistoryRead.Loaded -> {
                            val incoming = result.page.rows
                            if (incoming.isEmpty() || activeSyncOwner != owner || fence.check() != null) return@launch
                            val outcome = ingest(fence, incoming) { activeSyncOwner == owner }
                            if (outcome !is IngestOutcome.Accepted) return@launch
                            write(ChatHistoryUpdate.SyncMerged(sessionId, incoming))
                        }

                        // The catch-up window no longer meets the log (a gap or more rows than one window):
                        // re-anchor with a fresh authoritative read instead of appending over a hole.
                        HistoryRead.Drift ->
                            reanchor(sessionId, pageSize, fence, owner = { activeSyncOwner == owner })

                        is HistoryRead.Failed, HistoryRead.Aborted -> Unit
                    }
                } finally {
                    releaseSync(owner)
                }
            }
    }

    /** Cancels an in-flight sync, e.g. when the session is replaced under it. */
    fun retireSync() {
        if (activeSyncOwner == null) return
        activeSyncOwner = null
        syncCounter++
        syncJob?.cancel()
        syncJob = null
        write(ChatHistoryUpdate.SyncFinished)
    }

    private fun releaseSync(owner: Long) {
        if (activeSyncOwner != owner) return
        activeSyncOwner = null
        syncJob = null
        write(ChatHistoryUpdate.SyncFinished)
    }

    /**
     * The screen's fence for [sessionId], waiting while the app state settles.
     *
     * `switchSession` returns before the session resume lands, so on a cold open the fence is not
     * there yet. Returns null only when the state never becomes current or a newer load takes over.
     */
    private suspend fun awaitFence(
        sessionId: String,
        owner: Long,
    ): HistoryLoadFence? {
        repeat(FENCE_WAIT_STEPS) {
            if (activeRefreshOwner != owner) return null
            captureFence(sessionId)?.let { return it }
            withContext(io) { delay(FENCE_WAIT_STEP_MS) }
        }
        return null
    }

    /**
     * The authoritative load for one session: the reader decides the honest first window and owns the
     * paging mode; this path only fences, persists and publishes it.
     *
     * A refresh supersedes any incremental sync or older-page load, so those are retired first — before the
     * persistence barrier and the fence capture — otherwise a queued write could become authoritative after
     * it.
     */
    fun refresh(
        sessionId: String,
        baselineIds: Set<String>,
        pageSize: Int,
        awaitSessionOperations: suspend (String) -> Unit,
    ) {
        retireSync()
        retireOlder()
        // A reload starts from the newest page again, so the top is unknown once more.
        exhaustedSessionId = null
        val owner = ++refreshCounter
        activeRefreshOwner = owner
        refreshJob?.cancel()
        write(ChatHistoryUpdate.LoadStarted)

        refreshJob =
            launch {
                try {
                    withContext(io) { awaitSessionOperations(sessionId) }
                    if (activeRefreshOwner != owner) return@launch
                    // A cold open races the app state: the fence is not there yet when `switchSession`
                    // has just returned. Dropping the authoritative load here left the transcript to the
                    // sync loop, so a not-yet-ready fence is a wait, not an abort.
                    val fence = awaitFence(sessionId, owner) ?: return@launch
                    if (activeRefreshOwner != owner || fence.check() != null) return@launch

                    val result = reader.newestWindow(sessionId, pageSize)
                    if (activeRefreshOwner != owner || fence.check() != null) return@launch
                    when (result) {
                        is HistoryRead.Loaded -> {
                            val page = result.page
                            val outcome = ingest(fence, page.rows) { activeRefreshOwner == owner }
                            if (outcome !is IngestOutcome.Accepted) return@launch
                            write(
                                ChatHistoryUpdate.LoadSucceeded(
                                    sessionId = sessionId,
                                    messages = page.rows,
                                    offset = page.offset,
                                    useLatestPaging = page.useLatestPaging,
                                    returned = page.returned,
                                    baselineIds = baselineIds,
                                    hasOlder = page.hasOlder,
                                ),
                            )
                        }

                        is HistoryRead.Failed -> write(ChatHistoryUpdate.LoadFailed(result.reason))
                        HistoryRead.Aborted, HistoryRead.Drift -> Unit
                    }
                } finally {
                    releaseRefresh(owner)
                }
            }
    }

    /** Cancels the in-flight refresh, e.g. when the session is switched under it. */
    fun retireRefresh() {
        activeRefreshOwner = null
        refreshCounter++
        refreshJob?.cancel()
        refreshJob = null
        write(ChatHistoryUpdate.LoadFinished)
    }

    private fun releaseRefresh(owner: Long) {
        if (activeRefreshOwner != owner) return
        activeRefreshOwner = null
        refreshJob = null
        write(ChatHistoryUpdate.LoadFinished)
    }

    /**
     * Gap recovery (D1): a page whose edge key does not meet the log's edge is discarded and the reader
     * re-anchors with a fresh first window instead of repairing offsets.
     */
    private suspend fun reanchor(
        sessionId: String,
        pageSize: Int,
        fence: HistoryLoadFence,
        owner: () -> Boolean,
    ) {
        val renewed = reader.newestWindow(sessionId, pageSize)
        if (!owner() || fence.check() != null) return
        if (renewed !is HistoryRead.Loaded) return
        val page = renewed.page
        val outcome = ingest(fence, page.rows) { owner() }
        if (outcome !is IngestOutcome.Accepted) return
        write(
            ChatHistoryUpdate.LoadSucceeded(
                sessionId = sessionId,
                messages = page.rows,
                offset = page.offset,
                useLatestPaging = page.useLatestPaging,
                returned = page.returned,
                baselineIds = emptySet(),
                hasOlder = page.hasOlder,
            ),
        )
    }

    /**
     * Persist a page and decide whether to publish it, in one place.
     *
     * The shape is deliberate: check → persist → check. The store's own `stillCurrent` guard runs inside
     * the write, so a page that loses ownership while it is queued is refused by the store rather than
     * written and then overwritten. [IngestOutcome] then says exactly what happened.
     *
     * @param isOwnerCurrent ownership of this write path only; the transcript identity is the fence's job.
     */
    private suspend fun ingest(
        fence: HistoryLoadFence,
        rows: List<ChatMessage>,
        isOwnerCurrent: () -> Boolean,
    ): IngestOutcome {
        val beforeNow = if (isOwnerCurrent()) fence.check() else ClaimRejection.OwnerChanged
        if (beforeNow != null) return IngestOutcome.RejectedBeforeWrite(beforeNow).also(::recordDrop)

        val persisted =
            withContext(io) {
                persist(rows, fence.sessionId, fence.transcriptRevision) {
                    isOwnerCurrent() && fence.check() == null
                }
            }
        if (!persisted) return IngestOutcome.RejectedByStore.also(::recordDrop)

        // Rows are written. A later rejection suppresses publication only — it never implies rollback.
        val afterNow = if (isOwnerCurrent()) fence.check() else ClaimRejection.OwnerChanged
        if (afterNow != null) return IngestOutcome.CommittedButStale(afterNow).also(::recordDrop)
        return IngestOutcome.Accepted(rows.size)
    }

    /** The drop is a fact about this app, not a state update: it goes to the log, not to the transcript. */
    private fun recordDrop(outcome: IngestOutcome) {
        when (outcome) {
            is IngestOutcome.Accepted -> Unit
            is IngestOutcome.RejectedBeforeWrite ->
                HermesLog.w("ChatHistory", "page dropped before write: ${outcome.reason}")
            IngestOutcome.RejectedByStore ->
                HermesLog.w("ChatHistory", "store refused the page")
            is IngestOutcome.CommittedButStale ->
                HermesLog.w("ChatHistory", "page committed but not published: ${outcome.reason}")
        }
    }

    /**
     * How many messages the session has, preferring a number the client already knows.
     *
     * The rail usually knows the count, so most calls cost nothing. When it does not, the reader asks the
     * gateway for one precise `getSession` row. When even that fails, the transcript's own size is the
     * honest fallback: it is what the user can actually see.
     */
    suspend fun serverMessageCount(
        sessionId: String,
        knownCount: Int?,
        transcriptSize: Int,
        isCurrent: () -> Boolean,
    ): Int? {
        if (!isCurrent()) return null
        if (knownCount != null) return knownCount.takeIf { isCurrent() }
        val fetched = reader.count(sessionId)
        if (fetched != null) {
            if (!isCurrent()) return null
            write(ChatHistoryUpdate.MessageCountKnown(sessionId, fetched))
            return fetched.takeIf { isCurrent() }
        }
        return transcriptSize.takeIf { isCurrent() }
    }

    private fun release(owner: Long) {
        if (activeOlderOwner != owner) return
        activeOlderOwner = null
        olderJob = null
        write(ChatHistoryUpdate.OlderFinished)
    }
}
