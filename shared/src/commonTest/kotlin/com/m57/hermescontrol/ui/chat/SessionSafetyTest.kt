package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.ws.rpc.generated.ContextCategory
import com.m57.hermescontrol.data.ws.rpc.generated.ContextFileSource
import com.m57.hermescontrol.data.ws.rpc.generated.RollbackCheckpoint
import com.m57.hermescontrol.data.ws.rpc.generated.RollbackListResult
import com.m57.hermescontrol.data.ws.rpc.generated.RollbackRestoreResult
import com.m57.hermescontrol.data.ws.rpc.generated.SessionCompressResult
import com.m57.hermescontrol.data.ws.rpc.generated.SessionContextBreakdownResult
import com.m57.hermescontrol.data.ws.rpc.generated.TranscriptMessage
import com.m57.hermescontrol.data.ws.rpc.generated.UndoRollbackHint
import com.m57.hermescontrol.data.ws.rpc.generated.Usage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SessionSafetyTest {
    // ── Context breakdown mapping ────────────────────────────────────────────

    @Test
    fun breakdown_maps_every_field_and_computes_fractions() {
        val result =
            SessionContextBreakdownResult(
                categories =
                    listOf(
                        ContextCategory(color = "red", id = "history", label = "History", tokens = 60),
                        ContextCategory(color = "blue", id = "tools", label = "Tools", tokens = 40),
                    ),
                contextMax = 200,
                contextPercent = 50,
                contextUsed = 100,
                estimatedTotal = 110,
                contextEstimated = true,
                contextSource = "gateway",
                model = "kimi-k3.1-pro",
                contextFiles =
                    listOf(
                        ContextFileSource(
                            label = "AGENTS.md",
                            path = "/repo/AGENTS.md",
                            chars = 1000,
                            estTokens = 250,
                            loaded = true,
                            status = "loaded",
                        ),
                    ),
            )
        val ui = mapContextBreakdown(result)
        assertEquals("kimi-k3.1-pro", ui.model)
        assertEquals(100, ui.usedTokens)
        assertEquals(200, ui.maxTokens)
        assertEquals(50, ui.percent)
        assertEquals(true, ui.estimated)
        assertEquals("gateway", ui.source)
        assertEquals(110, ui.estimatedTotal)
        assertEquals(listOf("history", "tools"), ui.categories.map { it.id })
        assertEquals(0.6f, ui.categories[0].fraction, 0.001f)
        assertEquals(0.4f, ui.categories[1].fraction, 0.001f)
        assertEquals("AGENTS.md", ui.contextFiles.single().label)
        assertEquals(250, ui.contextFiles.single().estTokens)
        assertEquals(true, ui.contextFiles.single().loaded)
    }

    // ── Compress outcomes ────────────────────────────────────────────────────

    @Test
    fun lock_held_is_unchanged_with_the_gateway_message() {
        val outcome =
            reduceSessionCompress(
                SessionCompressResult(lockHeld = true, message = "already running"),
                sessionId = "s1",
                nowMillis = 0,
            )
        assertEquals(SessionCompressOutcome.Unchanged("already running"), outcome)
    }

    @Test
    fun compressed_false_is_unchanged() {
        val outcome =
            reduceSessionCompress(
                SessionCompressResult(compressed = false, message = "too short"),
                sessionId = "s1",
                nowMillis = 0,
            )
        assertEquals(SessionCompressOutcome.Unchanged("too short"), outcome)
    }

    @Test
    fun missing_messages_is_unchanged_with_the_summary() {
        val outcome =
            reduceSessionCompress(
                SessionCompressResult(compressed = true, removed = 3, beforeTokens = 900, afterTokens = 100),
                sessionId = "s1",
                nowMillis = 0,
            )
        assertEquals(SessionCompressOutcome.Unchanged("removed 3 messages, 900→100 tokens"), outcome)
    }

    @Test
    fun applied_compress_maps_usage_and_messages() {
        val outcome =
            reduceSessionCompress(
                SessionCompressResult(
                    compressed = true,
                    removed = 2,
                    beforeTokens = 800,
                    afterTokens = 200,
                    messages = listOf(TranscriptMessage(role = "assistant", text = "Summary")),
                    usage =
                        Usage(
                            model = "m",
                            input = 10,
                            output = 5,
                            total = 15,
                            calls = 1,
                            compressions = 1,
                            contextUsed = 200,
                            contextMax = 1000,
                        ),
                ),
                sessionId = "s1",
                nowMillis = 0,
            )
        val applied = assertIs<SessionCompressOutcome.Applied>(outcome)
        assertEquals("removed 2 messages, 800→200 tokens", applied.summary)
        assertEquals(200, applied.usage?.usedTokens)
        assertEquals(1000, applied.usage?.maxTokens)
        assertEquals(1, applied.usage?.compressions)
        assertTrue(applied.messages.isNotEmpty())
    }

    // ── Rollback list ────────────────────────────────────────────────────────

    @Test
    fun disabled_gateway_reports_disabled() {
        assertEquals(CheckpointsListState.Disabled, mapRollbackList(RollbackListResult(enabled = false)))
    }

    @Test
    fun enabled_without_checkpoints_reports_empty() {
        assertEquals(CheckpointsListState.Empty, mapRollbackList(RollbackListResult(enabled = true)))
    }

    @Test
    fun checkpoints_map_with_short_hash_and_hint() {
        val state =
            mapRollbackList(
                RollbackListResult(
                    enabled = true,
                    checkpoints =
                        listOf(
                            RollbackCheckpoint(
                                hash = "abcdef1234567",
                                message = "before edit",
                                timestamp = "2026-12-29T00:00:00Z",
                            ),
                        ),
                    undoHint = UndoRollbackHint(text = "/undo to restore"),
                ),
            )
        val loaded = assertIs<CheckpointsListState.Loaded>(state)
        assertEquals("abcdef1", loaded.checkpoints.single().shortHash)
        assertEquals("/undo to restore", loaded.undoHint)
    }

    // ── Restore outcomes ─────────────────────────────────────────────────────

    @Test
    fun restore_failure_prefers_reason_then_error() {
        assertEquals(
            RollbackRestoreOutcome.Failure("dirty tree"),
            reduceRollbackRestore(RollbackRestoreResult(success = false, reason = "dirty tree", error = "io")),
        )
        assertEquals(
            RollbackRestoreOutcome.Failure("io"),
            reduceRollbackRestore(RollbackRestoreResult(success = false, error = "io")),
        )
    }

    @Test
    fun restore_success_surfaces_failed_deletes_as_a_warning_not_clean_success() {
        val outcome =
            reduceRollbackRestore(
                RollbackRestoreResult(
                    success = true,
                    restoredFiles = listOf("a.kt"),
                    skippedUserEdits = listOf("b.kt"),
                    skippedOversize = listOf("c.bin"),
                    failedDeletes = listOf("d.tmp"),
                    historyRemoved = 4,
                ),
            )
        val success = assertIs<RollbackRestoreOutcome.Success>(outcome)
        assertEquals(listOf("a.kt"), success.result.restoredFiles)
        assertEquals(4, success.result.historyRemoved)
        assertEquals(
            listOf("Skipped (local edits)", "Skipped (too large)", "Failed to delete"),
            success.result.warnings.map { it.label },
        )
        assertEquals(listOf("d.tmp"), success.result.warnings.last().files)
    }
}
