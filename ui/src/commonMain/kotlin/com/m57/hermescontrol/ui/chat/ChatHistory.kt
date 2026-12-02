package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.model.SessionMessage
import com.m57.hermescontrol.data.model.SessionMessagesResponse
import com.m57.hermescontrol.data.remote.NetworkResult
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
        /** Rows re-read at the seam, so the transcript can join them instead of showing them twice. */
        val overlap: Int,
        val older: List<ChatMessage>,
        val useLatestPaging: Boolean,
        val returned: Int,
        val effectiveOffset: Int,
        val limit: Int,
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
    ) : ChatHistoryUpdate

    data class LoadFailed(val reason: String) : ChatHistoryUpdate

    data object LoadFinished : ChatHistoryUpdate
}

/**
 * The "load older" read, with its own counters and job.
 *
 * This is the first slice that genuinely *owns* state — `olderLoadCounter`, the active owner token and the
 * job handle all live here now. Extension-function extraction never worked for this area for exactly that
 * reason; a class with explicit inputs does, because nothing it needs is read from a field it does not own.
 *
 * Every external fact arrives as a lambda: fetching, mapping, persisting, capturing the fence, and checking
 * that the fence still holds. None of them are fields, so a test can supply a fake for each one.
 */
internal class ChatHistory(
    private val io: CoroutineDispatcher,
    private val launch: (suspend () -> Unit) -> Job,
    private val fetchPage: suspend (
        sessionId: String,
        offset: Int,
        limit: Int,
        order: String?,
    ) -> NetworkResult<SessionMessagesResponse>,
    private val mapMessages: (
        sessionId: String,
        raw: List<SessionMessage>,
        offset: Int,
        latest: Boolean,
    ) -> List<ChatMessage>,
    private val persist: suspend (
        messages: List<ChatMessage>,
        sessionId: String,
        revision: Long,
        stillCurrent: () -> Boolean,
    ) -> Boolean,
    private val captureFence: (sessionId: String) -> HistoryLoadFence?,
    /**
     * The transcript as it stands, so an older page can be checked against the seam it should join to.
     * Empty means "nothing on screen", which has no seam to verify.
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
     * A paging window past the end answers with the seam rows and nothing else, or with nothing at all. Without
     * this latch every further scroll to the top asks for that window again: the offset it computes is the same
     * one, and the answer — no new rows — is indistinguishable from "the page is not applied yet". One flag
     * per session ends it, and a fresh page load clears it.
     */
    private var exhaustedSessionId: String? = null

    fun loadOlder(
        sessionId: String,
        hasOlderMessages: Boolean,
        isLoadingOlder: Boolean,
        latestPaging: Boolean,
        loadedOffset: Int,
        pageSize: Int,
        seamOverlap: Int = OLDER_PAGE_OVERLAP,
    ) {
        println(
            "CHATDIAG history.loadOlder hasOlder=$hasOlderMessages loading=$isLoadingOlder " +
                "latest=$latestPaging offset=$loadedOffset exhausted=${exhaustedSessionId == sessionId}",
        )
        if (exhaustedSessionId == sessionId) return
        val request =
            planOlderLoad(
                hasOlderMessages = hasOlderMessages,
                isLoadingOlder = isLoadingOlder,
                latestPaging = latestPaging,
                loadedOffset = loadedOffset,
                pageSize = pageSize,
                overlap = seamOverlap,
            ) ?: return
        val fence = captureFence(sessionId) ?: return

        val owner = ++olderCounter
        activeOlderOwner = owner
        write(ChatHistoryUpdate.OlderStarted)

        olderJob =
            launch {
                try {
                    val result =
                        fetchPage(
                            sessionId,
                            request.fetchOffset,
                            request.fetchLimit,
                            if (request.useLatestPaging) "latest" else null,
                        )
                    if (result !is NetworkResult.Success || !isOlderCurrent(owner, fence)) return@launch
                    val effectiveOffset = result.data.pagination?.offset ?: request.offset
                    val fetched =
                        mapMessages(
                            sessionId,
                            result.data.messages.orEmpty(),
                            effectiveOffset,
                            request.useLatestPaging,
                        )

                    // The store cannot dedupe: its primary key is the id, and an id carries a timestamp, so a
                    // repeated row would insert as a new one. Join before writing. The transcript gets the same
                    // joined page, so there is no second opinion about which rows are real.
                    val held = readMessages()
                    val merged =
                        TranscriptMerge.joinReporting(
                            sessionId = sessionId,
                            held = held,
                            incoming = fetched,
                            placement = MergePlacement.PrependOlder,
                            overlap = request.overlap,
                        )
                    val older = merged.added
                    // Nothing new means the seam is the top of the history. Latch it here, where the join
                    // already knows, so no later scroll can ask for the same impossible window again.
                    if (older.isEmpty()) exhaustedSessionId = sessionId
                    if (request.overlap > 0 && held.isNotEmpty() && fetched.isNotEmpty() &&
                        merged.messages.size == held.size + fetched.size
                    ) {
                        HermesLog.w("ChatHistory", "an older page shared no row with the transcript")
                    }

                    // Both numbers describe the PAGE, not the fetch window: the seam rows we asked for on
                    // top are not part of the page, and page-fullness (`returned >= limit`) is what says
                    // whether more history exists. Counting them would make every short page look full.
                    val returned =
                        ((result.data.pagination?.returned ?: fetched.size) - request.overlap).coerceAtLeast(0)

                    val outcome = ingest(fence, merged.messages) { activeOlderOwner == owner }
                    if (outcome !is IngestOutcome.Accepted) return@launch
                    println(
                        "CHATDIAG history.landed session=${sessionId.take(12)} " +
                            "added=${older.size} total=${merged.messages.size} returned=$returned",
                    )
                    write(
                        ChatHistoryUpdate.OlderLoaded(
                            older = older,
                            // already joined against the page above; the transcript has nothing left to match
                            overlap = 0,
                            useLatestPaging = request.useLatestPaging,
                            returned = returned,
                            effectiveOffset = effectiveOffset,
                            limit = request.limit,
                        ),
                    )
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

    /** Continues the transcript from where it already is, without touching what the user is reading. */
    fun sync(
        sessionId: String,
        isLoading: Boolean,
        isLoadingOlder: Boolean,
        isAgentTyping: Boolean,
        isStreaming: Boolean,
        latestPaging: Boolean,
        serverIndexes: List<Int>,
        pageSize: Int,
        serverHandlesLatest: Boolean = false,
    ) {
        val request =
            planSync(
                isSyncing = isSyncing,
                isLoading = isLoading,
                isLoadingOlder = isLoadingOlder,
                isAgentTyping = isAgentTyping,
                isStreaming = isStreaming,
                latestPaging = latestPaging,
                serverIndexes = serverIndexes,
                pageSize = pageSize,
                serverHandlesLatest = serverHandlesLatest,
            ) ?: return
        val fence = captureFence(sessionId) ?: return

        val owner = ++syncCounter
        activeSyncOwner = owner
        write(ChatHistoryUpdate.SyncStarted)

        syncJob =
            launch {
                try {
                    val result =
                        fetchPage(
                            sessionId,
                            request.offset,
                            request.limit,
                            if (request.useLatestPaging) "latest" else null,
                        )
                    if (result !is NetworkResult.Success || !isSyncCurrent(owner, fence)) return@launch
                    val incoming =
                        mapMessages(
                            sessionId,
                            result.data.messages.orEmpty(),
                            request.offset,
                            request.useLatestPaging,
                        )
                    if (incoming.isEmpty() || !isSyncCurrent(owner, fence)) return@launch
                    val outcome = ingest(fence, incoming) { activeSyncOwner == owner }
                    if (outcome !is IngestOutcome.Accepted) return@launch
                    write(ChatHistoryUpdate.SyncMerged(sessionId, incoming))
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
     * The authoritative load for one session: probe the newest page, decide where to start, fetch it.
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
        countProvider: suspend () -> Int?,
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
                    // sync loop, which opened the session at the oldest page — so a not-yet-ready fence
                    // is a wait, not an abort.
                    val fence = awaitFence(sessionId, owner) ?: return@launch
                    if (!isRefreshCurrent(fence, owner)) return@launch

                    val probe = fetchPage(sessionId, 0, pageSize, "latest")
                    if (!isRefreshCurrent(fence, owner)) return@launch
                    val probeOrder = (probe as? NetworkResult.Success)?.data?.pagination?.order
                    val messageCount =
                        if (probeOrder != "latest") {
                            countProvider() ?: return@launch
                        } else {
                            null
                        }
                    if (!isRefreshCurrent(fence, owner)) return@launch

                    val plan =
                        planFirstLoad(
                            probeSucceeded = probe is NetworkResult.Success,
                            probeOrder = probeOrder,
                            messageCount = messageCount,
                            pageSize = pageSize,
                        ) ?: return@launch

                    val result =
                        when {
                            plan.useLatestPaging -> probe
                            probe is NetworkResult.Failure -> probe
                            else -> fetchPage(sessionId, plan.offset, pageSize, null)
                        }
                    if (!isRefreshCurrent(fence, owner)) return@launch

                    when (result) {
                        is NetworkResult.Success -> {
                            val offset = result.data.pagination?.offset ?: plan.offset
                            val mapped =
                                mapMessages(
                                    sessionId,
                                    result.data.messages.orEmpty(),
                                    offset,
                                    plan.useLatestPaging,
                                )
                            val outcome = ingest(fence, mapped) { activeRefreshOwner == owner }
                            if (outcome !is IngestOutcome.Accepted) return@launch
                            write(
                                ChatHistoryUpdate.LoadSucceeded(
                                    sessionId = sessionId,
                                    messages = mapped,
                                    offset = offset,
                                    useLatestPaging = plan.useLatestPaging,
                                    returned = result.data.pagination?.returned ?: mapped.size,
                                    baselineIds = baselineIds,
                                ),
                            )
                        }

                        is NetworkResult.Failure -> write(ChatHistoryUpdate.LoadFailed(result.error.message))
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
     * Persist a page and decide whether to publish it, in one place.
     *
     * Every history write used to spell this out itself: check the fence, call the store, check again, and
     * return silently if either check failed. Three copies meant three chances to get the predicate wrong —
     * and the silent `return` is what turned a stale fence into an empty room nobody could explain.
     *
     * The shape is deliberate: check → persist → check. The store's own `stillCurrent` guard runs inside the
     * write, so a page that loses ownership while it is queued is refused by the store rather than written
     * and then overwritten. [IngestOutcome] then says exactly what happened, because "dropped" and "written
     * but not published" are not the same fact and must not be retried as if they were.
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

    private fun isRefreshCurrent(
        fence: HistoryLoadFence,
        owner: Long,
    ): Boolean = activeRefreshOwner == owner && fence.isCurrent()

    /**
     * How many messages the session has, preferring a number the client already knows.
     *
     * The rail usually knows the count, so most calls cost nothing. When it does not, one precise
     * `getSession` is asked — not a session listing, whose `limit` the route caps at 100. When even that
     * fails, the transcript's own size is the honest fallback: it is what the user can actually see.
     */
    suspend fun serverMessageCount(
        sessionId: String,
        knownCount: Int?,
        transcriptSize: Int,
        isCurrent: () -> Boolean,
        fetchCount: suspend (String) -> Int?,
    ): Int? {
        if (!isCurrent()) return null
        if (knownCount != null) return knownCount.takeIf { isCurrent() }
        val fetched = fetchCount(sessionId)
        if (fetched != null) {
            if (!isCurrent()) return null
            write(ChatHistoryUpdate.MessageCountKnown(sessionId, fetched))
            return fetched.takeIf { isCurrent() }
        }
        return transcriptSize.takeIf { isCurrent() }
    }

    private fun isOlderCurrent(
        owner: Long,
        fence: HistoryLoadFence,
    ): Boolean = activeOlderOwner == owner && fence.isCurrent()

    private fun isSyncCurrent(
        owner: Long,
        fence: HistoryLoadFence,
    ): Boolean = activeSyncOwner == owner && fence.isCurrent()

    private fun release(owner: Long) {
        if (activeOlderOwner != owner) return
        activeOlderOwner = null
        olderJob = null
        write(ChatHistoryUpdate.OlderFinished)
    }
}
