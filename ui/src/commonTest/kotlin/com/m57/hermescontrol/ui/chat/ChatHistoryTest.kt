package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.model.SessionMessage
import com.m57.hermescontrol.data.model.SessionMessagePagination
import com.m57.hermescontrol.data.model.SessionMessagesResponse
import com.m57.hermescontrol.data.remote.NetworkError
import com.m57.hermescontrol.data.remote.NetworkResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The "load older" ordering rules, with no socket and no ViewModel.
 *
 * These are the cases that used to be impossible to test: the rules lived inside a coroutine launched from
 * a 72-line method that also captured fences and bumped tokens. Here every external fact is a lambda.
 */
class ChatHistoryTest {
    private fun fence(stillValid: Boolean = true) =
        HistoryLoadFence(
            sessionId = "s-1",
            transcriptRevision = 7,
            claim = TranscriptClaim(0, null, "s-1", null, null, 7),
            now = { ClaimNow(0, null, "s-1", null, null, 7, stillValid) },
        )

    private fun page(
        offset: Int,
        count: Int = 2,
    ) = SessionMessagesResponse(
        messages = (0 until count).map { SessionMessage(id = it, role = "user", content = "c$it") },
        pagination = SessionMessagePagination(offset = offset, returned = count),
    )

    /**
     * Two reads of one row: same text, different id — what a timestamped fingerprint produces.
     *
     * The timestamp is pinned: `ChatMessage.timestamp` defaults to `nowMillis()`, so two fixtures standing
     * for the same row would otherwise differ there and break the seam for the wrong reason.
     */
    private fun msg(
        id: String,
        content: String,
    ) = ChatMessage(id = id, role = MessageRole.USER, content = content, timestamp = 1_000L)

    private fun msg(id: String) = ChatMessage(id = id, role = MessageRole.USER, content = "c-$id", timestamp = 1_000L)

    @Test
    fun anOlderPagePersistsNoRepeatedRow() =
        runTest {
            var persistedRows: List<ChatMessage> = emptyList()
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, _, _, _ -> NetworkResult.Success(page(offset = 150)) },
                    // the page repeated the held row, under the id the second read gives it
                    mapMessages = { _, _, _, _ -> listOf(msg("f1"), msg("h9-again", "c-h9")) },
                    persist = { rows, _, _, _ ->
                        persistedRows = rows
                        true
                    },
                    captureFence = { fence() },
                    readMessages = { listOf(msg("h9")) },
                    write = { updates += it },
                )

            history.loadOlder(
                sessionId = "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 2,
                seamOverlap = 1,
            )
            advanceUntilIdle()

            // the store gets the page as it will be shown, the repeat joined onto the row already there
            assertEquals(listOf("f1", "h9-again"), persistedRows.map { it.id })
            // the transcript is told only what is new, so nothing is prepended twice
            val loaded = updates.filterIsInstance<ChatHistoryUpdate.OlderLoaded>().single()
            assertEquals(listOf("f1"), loaded.older.map { it.id })
        }

    @Test
    fun theSeamRowsAreNotCountedAsNewHistory() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val held = listOf(msg("h1"), msg("h2"))
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, _, _, _ -> NetworkResult.Success(page(offset = 150, count = 5)) },
                    mapMessages = {
                            _,
                            _,
                            _,
                            _,
                        ->
                        listOf(msg("n1"), msg("n2"), msg("n3"), msg("h1"), msg("h2"))
                    },
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    readMessages = { held },
                    write = { updates += it },
                )

            history.loadOlder(
                sessionId = "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 3,
                seamOverlap = 2,
            )
            advanceUntilIdle()

            val loaded = updates.filterIsInstance<ChatHistoryUpdate.OlderLoaded>().single()
            assertEquals(
                3,
                loaded.returned,
                "three new rows arrived; the two seam rows were already on screen",
            )
            assertEquals(3, loaded.limit, "the limit is the page, not the page plus the seam")
            assertEquals(listOf("n1", "n2", "n3"), loaded.older.map { it.id })
        }

    @Test
    fun aCompletedLoadWritesStartedThenLoadedThenFinished() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, _, _, _ -> NetworkResult.Success(page(offset = 150)) },
                    mapMessages = {
                            _,
                            _,
                            _,
                            _,
                        ->
                        listOf(ChatMessage(id = "x", role = MessageRole.USER, content = "x"))
                    },
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.loadOlder(
                sessionId = "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 150,
            )
            advanceUntilIdle()

            assertEquals(ChatHistoryUpdate.OlderStarted, updates.first())
            assertTrue(updates.last() == ChatHistoryUpdate.OlderFinished)
            val loaded = updates.filterIsInstance<ChatHistoryUpdate.OlderLoaded>().single()
            assertEquals(150, loaded.effectiveOffset)
            assertEquals(150, loaded.limit)
        }

    @Test
    fun aStaleFenceWritesNothing() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, _, _, _ -> NetworkResult.Success(page(offset = 150)) },
                    mapMessages = {
                            _,
                            _,
                            _,
                            _,
                        ->
                        listOf(ChatMessage(id = "x", role = MessageRole.USER, content = "x"))
                    },
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence(stillValid = false) },
                    write = { updates += it },
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 150,
            )
            advanceUntilIdle()

            assertTrue(
                updates.none { it is ChatHistoryUpdate.OlderLoaded },
                "a page whose fence no longer holds must not reach the transcript",
            )
        }

    @Test
    fun theOlderLoadThatLosesItsRaceWritesNothing() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val gate = CompletableDeferred<Unit>()
            var calls = 0
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, _, _, _ ->
                        calls += 1
                        if (calls == 1) gate.await()
                        NetworkResult.Success(page(offset = 150))
                    },
                    mapMessages = {
                            _,
                            _,
                            _,
                            _,
                        ->
                        listOf(ChatMessage(id = "x", role = MessageRole.USER, content = "x"))
                    },
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 150,
            )
            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 150,
            )
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            val loaded = updates.filterIsInstance<ChatHistoryUpdate.OlderLoaded>()
            assertEquals(1, loaded.size, "only the newest owner may write; the loser is dropped silently")
        }

    @Test
    fun aFailedFetchNeverWritesLoaded() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = {
                            _,
                            _,
                            _,
                            _,
                        ->
                        NetworkResult.Failure(NetworkError.Unknown("boom", RuntimeException("boom")))
                    },
                    mapMessages = { _, _, _, _ -> emptyList() },
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 150,
            )
            advanceUntilIdle()

            assertTrue(updates.none { it is ChatHistoryUpdate.OlderLoaded })
            assertTrue(updates.last() == ChatHistoryUpdate.OlderFinished, "the in-flight flag must still be released")
        }

    @Test
    fun aSessionWithNothingOlderNeverCallsTheGateway() =
        runTest {
            var fetches = 0
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, _, _, _ ->
                        fetches += 1
                        NetworkResult.Success(page(0))
                    },
                    mapMessages = { _, _, _, _ -> emptyList() },
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = {},
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = false,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 900,
                pageSize = 150,
            )
            advanceUntilIdle()

            assertEquals(0, fetches)
        }

    @Test
    fun absolutePagingAsksWithoutAnOrderAndLatestPagingAsksForLatest() =
        runTest {
            val orders = mutableListOf<String?>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, _, _, order ->
                        orders += order
                        NetworkResult.Success(page(0))
                    },
                    // Non-empty on purpose: an empty page would mark the session exhausted and the
                    // second read would never fire — this test pins the two request *shapes*.
                    mapMessages = { _, _, _, _ ->
                        listOf(
                            ChatMessage(id = "x", role = MessageRole.USER, content = "x"),
                        )
                    },
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = {},
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 150,
            )
            advanceUntilIdle()
            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = false,
                loadedOffset = 300,
                pageSize = 150,
            )
            advanceUntilIdle()

            assertEquals(listOf("latest", null), orders)
        }

    private fun history(
        updates: MutableList<ChatHistoryUpdate>,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
        scope: kotlinx.coroutines.CoroutineScope,
        fetches: () -> Int = { 0 },
        fetcher: suspend (String, Int, Int, String?) -> NetworkResult<SessionMessagesResponse> = { _, _, _, _ ->
            NetworkResult.Success(page(offset = 0))
        },
        fenceValid: Boolean = true,
    ) = ChatHistory(
        io = dispatcher,
        launch = { block -> scope.launch { block() } },
        fetchPage = { s, o, l, order -> fetcher(s, o, l, order) },
        mapMessages = { _, _, _, _ -> listOf(ChatMessage(id = "x", role = MessageRole.USER, content = "x")) },
        persist = { _, _, _, _ -> true },
        captureFence = { fence(stillValid = fenceValid) },
        write = { updates += it },
    )

    @Test
    fun aSyncWritesStartedThenMergedThenFinished() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history = history(updates, dispatcher, this)

            history.sync(
                sessionId = "s-1",
                isLoading = false,
                isLoadingOlder = false,
                isAgentTyping = false,
                isStreaming = false,
                latestPaging = true,
                serverIndexes = emptyList(),
                pageSize = 150,
            )
            advanceUntilIdle()

            assertEquals(ChatHistoryUpdate.SyncStarted, updates.first())
            assertEquals(1, updates.filterIsInstance<ChatHistoryUpdate.SyncMerged>().size)
            assertEquals(ChatHistoryUpdate.SyncFinished, updates.last())
        }

    @Test
    fun aSyncNeverRunsWhileStreamingOrTyping() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            var fetches = 0
            val history =
                history(
                    updates,
                    StandardTestDispatcher(testScheduler),
                    this,
                    fetcher = { _, _, _, _ ->
                        fetches += 1
                        NetworkResult.Success(page(0))
                    },
                )

            history.sync(
                "s-1",
                false,
                false,
                isAgentTyping = true,
                isStreaming = false,
                latestPaging = true,
                serverIndexes = emptyList(),
                pageSize = 150,
            )
            history.sync(
                "s-1",
                false,
                false,
                isAgentTyping = false,
                isStreaming = true,
                latestPaging = true,
                serverIndexes = emptyList(),
                pageSize = 150,
            )
            advanceUntilIdle()

            assertEquals(0, fetches, "a sync during typing or streaming would fight the transcript")
            assertTrue(updates.isEmpty())
        }

    @Test
    fun aStaleFenceStopsTheSyncFromMerging() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val history = history(updates, StandardTestDispatcher(testScheduler), this, fenceValid = false)

            history.sync(
                "s-1",
                false,
                false,
                false,
                false,
                true,
                serverIndexes = emptyList(),
                pageSize = 150,
            )
            advanceUntilIdle()

            assertTrue(updates.none { it is ChatHistoryUpdate.SyncMerged })
        }

    @Test
    fun anEmptyPageIsNotMerged() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = {
                            _,
                            _,
                            _,
                            _,
                        ->
                        NetworkResult.Success(SessionMessagesResponse(messages = emptyList()))
                    },
                    mapMessages = { _, _, _, _ -> emptyList() },
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.sync(
                "s-1",
                false,
                false,
                false,
                false,
                true,
                serverIndexes = emptyList(),
                pageSize = 150,
            )
            advanceUntilIdle()

            assertTrue(updates.none { it is ChatHistoryUpdate.SyncMerged }, "nothing new means nothing to write")
        }

    @Test
    fun aKnownCountIsUsedWithoutAskingTheGateway() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            var fetches = 0
            val history =
                history(
                    updates,
                    StandardTestDispatcher(testScheduler),
                    this,
                    fetcher = { _, _, _, _ ->
                        fetches += 1
                        NetworkResult.Success(page(0))
                    },
                )

            val count =
                history.serverMessageCount(
                    sessionId = "s-1",
                    knownCount = 420,
                    transcriptSize = 12,
                    isCurrent = { true },
                    fetchCount = {
                        fetches += 1
                        99
                    },
                )

            assertEquals(420, count)
            assertEquals(0, fetches, "the rail already knows the count; asking again is waste")
        }

    @Test
    fun aFetchedCountUpdatesTheRail() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val history = history(updates, StandardTestDispatcher(testScheduler), this)

            val count =
                history.serverMessageCount(
                    sessionId = "s-1",
                    knownCount = null,
                    transcriptSize = 12,
                    isCurrent = { true },
                    fetchCount = { 420 },
                )

            assertEquals(420, count)
            assertEquals(ChatHistoryUpdate.MessageCountKnown("s-1", 420), updates.single())
        }

    @Test
    fun anUnknownCountFallsBackToWhatTheUserCanSee() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val history = history(updates, StandardTestDispatcher(testScheduler), this)

            val count =
                history.serverMessageCount(
                    sessionId = "s-1",
                    knownCount = null,
                    transcriptSize = 12,
                    isCurrent = { true },
                    fetchCount = { null },
                )

            assertEquals(12, count)
            assertTrue(updates.isEmpty(), "a fallback is not new information, so nothing is written")
        }

    @Test
    fun aStaleOwnerGetsNoCountAtAll() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val history = history(updates, StandardTestDispatcher(testScheduler), this)

            val count =
                history.serverMessageCount(
                    sessionId = "s-1",
                    knownCount = 420,
                    transcriptSize = 12,
                    isCurrent = { false },
                    fetchCount = { 420 },
                )

            assertNull(count, "a count with no current load behind it would be used for the wrong page")
        }

    @Test
    fun aRefreshWritesStartedThenLoadedThenFinished() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val history = history(updates, StandardTestDispatcher(testScheduler), this)

            history.refresh(
                sessionId = "s-1",
                baselineIds = setOf("a"),
                pageSize = 150,
                awaitSessionOperations = {},
                countProvider = { 500 },
            )
            advanceUntilIdle()

            assertEquals(ChatHistoryUpdate.LoadStarted, updates.first())
            val loaded = updates.filterIsInstance<ChatHistoryUpdate.LoadSucceeded>().single()
            assertEquals("s-1", loaded.sessionId)
            assertEquals(setOf("a"), loaded.baselineIds)
            assertEquals(ChatHistoryUpdate.LoadFinished, updates.last())
        }

    @Test
    fun aGatewayWithLatestOrderingFetchesOnlyOnce() =
        runTest {
            val orders = mutableListOf<String?>()
            var countProviderCalls = 0
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                history(
                    updates,
                    dispatcher,
                    this,
                    fetcher = { _, _, _, order ->
                        orders += order
                        NetworkResult.Success(
                            SessionMessagesResponse(
                                messages = emptyList(),
                                pagination = SessionMessagePagination(offset = 0, order = "latest", returned = 0),
                            ),
                        )
                    },
                )

            history.refresh(
                sessionId = "s-1",
                baselineIds = emptySet(),
                pageSize = 150,
                awaitSessionOperations = {},
                countProvider = {
                    countProviderCalls += 1
                    500
                },
            )
            advanceUntilIdle()

            assertEquals(listOf<String?>("latest"), orders)
            assertEquals(0, countProviderCalls, "latest ordering means the count is never needed")
            assertTrue(updates.filterIsInstance<ChatHistoryUpdate.LoadSucceeded>().single().useLatestPaging)
        }

    @Test
    fun aGatewayWithoutLatestOrderingAsksForTheTailWindow() =
        runTest {
            val requests = mutableListOf<Pair<Int, String?>>()
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                history(
                    updates,
                    dispatcher,
                    this,
                    fetcher = { _, offset, _, order ->
                        requests += offset to order
                        NetworkResult.Success(
                            SessionMessagesResponse(
                                messages = listOf(SessionMessage(id = 1, role = "user", content = "x")),
                                // A gateway without latest support ignores the order and echoes none back.
                                pagination = SessionMessagePagination(offset = offset, order = null, returned = 1),
                            ),
                        )
                    },
                )

            history.refresh(
                sessionId = "s-1",
                baselineIds = emptySet(),
                pageSize = 150,
                awaitSessionOperations = {},
                countProvider = { 500 },
            )
            advanceUntilIdle()

            assertEquals(0 to "latest", requests.first(), "the probe always asks for latest first")
            assertEquals(350 to null, requests.last(), "then the real page is the window ending at the newest message")
            assertEquals(350, updates.filterIsInstance<ChatHistoryUpdate.LoadSucceeded>().single().offset)
        }

    @Test
    fun anUnknownCountAbortsTheRefreshWithoutAWrite() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                history(
                    updates,
                    dispatcher,
                    this,
                    fetcher = { _, _, _, _ ->
                        NetworkResult.Success(
                            SessionMessagesResponse(
                                messages = emptyList(),
                                pagination = SessionMessagePagination(offset = 0, order = null, returned = 0),
                            ),
                        )
                    },
                )

            history.refresh(
                sessionId = "s-1",
                baselineIds = emptySet(),
                pageSize = 150,
                awaitSessionOperations = {},
                countProvider = { null },
            )
            advanceUntilIdle()

            assertTrue(updates.none { it is ChatHistoryUpdate.LoadSucceeded })
            assertEquals(ChatHistoryUpdate.LoadFinished, updates.last())
        }

    @Test
    fun aFailedProbeReportsAFailure() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = {
                            _,
                            _,
                            _,
                            _,
                        ->
                        NetworkResult.Failure(NetworkError.Unknown("boom", RuntimeException("boom")))
                    },
                    mapMessages = { _, _, _, _ -> emptyList() },
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.refresh(
                sessionId = "s-1",
                baselineIds = emptySet(),
                pageSize = 150,
                awaitSessionOperations = {},
                countProvider = { 500 },
            )
            advanceUntilIdle()

            assertEquals("boom", updates.filterIsInstance<ChatHistoryUpdate.LoadFailed>().single().reason)
        }

    /**
     * A fence captured before the resume ack has no runtime id; the ack assigns one while the page is in
     * flight. That is the same conversation, so the page must land. This is 2c3f8608 as a regression test.
     */
    @Test
    fun aPageFetchedBeforeTheResumeAckStillLands() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            var persists = 0
            var committed: List<String> = emptyList()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, _, _, _ -> NetworkResult.Success(page(offset = 150)) },
                    mapMessages = { _, _, _, _ -> listOf(msg("n1"), msg("n2")) },
                    persist = { rows, _, _, _ ->
                        persists += 1
                        committed = rows.map { it.id }
                        true
                    },
                    // captured with runtime = null; the resume ack supplies one before the page returns
                    captureFence = {
                        dynamicFence(capturedRuntime = null) { "runtime-1" to true }
                    },
                    write = { updates += it },
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 2,
            )
            advanceUntilIdle()

            assertEquals(1, persists)
            assertEquals(listOf("n1", "n2"), committed)
            assertEquals(1, updates.filterIsInstance<ChatHistoryUpdate.OlderLoaded>().size)
        }

    /** A runtime rebound to a different id means the page describes a conversation that is gone. */
    @Test
    fun aPageFetchedBeforeARuntimeRebindIsDropped() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            var persists = 0
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, _, _, _ -> NetworkResult.Success(page(offset = 150)) },
                    mapMessages = { _, _, _, _ -> listOf(msg("n1")) },
                    persist = { _, _, _, _ ->
                        persists += 1
                        true
                    },
                    captureFence = {
                        dynamicFence(capturedRuntime = "runtime-1") { "runtime-2" to true }
                    },
                    write = { updates += it },
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 2,
            )
            advanceUntilIdle()

            assertEquals(0, persists, "a rebound runtime means nothing may be written")
            assertTrue(updates.none { it is ChatHistoryUpdate.OlderLoaded })
        }

    /** The store's refusal is silent today: no row, no event, and the in-flight flag is still released. */
    @Test
    fun aStoreThatRefusesThePagePublishesNothing() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            var persists = 0
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, _, _, _ -> NetworkResult.Success(page(offset = 150)) },
                    mapMessages = { _, _, _, _ -> listOf(msg("n1")) },
                    persist = { _, _, _, _ ->
                        persists += 1
                        false
                    },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 2,
            )
            advanceUntilIdle()

            assertEquals(1, persists, "the store is asked once")
            assertTrue(updates.none { it is ChatHistoryUpdate.OlderLoaded })
            assertTrue(updates.last() == ChatHistoryUpdate.OlderFinished)
        }

    /**
     * Ownership changes while the write is already queued. The store's own `stillCurrent` refuses, so nothing
     * is committed — the second load is the only one that may write.
     */
    @Test
    fun aPersistQueuedBehindANewerLoadCommitsNothing() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val gate = CompletableDeferred<Unit>()
            var committed: List<String> = emptyList()
            var commits = 0
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, _, _, _ -> NetworkResult.Success(page(offset = 150)) },
                    mapMessages = { _, _, _, _ -> listOf(msg("n1")) },
                    persist = { rows, _, _, stillCurrent ->
                        gate.await()
                        if (stillCurrent()) {
                            committed = rows.map { it.id }
                            commits += 1
                        }
                        stillCurrent()
                    },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 2,
            )
            advanceUntilIdle()
            // a second load takes ownership while the first is parked inside persist
            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                latestPaging = true,
                loadedOffset = 0,
                pageSize = 2,
            )
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertTrue(
                updates.filterIsInstance<ChatHistoryUpdate.OlderLoaded>().size == 1,
                "only the current owner publishes",
            )
            assertEquals(1, commits, "the store accepted exactly one of the two writes")
            assertEquals(listOf("n1"), committed)
        }

    /**
     * Refresh is the third path: it persists the mapped window and publishes the offset the plan chose, not the
     * offset it asked the gateway for. Pinned before the ingest corridor moves the persist call.
     */
    @Test
    fun aRefreshPersistsThePlannedWindow() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val persisted = mutableListOf<List<String>>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    fetchPage = { _, offset, _, _ ->
                        NetworkResult.Success(
                            SessionMessagesResponse(
                                messages = listOf(SessionMessage(id = 1, role = "user", content = "x")),
                                pagination = SessionMessagePagination(offset = offset, order = null, returned = 1),
                            ),
                        )
                    },
                    mapMessages = { _, _, _, _ -> listOf(msg("r1"), msg("r2")) },
                    persist = { rows, _, _, _ ->
                        persisted += rows.map { it.id }
                        true
                    },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.refresh(
                sessionId = "s-1",
                baselineIds = emptySet(),
                pageSize = 150,
                awaitSessionOperations = {},
                countProvider = { 500 },
            )
            advanceUntilIdle()

            assertEquals(listOf(listOf("r1", "r2")), persisted)
            val loaded = updates.filterIsInstance<ChatHistoryUpdate.LoadSucceeded>().single()
            assertEquals(350, loaded.offset, "the window ends at the newest message")
            assertFalse(
                loaded.useLatestPaging,
                "the gateway echoed no order, so the plan must not claim latest paging",
            )
        }

    /** A fence whose captured runtime differs from the live one, for the resume-ack cases. */
    private fun dynamicFence(
        capturedRuntime: String?,
        live: () -> Pair<String?, Boolean>,
    ) = HistoryLoadFence(
        sessionId = "s-1",
        transcriptRevision = 7,
        claim = TranscriptClaim(0, null, "s-1", null, capturedRuntime, 7),
        now = {
            val (runtime, valid) = live()
            ClaimNow(0, null, "s-1", null, runtime, 7, valid)
        },
    )
}
