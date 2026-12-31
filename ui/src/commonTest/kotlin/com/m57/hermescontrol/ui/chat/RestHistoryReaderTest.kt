package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.model.ModelInfoResponse
import com.m57.hermescontrol.data.model.ModelOptionsResponse
import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionListResponse
import com.m57.hermescontrol.data.model.SessionMessage
import com.m57.hermescontrol.data.model.SessionMessagePagination
import com.m57.hermescontrol.data.model.SessionMessagesResponse
import com.m57.hermescontrol.data.model.SessionMutationSnapshot
import com.m57.hermescontrol.data.model.SessionRenameRequest
import com.m57.hermescontrol.data.remote.ChatApi
import com.m57.hermescontrol.data.remote.GatewayResponse
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The single REST paged reader (D2), driven through a fake gateway.
 *
 * The reader is key-addressed at its API — `newestWindow(limit)`, `older(limit)`, `after(key, limit)`,
 * `count()` — while the `order=latest&offset=` translation stays private. These cases pin the translation,
 * the per-session edge cursors, `hasOlder`, and the seam rule: a page whose edge does not match the log's
 * edge is reported as [HistoryRead.Drift] so the caller re-anchors instead of repairing offsets.
 */
class RestHistoryReaderTest {
    private class RecordingApi(
        private val onMessages: suspend (String, Int, Int, String?) -> GatewayResponse<SessionMessagesResponse>,
        private val onSession: suspend (String) -> GatewayResponse<SessionInfo>,
    ) : ChatApi {
        val messageRequests = mutableListOf<MessageRequest>()
        val sessionRequests = mutableListOf<String>()

        data class MessageRequest(
            val sessionId: String,
            val limit: Int?,
            val offset: Int,
            val includeCompacted: Boolean?,
            val order: String?,
        )

        override suspend fun getSessions(
            limit: Int,
            offset: Int,
            order: String,
            source: String?,
            sources: String?,
            excludeSources: String?,
            profile: String?,
            archived: String?,
            minMessages: Int?,
            cwdPrefix: String?,
        ): GatewayResponse<SessionListResponse> = GatewayResponse.error(404)

        override suspend fun getSession(sessionId: String): GatewayResponse<SessionInfo> {
            sessionRequests += sessionId
            return onSession(sessionId)
        }

        override suspend fun getSessionMutationSnapshot(
            sessionId: String,
            profile: String?,
        ): GatewayResponse<SessionMutationSnapshot> = GatewayResponse.error(404)

        override suspend fun renameSession(
            sessionId: String,
            body: SessionRenameRequest,
        ): GatewayResponse<Unit> = GatewayResponse.error(404)

        override suspend fun getSessionMessages(
            sessionId: String,
            limit: Int?,
            offset: Int,
            includeCompacted: Boolean?,
            order: String?,
        ): GatewayResponse<SessionMessagesResponse> {
            messageRequests += MessageRequest(sessionId, limit, offset, includeCompacted, order)
            return onMessages(sessionId, limit ?: 0, offset, order)
        }

        override suspend fun getModelInfo(): GatewayResponse<ModelInfoResponse> = GatewayResponse.error(404)

        override suspend fun getModelOptions(
            refresh: Boolean,
            includeUnconfigured: Boolean,
        ): GatewayResponse<ModelOptionsResponse> = GatewayResponse.error(404)
    }

    private class FakeGateway(
        private val api: ChatApi,
    ) : ChatGateway {
        override val hermesApi: ChatApi get() = api

        override val selectedProfileId: String? = null

        override suspend fun currentProfileName(): String? = null

        override suspend fun loginWithPassword(
            jsonBody: String,
            timeoutMillis: Long,
        ): Int = 404

        override fun setSelectedProfile(profile: String?) = Unit

        override fun clearSelectedProfile() = Unit
    }

    private val sessionId = "s-1"

    private fun row(
        n: Int,
        uid: String = "mu-$n",
    ) = SessionMessage(id = n, role = "user", content = "m$n", messageUid = uid)

    private fun serverRows(count: Int): List<SessionMessage> = (1..count).map { row(it) }

    /**
     * A gateway over an oldest-first store of [rows].
     *
     * With `order = "latest"` the offset counts back from the newest end and each page is still returned
     * oldest-first, which is how the real gateway pages. Without `order`, offsets count from the oldest row.
     */
    private fun gateway(
        rows: List<SessionMessage>,
        supportsLatest: Boolean = true,
        messageCount: Int? = rows.size,
        echoOrder: String? = if (supportsLatest) "latest" else null,
        echoOffset: ((Int) -> Int)? = null,
        reportTotal: Boolean = true,
    ): RecordingApi {
        val api =
            RecordingApi(
                onMessages = { _, limit, offset, order ->
                    val page =
                        if (order == "latest" && supportsLatest) {
                            val start = (rows.size - offset - limit).coerceAtLeast(0)
                            rows.drop(start).take(limit)
                        } else {
                            rows.drop(offset).take(limit)
                        }
                    GatewayResponse.success(
                        SessionMessagesResponse(
                            messages = page,
                            pagination =
                                SessionMessagePagination(
                                    limit = limit,
                                    offset = echoOffset?.invoke(offset) ?: offset,
                                    order = if (order == "latest") echoOrder else null,
                                    returned = page.size,
                                    total = if (reportTotal) rows.size else null,
                                ),
                        ),
                    )
                },
                onSession = { id ->
                    if (messageCount == null) {
                        GatewayResponse.error(500, "no count")
                    } else {
                        GatewayResponse.success(SessionInfo(id = id, message_count = messageCount))
                    }
                },
            )
        return api
    }

    private fun reader(
        api: ChatApi,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
        existing: () -> List<ChatMessage> = { emptyList() },
    ) = RestHistoryReader(
        api = FakeGateway(api),
        io = dispatcher,
        existingMessages = existing,
        nowMillis = { 1_000L },
    )

    // ── newestWindow ────────────────────────────────────────────────────────

    @Test
    fun newestWindowOnALatestGatewayAsksOnceAndRecordsBothEdges() =
        runTest {
            val api = gateway(serverRows(176))
            val reader = reader(api, StandardTestDispatcher(testScheduler))

            val read = reader.newestWindow(sessionId, limit = 150)

            val page = (read as HistoryRead.Loaded).page
            assertEquals(listOf(0 to "latest"), api.messageRequests.map { it.offset to it.order })
            assertEquals(150, page.rows.size)
            assertEquals("mu-27", page.rows.first().key, "the oldest row of the newest window is the older edge")
            assertEquals("mu-176", page.rows.last().key)
            assertEquals(0, page.offset)
            assertTrue(page.useLatestPaging)
            assertTrue(page.hasOlder, "176 on the server, 150 in the window — older rows exist")
            assertEquals(0, api.sessionRequests.size, "latest ordering never needs the count")
        }

    @Test
    fun newestWindowOnAWindowedGatewayUsesTheCountToFindTheTailWindow() =
        runTest {
            val api = gateway(serverRows(500), supportsLatest = false, reportTotal = false)
            val reader = reader(api, StandardTestDispatcher(testScheduler))

            val read = reader.newestWindow(sessionId, limit = 150)

            val page = (read as HistoryRead.Loaded).page
            assertEquals(listOf(0 to "latest", 350 to null), api.messageRequests.map { it.offset to it.order })
            assertEquals(listOf(sessionId), api.sessionRequests)
            assertEquals(350, page.offset)
            assertFalse(page.useLatestPaging)
            assertEquals(150, page.rows.size)
            assertTrue(page.hasOlder, "offset 350 in windowed mode has an older side")
        }

    @Test
    fun aShortWindowedSessionAsksFromZeroRatherThanBelowIt() =
        runTest {
            val api = gateway(serverRows(80), supportsLatest = false, reportTotal = false)
            val reader = reader(api, StandardTestDispatcher(testScheduler))

            val read = reader.newestWindow(sessionId, limit = 150)

            val page = (read as HistoryRead.Loaded).page
            assertEquals(listOf(0 to "latest"), api.messageRequests.map { it.offset to it.order })
            assertEquals(0, page.offset)
            assertFalse(page.hasOlder, "the whole session fits: nothing older")
        }

    @Test
    fun aGatewayWithNeitherOrderingNorACountAborts() =
        runTest {
            val api = gateway(serverRows(500), supportsLatest = false, messageCount = null, reportTotal = false)
            val reader = reader(api, StandardTestDispatcher(testScheduler))

            val read = reader.newestWindow(sessionId, limit = 150)

            assertEquals(HistoryRead.Aborted, read, "no ordering and no count: there is no honest window to ask")
        }

    @Test
    fun aFailedProbeIsReportedNotInvented() =
        runTest {
            val api =
                RecordingApi(
                    onMessages = { _, _, _, _ -> GatewayResponse.error(500, "boom") },
                    onSession = { GatewayResponse.error(500, "boom") },
                )
            val reader = reader(api, StandardTestDispatcher(testScheduler))

            val read = reader.newestWindow(sessionId, limit = 150)

            assertTrue(read is HistoryRead.Failed)
        }

    // ── older ───────────────────────────────────────────────────────────────

    @Test
    fun olderOnALatestGatewayStepsForwardByTheLoadedSpan() =
        runTest {
            val api = gateway(serverRows(400))
            val reader = reader(api, StandardTestDispatcher(testScheduler))
            assertTrue(reader.newestWindow(sessionId, limit = 150) is HistoryRead.Loaded)
            api.messageRequests.clear()

            val first = (reader.older(sessionId, limit = 150) as HistoryRead.Loaded).page
            val second = (reader.older(sessionId, limit = 150) as HistoryRead.Loaded).page

            assertEquals(listOf(150 to "latest", 300 to "latest"), api.messageRequests.map { it.offset to it.order })
            assertEquals(150, first.offset)
            assertEquals("mu-101", first.rows.first().key)
            assertEquals("mu-250", first.rows.last().key)
            assertEquals(150, first.rows.size)
            assertTrue(first.hasOlder)
            assertEquals(300, second.offset)
            assertEquals("mu-1", second.rows.first().key)
        }

    @Test
    fun olderAtTheTopReportsNothingOlder() =
        runTest {
            // A gateway that answers the last older read with a short page: the reader knows the top.
            val rows = serverRows(200)
            val api =
                RecordingApi(
                    onMessages = { _, limit, offset, order ->
                        val page =
                            if (offset == 0) {
                                rows.drop(50).take(limit)
                            } else {
                                rows.drop(0).take(40)
                            }
                        GatewayResponse.success(
                            SessionMessagesResponse(
                                messages = page,
                                pagination =
                                    SessionMessagePagination(
                                        limit = limit,
                                        offset = offset,
                                        order = if (order == "latest") "latest" else null,
                                        returned = page.size,
                                    ),
                            ),
                        )
                    },
                    onSession = { id -> GatewayResponse.success(SessionInfo(id = id, message_count = rows.size)) },
                )
            val reader = reader(api, StandardTestDispatcher(testScheduler))
            assertTrue(reader.newestWindow(sessionId, limit = 150) is HistoryRead.Loaded)

            val page = (reader.older(sessionId, limit = 150) as HistoryRead.Loaded).page

            assertEquals(40, page.rows.size)
            assertFalse(page.hasOlder, "a short page with no total is the top")
            val before = api.messageRequests.size
            assertEquals(HistoryRead.Aborted, reader.older(sessionId, limit = 150))
            assertEquals(before, api.messageRequests.size, "nothing older is not asked again")
        }

    @Test
    fun olderOnAWindowedGatewayStepsBackwardsByOnePage() =
        runTest {
            val api = gateway(serverRows(500), supportsLatest = false, reportTotal = false)
            val reader = reader(api, StandardTestDispatcher(testScheduler))
            assertTrue(reader.newestWindow(sessionId, limit = 150) is HistoryRead.Loaded)
            api.messageRequests.clear()

            val page = (reader.older(sessionId, limit = 150) as HistoryRead.Loaded).page

            assertEquals(listOf(200 to null), api.messageRequests.map { it.offset to it.order })
            assertEquals(200, page.offset)
            assertEquals("mu-201", page.rows.first().key)
            assertTrue(page.hasOlder, "offset 200 still has older rows")
        }

    @Test
    fun olderWithNoCursorAbortsWithoutCallingTheGateway() =
        runTest {
            val api = gateway(serverRows(400))
            val reader = reader(api, StandardTestDispatcher(testScheduler))

            val read = reader.older(sessionId, limit = 150)

            assertEquals(HistoryRead.Aborted, read)
            assertEquals(0, api.messageRequests.size)
        }

    @Test
    fun olderIsNotRequestedOnceTheReaderKnowsThereIsNothingOlder() =
        runTest {
            val api = gateway(serverRows(80))
            val reader = reader(api, StandardTestDispatcher(testScheduler))
            assertTrue(reader.newestWindow(sessionId, limit = 150) is HistoryRead.Loaded)
            api.messageRequests.clear()

            assertEquals(HistoryRead.Aborted, reader.older(sessionId, limit = 150))
            assertEquals(0, api.messageRequests.size)
        }

    @Test
    fun aSeamGapFromAMovedEchoedOffsetIsReportedAsDrift() =
        runTest {
            // The server answers the older request at a different offset than asked: the edge does not
            // meet the log's edge, so the read is discarded for a re-anchor.
            val api = gateway(serverRows(400), echoOffset = { offset -> if (offset == 150) 100 else offset })
            val reader = reader(api, StandardTestDispatcher(testScheduler))
            assertTrue(reader.newestWindow(sessionId, limit = 150) is HistoryRead.Loaded)

            val read = reader.older(sessionId, limit = 150)

            assertEquals(HistoryRead.Drift, read)
        }

    @Test
    fun aWindowedOlderPageAnsweredWithLatestOrderIsReportedAsDrift() =
        runTest {
            val rows = serverRows(500)
            val api =
                RecordingApi(
                    onMessages = { _, limit, offset, order ->
                        val page =
                            if (order == "latest") {
                                val start = (rows.size - offset - limit).coerceAtLeast(0)
                                rows.drop(start).take(limit)
                            } else {
                                rows.drop(offset).take(limit)
                            }
                        GatewayResponse.success(
                            SessionMessagesResponse(
                                messages = page,
                                pagination =
                                    SessionMessagePagination(
                                        limit = limit,
                                        offset = offset,
                                        // Windowed probe answers no order; the older read lies and claims latest.
                                        order = if (order == "latest" && offset == 0) null else "latest",
                                        returned = page.size,
                                        total = rows.size,
                                    ),
                            ),
                        )
                    },
                    onSession = { id -> GatewayResponse.success(SessionInfo(id = id, message_count = rows.size)) },
                )
            val reader = reader(api, StandardTestDispatcher(testScheduler))
            assertTrue(reader.newestWindow(sessionId, limit = 150) is HistoryRead.Loaded)

            val read = reader.older(sessionId, limit = 150)

            assertEquals(HistoryRead.Drift, read)
        }

    // ── after (catch-up) ────────────────────────────────────────────────────

    @Test
    fun afterReturnsOnlyRowsNewerThanTheAnchorKey() =
        runTest {
            val api = gateway(serverRows(8))
            val reader = reader(api, StandardTestDispatcher(testScheduler))
            val newest = (reader.newestWindow(sessionId, limit = 5) as HistoryRead.Loaded).page
            assertEquals(listOf("mu-4", "mu-5", "mu-6", "mu-7", "mu-8"), newest.rows.map { it.key })
            api.messageRequests.clear()

            val read = reader.after(sessionId, key = "mu-6", limit = 150)

            val page = (read as HistoryRead.Loaded).page
            assertEquals(listOf(0 to "latest"), api.messageRequests.map { it.offset to it.order })
            assertEquals(
                listOf("mu-7", "mu-8"),
                page.rows.map { it.key },
                "rows up to and including the anchor are already held",
            )
        }

    @Test
    fun afterWithTheNewestKeyAsAnchorReturnsNothing() =
        runTest {
            val api = gateway(serverRows(8))
            val reader = reader(api, StandardTestDispatcher(testScheduler))
            assertTrue(reader.newestWindow(sessionId, limit = 5) is HistoryRead.Loaded)

            val read = reader.after(sessionId, key = "mu-8", limit = 150)

            val page = (read as HistoryRead.Loaded).page
            assertTrue(page.rows.isEmpty())
        }

    @Test
    fun afterOnAnEmptySessionReturnsAnEmptyPage() =
        runTest {
            val api = gateway(emptyList(), messageCount = 0)
            val reader = reader(api, StandardTestDispatcher(testScheduler))
            val newest = (reader.newestWindow(sessionId, limit = 150) as HistoryRead.Loaded).page
            assertTrue(newest.rows.isEmpty())

            val read = reader.after(sessionId, key = "mu-0", limit = 150)

            val page = (read as HistoryRead.Loaded).page
            assertTrue(page.rows.isEmpty())
        }

    @Test
    fun anAnchorMissingFromTheCatchUpWindowIsDriftWhenAnEdgeWasKnown() =
        runTest {
            val rows = serverRows(8)
            val api = gateway(rows)
            val reader = reader(api, StandardTestDispatcher(testScheduler))
            assertTrue(reader.newestWindow(sessionId, limit = 5) is HistoryRead.Loaded)

            // More rows arrived than one window holds: the anchor is no longer in the window at all.
            val read = reader.after(sessionId, key = "mu-1", limit = 3)

            assertEquals(HistoryRead.Drift, read, "a catch-up whose edge misses the log re-anchors instead")
        }

    @Test
    fun afterWithNoKnownEdgeAcceptsTheWholePage() =
        runTest {
            val api = gateway(serverRows(8))
            val reader = reader(api, StandardTestDispatcher(testScheduler))

            val read = reader.after(sessionId, key = "mu-not-seen", limit = 150)

            val page = (read as HistoryRead.Loaded).page
            assertEquals(8, page.rows.size, "no cursor existed, so there is no edge to miss")
        }

    // ── count / forget / completeHistory ────────────────────────────────────

    @Test
    fun countReadsTheSessionMessageCount() =
        runTest {
            val api = gateway(serverRows(10), messageCount = 176)
            val reader = reader(api, StandardTestDispatcher(testScheduler))

            assertEquals(176, reader.count(sessionId))

            val failing =
                RecordingApi(
                    onMessages = { _, _, _, _ -> GatewayResponse.error(500, "boom") },
                    onSession = { GatewayResponse.error(500, "boom") },
                )
            assertNull(reader(failing, StandardTestDispatcher(testScheduler)).count(sessionId))
        }

    @Test
    fun completeHistoryWalksEveryPageAndReturnsItOldestFirst() =
        runTest {
            val api = gateway(serverRows(5))
            val reader = reader(api, StandardTestDispatcher(testScheduler))

            val all = reader.completeHistory(sessionId, pageSize = 2)

            assertEquals(listOf("mu-1", "mu-2", "mu-3", "mu-4", "mu-5"), all?.map { it.key })
            assertEquals(
                listOf(0 to "latest", 2 to "latest", 4 to "latest"),
                api.messageRequests.map { it.offset to it.order },
            )
        }

    @Test
    fun forgetDropsTheSessionsCursors() =
        runTest {
            val api = gateway(serverRows(400))
            val reader = reader(api, StandardTestDispatcher(testScheduler))
            assertTrue(reader.newestWindow(sessionId, limit = 150) is HistoryRead.Loaded)

            reader.forget(sessionId)

            assertEquals(HistoryRead.Aborted, reader.older(sessionId, limit = 150))
        }
}
