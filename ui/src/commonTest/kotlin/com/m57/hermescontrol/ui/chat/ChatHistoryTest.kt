package com.m57.hermescontrol.ui.chat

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
 * The fenced async executor for history reads, with no socket and no ViewModel.
 *
 * The REST reading itself (key-addressed cursors, offsets, `hasOlder`) belongs to [RestHistoryReader]
 * and is covered by `RestHistoryReaderTest`. What is pinned here is what `ChatHistory` still owns: the
 * fences, owner tokens and jobs that make a late answer inert, the persist-before-publish corridor, the
 * exhausted-top latch and the drift re-anchor.
 */
class ChatHistoryTest {
    private fun fence(stillValid: Boolean = true) =
        HistoryLoadFence(
            sessionId = "s-1",
            transcriptRevision = 7,
            claim = TranscriptClaim(0, null, "s-1", null, null, 7),
            now = { ClaimNow(0, null, "s-1", null, null, 7, stillValid) },
        )

    private fun msg(
        id: String,
        content: String = "c-$id",
        key: String = id,
    ) = ChatMessage(id = id, key = key, role = MessageRole.USER, content = content, timestamp = 1_000L)

    private fun page(
        rows: List<ChatMessage>,
        offset: Int = 0,
        returned: Int = rows.size,
        useLatest: Boolean = true,
        hasOlder: Boolean = rows.isNotEmpty(),
        total: Int? = null,
    ) = HistoryRead.Loaded(
        HistoryPage(
            rows = rows,
            offset = offset,
            returned = returned,
            total = total,
            useLatestPaging = useLatest,
            hasOlder = hasOlder,
        ),
    )

    /** A [HistoryReader] whose every answer is a lambda, plus call counters for the assertions. */
    private class FakeReader(
        private val onNewest: suspend (String, Int) -> HistoryRead = { _, _ -> HistoryRead.Aborted },
        private val onOlder: suspend (String, Int) -> HistoryRead = { _, _ -> HistoryRead.Aborted },
        private val onAfter: suspend (String, String, Int) -> HistoryRead = { _, _, _ -> HistoryRead.Aborted },
        private val onCount: suspend (String) -> Int? = { null },
    ) : HistoryReader {
        val newestCalls = mutableListOf<Pair<String, Int>>()
        val olderCalls = mutableListOf<Pair<String, Int>>()
        val afterCalls = mutableListOf<Triple<String, String, Int>>()
        var countCalls = 0
        val forgotten = mutableListOf<String>()

        override suspend fun newestWindow(
            sessionId: String,
            limit: Int,
        ): HistoryRead {
            newestCalls += sessionId to limit
            return onNewest(sessionId, limit)
        }

        override suspend fun older(
            sessionId: String,
            limit: Int,
        ): HistoryRead {
            olderCalls += sessionId to limit
            return onOlder(sessionId, limit)
        }

        override suspend fun after(
            sessionId: String,
            key: String,
            limit: Int,
        ): HistoryRead {
            afterCalls += Triple(sessionId, key, limit)
            return onAfter(sessionId, key, limit)
        }

        override suspend fun count(sessionId: String): Int? {
            countCalls += 1
            return onCount(sessionId)
        }

        override suspend fun completeHistory(
            sessionId: String,
            pageSize: Int,
            stillCurrent: () -> Boolean,
        ): List<ChatMessage>? = null

        override fun forget(sessionId: String) {
            forgotten += sessionId
        }
    }

    // ── loadOlder ───────────────────────────────────────────────────────────

    @Test
    fun anOlderPagePersistsThePageAndPublishesOnlyWhatIsNew() =
        runTest {
            var persistedRows: List<ChatMessage> = emptyList()
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val reader =
                FakeReader(
                    onOlder = { _, _ ->
                        // the page repeated the held row under a different id but the same key
                        page(listOf(msg("f1"), msg("h9-again", key = "h9")), offset = 150, returned = 2)
                    },
                )
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    reader = reader,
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
                pageSize = 2,
            )
            advanceUntilIdle()

            assertEquals(listOf("s-1" to 2), reader.olderCalls, "the reader is asked for one older page")
            assertEquals(listOf("f1", "h9-again"), persistedRows.map { it.id })
            // the transcript is told only what is new, so nothing is prepended twice
            val loaded = updates.filterIsInstance<ChatHistoryUpdate.OlderLoaded>().single()
            assertEquals(listOf("f1"), loaded.older.map { it.id })
            assertEquals(150, loaded.effectiveOffset)
            assertEquals(2, loaded.limit)
            assertEquals(true, loaded.hasOlder)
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
                    reader = FakeReader(onOlder = { _, _ -> page(listOf(msg("x")), offset = 150, returned = 150) }),
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.loadOlder(
                sessionId = "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                pageSize = 150,
            )
            advanceUntilIdle()

            assertEquals(ChatHistoryUpdate.OlderStarted, updates.first())
            assertTrue(updates.last() == ChatHistoryUpdate.OlderFinished)
            val loaded = updates.filterIsInstance<ChatHistoryUpdate.OlderLoaded>().single()
            assertEquals(150, loaded.effectiveOffset)
            assertEquals(150, loaded.limit)
            assertEquals(150, loaded.returned)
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
                    reader = FakeReader(onOlder = { _, _ -> page(listOf(msg("x")), offset = 150) }),
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence(stillValid = false) },
                    write = { updates += it },
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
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
                    reader =
                        FakeReader(
                            onOlder = { _, _ ->
                                calls += 1
                                if (calls == 1) gate.await()
                                page(listOf(msg("x")), offset = 150)
                            },
                        ),
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                pageSize = 150,
            )
            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                pageSize = 150,
            )
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            val loaded = updates.filterIsInstance<ChatHistoryUpdate.OlderLoaded>()
            assertEquals(1, loaded.size, "only the newest owner may write; the loser is dropped silently")
        }

    @Test
    fun aFailedReadNeverWritesLoaded() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val history =
                ChatHistory(
                    io = dispatcher,
                    launch = { block -> launch { block() } },
                    reader = FakeReader(onOlder = { _, _ -> HistoryRead.Failed("boom") }),
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
                pageSize = 150,
            )
            advanceUntilIdle()

            assertTrue(updates.none { it is ChatHistoryUpdate.OlderLoaded })
            assertTrue(updates.last() == ChatHistoryUpdate.OlderFinished, "the in-flight flag must still be released")
        }

    @Test
    fun aSessionWithNothingOlderNeverCallsTheReader() =
        runTest {
            val reader = FakeReader()
            val history =
                ChatHistory(
                    io = StandardTestDispatcher(testScheduler),
                    launch = { block -> launch { block() } },
                    reader = reader,
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = {},
                )

            history.loadOlder(
                "s-1",
                hasOlderMessages = false,
                isLoadingOlder = false,
                pageSize = 150,
            )
            advanceUntilIdle()

            assertEquals(0, reader.olderCalls.size)
        }

    @Test
    fun aPageOfRowsAlreadyHeldMarksTheSessionExhausted() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val reader = FakeReader(onOlder = { _, _ -> page(listOf(msg("h1")), offset = 2144) })
            val history =
                ChatHistory(
                    io = StandardTestDispatcher(testScheduler),
                    launch = { block -> launch { block() } },
                    reader = reader,
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    readMessages = { listOf(msg("h1")) },
                    write = { updates += it },
                )

            history.loadOlder("s-1", hasOlderMessages = true, isLoadingOlder = false, pageSize = 150)
            advanceUntilIdle()
            history.loadOlder("s-1", hasOlderMessages = true, isLoadingOlder = false, pageSize = 150)
            advanceUntilIdle()

            assertEquals(1, reader.olderCalls.size, "the top is latched; a second scroll must not re-request it")
            val loaded = updates.filterIsInstance<ChatHistoryUpdate.OlderLoaded>().single()
            assertTrue(loaded.older.isEmpty())
            assertFalse(loaded.hasOlder, "a page that adds nothing is the top of the history")
        }

    @Test
    fun anOlderPageThatDriftsReanchorsWithAFreshFirstWindow() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val persisted = mutableListOf<List<String>>()
            val reader =
                FakeReader(
                    onNewest = { _, _ -> page(listOf(msg("r1"), msg("r2")), offset = 0, useLatest = true) },
                    onOlder = { _, _ -> HistoryRead.Drift },
                )
            val history =
                ChatHistory(
                    io = StandardTestDispatcher(testScheduler),
                    launch = { block -> launch { block() } },
                    reader = reader,
                    persist = { rows, _, _, _ ->
                        persisted += rows.map { it.id }
                        true
                    },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            history.loadOlder("s-1", hasOlderMessages = true, isLoadingOlder = false, pageSize = 150)
            advanceUntilIdle()

            assertEquals(1, reader.olderCalls.size)
            assertEquals(1, reader.newestCalls.size, "drift re-anchors with one fresh first window")
            val loaded = updates.filterIsInstance<ChatHistoryUpdate.LoadSucceeded>().single()
            assertEquals(listOf("r1", "r2"), loaded.messages.map { it.id })
            assertEquals(emptySet(), loaded.baselineIds)
            assertTrue(updates.none { it is ChatHistoryUpdate.OlderLoaded }, "the gapped page is discarded")
            assertEquals(listOf(listOf("r1", "r2")), persisted)
        }

    // ── sync ────────────────────────────────────────────────────────────────

    private fun history(
        updates: MutableList<ChatHistoryUpdate>,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
        scope: kotlinx.coroutines.CoroutineScope,
        reader: HistoryReader =
            FakeReader(
                onNewest = { _, _ -> page(listOf(msg("x"))) },
                onAfter = { _, _, _ -> page(listOf(msg("x"))) },
            ),
        fenceValid: Boolean = true,
    ) = ChatHistory(
        io = dispatcher,
        launch = { block -> scope.launch { block() } },
        reader = reader,
        persist = { _, _, _, _ -> true },
        captureFence = { fence(stillValid = fenceValid) },
        write = { updates += it },
    )

    @Test
    fun aSyncWritesStartedThenMergedThenFinished() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val reader = FakeReader(onAfter = { _, _, _ -> page(listOf(msg("x"))) })
            val history = history(updates, dispatcher, this, reader = reader)

            history.sync(
                sessionId = "s-1",
                isLoading = false,
                isLoadingOlder = false,
                isAgentTyping = false,
                isStreaming = false,
                newestKey = "m9",
                pageSize = 150,
            )
            advanceUntilIdle()

            assertEquals(listOf(Triple("s-1", "m9", 150)), reader.afterCalls, "the catch-up is after-key addressed")
            assertEquals(ChatHistoryUpdate.SyncStarted, updates.first())
            assertEquals(1, updates.filterIsInstance<ChatHistoryUpdate.SyncMerged>().size)
            assertEquals(ChatHistoryUpdate.SyncFinished, updates.last())
        }

    @Test
    fun aSyncNeverRunsWhileStreamingOrTyping() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val reader = FakeReader(onAfter = { _, _, _ -> page(listOf(msg("x"))) })
            val history = history(updates, StandardTestDispatcher(testScheduler), this, reader = reader)

            history.sync(
                "s-1",
                false,
                false,
                isAgentTyping = true,
                isStreaming = false,
                newestKey = "m9",
                pageSize = 150,
            )
            history.sync(
                "s-1",
                false,
                false,
                isAgentTyping = false,
                isStreaming = true,
                newestKey = "m9",
                pageSize = 150,
            )
            advanceUntilIdle()

            assertEquals(0, reader.afterCalls.size, "a sync during typing or streaming would fight the transcript")
            assertTrue(updates.isEmpty())
        }

    @Test
    fun aSyncWithNoLoadedAnchorNeverCallsTheReader() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val reader = FakeReader(onAfter = { _, _, _ -> page(listOf(msg("x"))) })
            val history = history(updates, StandardTestDispatcher(testScheduler), this, reader = reader)

            history.sync(
                "s-1",
                false,
                false,
                false,
                false,
                newestKey = null,
                pageSize = 150,
            )
            advanceUntilIdle()

            assertEquals(0, reader.afterCalls.size)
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
                newestKey = "m9",
                pageSize = 150,
            )
            advanceUntilIdle()

            assertTrue(updates.none { it is ChatHistoryUpdate.SyncMerged })
        }

    @Test
    fun anEmptyPageIsNotMerged() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val history =
                history(
                    updates,
                    StandardTestDispatcher(testScheduler),
                    this,
                    reader = FakeReader(onAfter = { _, _, _ -> page(emptyList()) }),
                )

            history.sync(
                "s-1",
                false,
                false,
                false,
                false,
                newestKey = "m9",
                pageSize = 150,
            )
            advanceUntilIdle()

            assertTrue(updates.none { it is ChatHistoryUpdate.SyncMerged }, "nothing new means nothing to write")
        }

    @Test
    fun aCatchUpThatDriftsReanchorsWithAFreshFirstWindow() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val reader =
                FakeReader(
                    onNewest = { _, _ -> page(listOf(msg("r1"), msg("r2")), offset = 0) },
                    onAfter = { _, _, _ -> HistoryRead.Drift },
                )
            val history = history(updates, StandardTestDispatcher(testScheduler), this, reader = reader)

            history.sync(
                "s-1",
                false,
                false,
                false,
                false,
                newestKey = "m9",
                pageSize = 150,
            )
            advanceUntilIdle()

            assertEquals(1, reader.newestCalls.size, "a catch-up window that misses the log re-anchors once")
            val loaded = updates.filterIsInstance<ChatHistoryUpdate.LoadSucceeded>().single()
            assertEquals(listOf("r1", "r2"), loaded.messages.map { it.id })
            assertTrue(updates.none { it is ChatHistoryUpdate.SyncMerged })
        }

    // ── serverMessageCount ──────────────────────────────────────────────────

    @Test
    fun aKnownCountIsUsedWithoutAskingTheReader() =
        runTest {
            val reader = FakeReader(onCount = { 99 })
            val history =
                ChatHistory(
                    io = StandardTestDispatcher(testScheduler),
                    launch = { block -> launch { block() } },
                    reader = reader,
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = {},
                )

            val count =
                history.serverMessageCount(
                    sessionId = "s-1",
                    knownCount = 420,
                    transcriptSize = 12,
                    isCurrent = { true },
                )

            assertEquals(420, count)
            assertEquals(0, reader.countCalls, "the rail already knows the count; asking again is waste")
        }

    @Test
    fun aFetchedCountUpdatesTheRail() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val history =
                ChatHistory(
                    io = StandardTestDispatcher(testScheduler),
                    launch = { block -> launch { block() } },
                    reader = FakeReader(onCount = { 420 }),
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            val count =
                history.serverMessageCount(
                    sessionId = "s-1",
                    knownCount = null,
                    transcriptSize = 12,
                    isCurrent = { true },
                )

            assertEquals(420, count)
            assertEquals(ChatHistoryUpdate.MessageCountKnown("s-1", 420), updates.single())
        }

    @Test
    fun anUnknownCountFallsBackToWhatTheUserCanSee() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val history =
                ChatHistory(
                    io = StandardTestDispatcher(testScheduler),
                    launch = { block -> launch { block() } },
                    reader = FakeReader(onCount = { null }),
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = { updates += it },
                )

            val count =
                history.serverMessageCount(
                    sessionId = "s-1",
                    knownCount = null,
                    transcriptSize = 12,
                    isCurrent = { true },
                )

            assertEquals(12, count)
            assertTrue(updates.isEmpty(), "a fallback is not new information, so nothing is written")
        }

    @Test
    fun aStaleOwnerGetsNoCountAtAll() =
        runTest {
            val history =
                ChatHistory(
                    io = StandardTestDispatcher(testScheduler),
                    launch = { block -> launch { block() } },
                    reader = FakeReader(onCount = { 420 }),
                    persist = { _, _, _, _ -> true },
                    captureFence = { fence() },
                    write = {},
                )

            val count =
                history.serverMessageCount(
                    sessionId = "s-1",
                    knownCount = 420,
                    transcriptSize = 12,
                    isCurrent = { false },
                )

            assertNull(count, "a count with no current load behind it would be used for the wrong page")
        }

    // ── refresh ─────────────────────────────────────────────────────────────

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
            )
            advanceUntilIdle()

            assertEquals(ChatHistoryUpdate.LoadStarted, updates.first())
            val loaded = updates.filterIsInstance<ChatHistoryUpdate.LoadSucceeded>().single()
            assertEquals("s-1", loaded.sessionId)
            assertEquals(setOf("a"), loaded.baselineIds)
            assertEquals(ChatHistoryUpdate.LoadFinished, updates.last())
        }

    @Test
    fun theRefreshIsTheReadersNewestWindowAndItsModeIsPublished() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val reader =
                FakeReader(
                    onNewest = { _, _ ->
                        page(listOf(msg("r1"), msg("r2")), offset = 350, useLatest = false, hasOlder = true)
                    },
                )
            val history = history(updates, StandardTestDispatcher(testScheduler), this, reader = reader)

            history.refresh(
                sessionId = "s-1",
                baselineIds = emptySet(),
                pageSize = 150,
                awaitSessionOperations = {},
            )
            advanceUntilIdle()

            assertEquals(listOf("s-1" to 150), reader.newestCalls, "one newest-window read, no probe")
            val loaded = updates.filterIsInstance<ChatHistoryUpdate.LoadSucceeded>().single()
            assertEquals(350, loaded.offset)
            assertFalse(
                loaded.useLatestPaging,
                "the reader answered a windowed page, so the transcript must not claim latest paging",
            )
            assertTrue(loaded.hasOlder)
        }

    @Test
    fun anAbortedFirstReadWritesNoPage() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val history =
                history(
                    updates,
                    StandardTestDispatcher(testScheduler),
                    this,
                    reader = FakeReader(onNewest = { _, _ -> HistoryRead.Aborted }),
                )

            history.refresh(
                sessionId = "s-1",
                baselineIds = emptySet(),
                pageSize = 150,
                awaitSessionOperations = {},
            )
            advanceUntilIdle()

            assertTrue(updates.none { it is ChatHistoryUpdate.LoadSucceeded })
            assertEquals(ChatHistoryUpdate.LoadFinished, updates.last())
        }

    @Test
    fun aFailedFirstReadReportsAFailure() =
        runTest {
            val updates = mutableListOf<ChatHistoryUpdate>()
            val history =
                history(
                    updates,
                    StandardTestDispatcher(testScheduler),
                    this,
                    reader = FakeReader(onNewest = { _, _ -> HistoryRead.Failed("boom") }),
                )

            history.refresh(
                sessionId = "s-1",
                baselineIds = emptySet(),
                pageSize = 150,
                awaitSessionOperations = {},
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
                    reader = FakeReader(onOlder = { _, _ -> page(listOf(msg("n1"), msg("n2")), offset = 150) }),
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
                    reader = FakeReader(onOlder = { _, _ -> page(listOf(msg("n1")), offset = 150) }),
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
                    reader = FakeReader(onOlder = { _, _ -> page(listOf(msg("n1")), offset = 150) }),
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
                    reader = FakeReader(onOlder = { _, _ -> page(listOf(msg("n1")), offset = 150) }),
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
                pageSize = 2,
            )
            advanceUntilIdle()
            // a second load takes ownership while the first is parked inside persist
            history.loadOlder(
                "s-1",
                hasOlderMessages = true,
                isLoadingOlder = false,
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
