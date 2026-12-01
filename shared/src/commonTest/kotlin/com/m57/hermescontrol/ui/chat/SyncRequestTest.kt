package com.m57.hermescontrol.ui.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The sync guard, tested as data.
 *
 * Each refusal here is a bug that was previously only findable by watching a real session: sync while a
 * load is in flight duplicates rows, sync while streaming yanks the transcript.
 */
class SyncRequestTest {
    private fun plan(
        syncing: Boolean = false,
        loading: Boolean = false,
        loadingOlder: Boolean = false,
        agentTyping: Boolean = false,
        streaming: Boolean = false,
        latest: Boolean = true,
        indexes: List<Int> = emptyList(),
        pageSize: Int = 150,
    ) = planSync(
        isSyncing = syncing,
        isLoading = loading,
        isLoadingOlder = loadingOlder,
        isAgentTyping = agentTyping,
        isStreaming = streaming,
        latestPaging = latest,
        serverIndexes = indexes,
        pageSize = pageSize,
    )

    @Test
    fun aQuietTranscriptSyncsFromTheNewestEnd() {
        val request = plan(latest = true)

        assertEquals(0, request?.offset)
        assertEquals(150, request?.limit)
        assertEquals(true, request?.useLatestPaging)
    }

    @Test
    fun absolutePagingContinuesAfterTheHighestServerIndex() {
        val request = plan(latest = false, indexes = listOf(3, 7, 12))

        assertEquals(13, request?.offset, "sync must continue after the highest server index")
        assertEquals(150, request?.limit)
        assertEquals(false, request?.useLatestPaging)
    }

    @Test
    fun absolutePagingWithNoServerRowsSeedsFromTheNewestEnd() {
        val request = plan(latest = false, indexes = emptyList())

        assertEquals(0, request?.offset, "an empty window must not open the session at the oldest page")
        assertEquals(true, request?.useLatestPaging, "the seed is the newest page, like the refresh probe")
    }

    @Test
    fun aSyncAlreadyInFlightIsNotRepeated() {
        assertNull(plan(syncing = true))
    }

    @Test
    fun nothingSyncsWhileAPageIsLoading() {
        assertNull(plan(loading = true))
        assertNull(plan(loadingOlder = true))
    }

    @Test
    fun nothingSyncsWhileTheAgentIsTypingOrStreaming() {
        assertNull(plan(agentTyping = true))
        assertNull(plan(streaming = true), "a sync mid-stream replaces the transcript the user is reading")
    }
}
