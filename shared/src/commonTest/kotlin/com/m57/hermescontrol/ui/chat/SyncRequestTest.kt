package com.m57.hermescontrol.ui.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The sync guard, tested as data.
 *
 * Each refusal here is a bug that was previously only findable by watching a real session: sync while a
 * load is in flight duplicates rows, sync while streaming yanks the transcript.
 *
 * The catch-up read is key-addressed (D4): "rows newer than the newest key already loaded". With no
 * loaded anchor there is nothing to continue from, so a fresh authoritative read owns that case.
 */
class SyncRequestTest {
    private fun plan(
        syncing: Boolean = false,
        loading: Boolean = false,
        loadingOlder: Boolean = false,
        agentTyping: Boolean = false,
        streaming: Boolean = false,
        newestKey: String? = "m9",
        pageSize: Int = 150,
    ) = planSync(
        isSyncing = syncing,
        isLoading = loading,
        isLoadingOlder = loadingOlder,
        isAgentTyping = agentTyping,
        isStreaming = streaming,
        newestKey = newestKey,
        pageSize = pageSize,
    )

    @Test
    fun aQuietTranscriptCatchesUpAfterItsNewestKey() {
        val request = plan(newestKey = "mu-9")

        assertEquals("mu-9", request?.afterKey)
        assertEquals(150, request?.limit)
    }

    @Test
    fun aCustomPageSizeIsHonoured() {
        val request = plan(newestKey = "mu-9", pageSize = 40)

        assertEquals("mu-9", request?.afterKey)
        assertEquals(40, request?.limit)
    }

    @Test
    fun aTranscriptWithNoLoadedRowsHasNothingToCatchUpFrom() {
        assertNull(
            plan(newestKey = null),
            "no anchor means no after-key read; the first authoritative load owns an empty transcript",
        )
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
