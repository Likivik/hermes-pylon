package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.model.SessionMessagesResponse
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.safeApiCall
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** One REST page, mapped to the transcript and annotated with the reader's own edges. */
internal data class HistoryPage(
    val rows: List<ChatMessage>,
    val offset: Int,
    val returned: Int,
    val total: Int?,
    val useLatestPaging: Boolean,
    val hasOlder: Boolean,
)

internal sealed interface HistoryRead {
    data class Loaded(val page: HistoryPage) : HistoryRead

    data class Failed(val reason: String) : HistoryRead

    /** No honest page exists (nothing older, no anchor key, or a gateway without ordering or count). */
    data object Aborted : HistoryRead

    /** The page's edge does not meet the log's edge (a gap): the caller re-anchors with a fresh read. */
    data object Drift : HistoryRead
}

/**
 * The single REST history reader (D2).
 *
 * Every REST read goes through here: first window, older pages, catch-up, complete history and the
 * session's message count. The API is key-addressed — `newestWindow`, `older` (rows before the current
 * oldest key), `after` (rows newer than a key), `count` — while the offset/`order=latest` translation
 * stays private inside this class. It keeps the loaded edges ([Cursor.oldestKey]/[Cursor.newestKey]) and
 * `hasOlder` per session; nothing outside calls the HTTP messages route for history.
 */
internal interface HistoryReader {
    suspend fun newestWindow(
        sessionId: String,
        limit: Int,
    ): HistoryRead

    suspend fun older(
        sessionId: String,
        limit: Int,
    ): HistoryRead

    suspend fun after(
        sessionId: String,
        key: String,
        limit: Int,
    ): HistoryRead

    suspend fun count(sessionId: String): Int?

    /**
     * Every row of the session, oldest-first; used by undo's reconciliation, which must see it all.
     *
     * [stillCurrent] is asked before every page: an undo fence that died mid-walk stops the walk instead
     * of paginating a transcript that no longer belongs to the screen.
     */
    suspend fun completeHistory(
        sessionId: String,
        pageSize: Int,
        stillCurrent: () -> Boolean = { true },
    ): List<ChatMessage>?

    fun forget(sessionId: String)
}

internal class RestHistoryReader(
    private val api: ChatGateway,
    private val io: CoroutineDispatcher,
    private val existingMessages: () -> List<ChatMessage>,
    private val nowMillis: () -> Long,
) : HistoryReader {
    private data class Cursor(
        val useLatestPaging: Boolean = false,
        val oldestKey: String? = null,
        val newestKey: String? = null,
        /** Rows loaded from the newest end; the next `latest` offset. */
        val loadedSpan: Int = 0,
        /** Server offset of the oldest loaded row in absolute mode. */
        val windowStartOffset: Int = 0,
        val hasOlder: Boolean = false,
    )

    private val cursors = mutableMapOf<String, Cursor>()

    override suspend fun newestWindow(
        sessionId: String,
        limit: Int,
    ): HistoryRead {
        val probe = fetchPage(sessionId, offset = 0, limit = limit, order = "latest")
        if (probe is NetworkResult.Failure) return HistoryRead.Failed(probe.error.message)
        val probeData = (probe as NetworkResult.Success).data
        val useLatest = probeData.pagination?.order == "latest"
        var data = probeData
        var offset = 0
        var total = probeData.pagination?.total
        if (!useLatest) {
            val count = total ?: count(sessionId) ?: return HistoryRead.Aborted
            total = count
            offset = (count - limit).coerceAtLeast(0)
            if (offset > 0) {
                val result = fetchPage(sessionId, offset, limit, order = null)
                if (result is NetworkResult.Failure) return HistoryRead.Failed(result.error.message)
                data = (result as NetworkResult.Success).data
                offset = data.pagination?.offset ?: offset
            }
        }
        val mapped = map(sessionId, data.messages.orEmpty(), offset, useLatest)
        val returned = data.pagination?.returned ?: mapped.size
        val hasOlder =
            mapped.isNotEmpty() &&
                if (useLatest) {
                    deriveHasOlderMessages(knownCount = total, returned = returned, pageSize = limit)
                } else {
                    offset > 0
                }
        cursors[sessionId] =
            Cursor(
                useLatestPaging = useLatest,
                oldestKey = mapped.firstOrNull()?.key,
                newestKey = mapped.lastOrNull()?.key,
                loadedSpan = returned,
                windowStartOffset = offset,
                hasOlder = hasOlder,
            )
        return HistoryRead.Loaded(
            HistoryPage(
                rows = mapped,
                offset = offset,
                returned = returned,
                total = total,
                useLatestPaging = useLatest,
                hasOlder = hasOlder,
            ),
        )
    }

    override suspend fun older(
        sessionId: String,
        limit: Int,
    ): HistoryRead {
        val cursor = cursors[sessionId] ?: return HistoryRead.Aborted
        val request =
            planOlderPage(
                hasOlderMessages = cursor.hasOlder,
                isLoadingOlder = false,
                oldestKey = cursor.oldestKey,
                useLatestPaging = cursor.useLatestPaging,
                loadedSpan = cursor.loadedSpan,
                windowStartOffset = cursor.windowStartOffset,
                pageSize = limit,
            ) ?: return HistoryRead.Aborted
        val result =
            fetchPage(
                sessionId = sessionId,
                offset = request.offset,
                limit = request.limit,
                order = if (request.useLatestPaging) "latest" else null,
            )
        if (result is NetworkResult.Failure) return HistoryRead.Failed(result.error.message)
        val data = (result as NetworkResult.Success).data
        val echoed = data.pagination?.offset
        // The edge must meet the log's edge. A server that answered a different offset (or an ignored
        // order) leaves a gap no offset repair can close, so the caller re-anchors with a fresh read.
        if (echoed != null && echoed != request.offset) return HistoryRead.Drift
        if (!request.useLatestPaging && data.pagination?.order == "latest") return HistoryRead.Drift

        val mapped = map(sessionId, data.messages.orEmpty(), request.offset, request.useLatestPaging)
        val returned = data.pagination?.returned ?: mapped.size
        val total = data.pagination?.total
        val loadedSpan = cursor.loadedSpan + returned
        val next =
            if (returned <= 0 || mapped.isEmpty()) {
                cursor.copy(hasOlder = false)
            } else {
                val hasOlder =
                    if (request.useLatestPaging) {
                        returned >= limit || (total != null && total > loadedSpan)
                    } else {
                        request.offset > 0
                    }
                cursor.copy(
                    oldestKey = mapped.first().key,
                    loadedSpan = loadedSpan,
                    windowStartOffset = request.offset,
                    hasOlder = hasOlder,
                )
            }
        cursors[sessionId] = next
        return HistoryRead.Loaded(
            HistoryPage(
                rows = mapped,
                offset = request.offset,
                returned = returned,
                total = total,
                useLatestPaging = request.useLatestPaging,
                hasOlder = next.hasOlder,
            ),
        )
    }

    override suspend fun after(
        sessionId: String,
        key: String,
        limit: Int,
    ): HistoryRead {
        val result = fetchPage(sessionId, offset = 0, limit = limit, order = "latest")
        if (result is NetworkResult.Failure) return HistoryRead.Failed(result.error.message)
        val data = (result as NetworkResult.Success).data
        val useLatest = data.pagination?.order == "latest"
        if (!useLatest && data.pagination?.order != null) return HistoryRead.Drift
        val mapped = map(sessionId, data.messages.orEmpty(), 0, useLatest)
        if (mapped.isEmpty()) {
            return HistoryRead.Loaded(
                HistoryPage(
                    rows = emptyList(),
                    offset = 0,
                    returned = 0,
                    total = data.pagination?.total,
                    useLatestPaging = useLatest,
                    hasOlder = cursors[sessionId]?.hasOlder ?: false,
                ),
            )
        }
        val anchorIndex = mapped.indexOfFirst { it.key == key }
        val returned = data.pagination?.returned ?: mapped.size
        if (anchorIndex < 0 && cursors[sessionId]?.newestKey != null && returned >= limit) {
            // A full catch-up window that no longer contains the anchor means more rows arrived than one
            // window holds: the edge no longer meets the log, so re-anchor instead of appending a page
            // with a hole. A partial window is the whole recent history, so its rows are simply new.
            return HistoryRead.Drift
        }
        val fresh = if (anchorIndex >= 0) mapped.drop(anchorIndex + 1) else mapped
        val cursor = cursors[sessionId] ?: Cursor(useLatestPaging = useLatest)
        cursors[sessionId] =
            cursor.copy(
                useLatestPaging = useLatest,
                oldestKey = cursor.oldestKey ?: mapped.firstOrNull()?.key,
                newestKey = mapped.lastOrNull()?.key ?: cursor.newestKey,
                loadedSpan = cursor.loadedSpan + fresh.size,
            )
        return HistoryRead.Loaded(
            HistoryPage(
                rows = fresh,
                offset = 0,
                returned = returned,
                total = data.pagination?.total,
                useLatestPaging = useLatest,
                hasOlder = cursor.hasOlder,
            ),
        )
    }

    override suspend fun completeHistory(
        sessionId: String,
        pageSize: Int,
        stillCurrent: () -> Boolean,
    ): List<ChatMessage>? {
        val pages = mutableListOf<List<ChatMessage>>()
        var offset = 0
        while (true) {
            if (!stillCurrent()) return null
            val result = fetchPage(sessionId, offset, pageSize, order = "latest")
            if (result !is NetworkResult.Success) return null
            val pagination = result.data.pagination
            val effectiveOffset = pagination?.offset ?: offset
            pages += map(sessionId, result.data.messages.orEmpty(), effectiveOffset, useLatestPaging = true)
            val returned = pagination?.returned ?: result.data.messages.size
            val total = pagination?.total
            if (returned <= 0 ||
                (total != null && effectiveOffset + returned >= total) ||
                (total == null && returned < pageSize)
            ) {
                break
            }
            val next = effectiveOffset + returned
            // A gateway that ignores the offset we asked for (echoing the same page) would otherwise
            // spin until the heap is gone. No page has appeared twice, so stop with what we hold.
            if (next <= offset) return null
            offset = next
        }
        return pages.asReversed().flatten().distinctBy { it.key }
    }

    override suspend fun count(sessionId: String): Int? =
        withContext(io) {
            val result = safeApiCall(operation = "load session") { api.hermesApi.getSession(sessionId) }
            (result as? NetworkResult.Success)?.data?.message_count
        }

    override fun forget(sessionId: String) {
        cursors.remove(sessionId)
    }

    private suspend fun fetchPage(
        sessionId: String,
        offset: Int,
        limit: Int,
        order: String?,
    ): NetworkResult<SessionMessagesResponse> =
        withContext(io) {
            safeApiCall(operation = "load session messages") {
                api.hermesApi.getSessionMessages(
                    sessionId = sessionId,
                    limit = limit,
                    offset = offset,
                    // Compacted messages are part of the visible history; excluding them made the
                    // transcript shorter than the gateway's own count.
                    includeCompacted = true,
                    order = order,
                )
            }
        }

    private fun map(
        sessionId: String,
        raw: List<com.m57.hermescontrol.data.model.SessionMessage>,
        offset: Int,
        useLatestPaging: Boolean,
    ): List<ChatMessage> =
        ServerMessageMapper.map(
            sessionId = sessionId,
            messages = raw,
            existingMessages = existingMessages(),
            offset = offset,
            useLatestPaging = useLatestPaging,
            nowMillis = nowMillis(),
        )
}
