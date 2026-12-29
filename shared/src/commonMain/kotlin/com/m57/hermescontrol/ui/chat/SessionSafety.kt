package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.ws.rpc.generated.ContextFileSource
import com.m57.hermescontrol.data.ws.rpc.generated.RollbackCheckpoint
import com.m57.hermescontrol.data.ws.rpc.generated.RollbackListResult
import com.m57.hermescontrol.data.ws.rpc.generated.RollbackRestoreResult
import com.m57.hermescontrol.data.ws.rpc.generated.SessionCompressResult
import com.m57.hermescontrol.data.ws.rpc.generated.SessionContextBreakdownResult
import kotlinx.serialization.json.JsonPrimitive
import com.m57.hermescontrol.data.ws.rpc.generated.TranscriptMessage as WireTranscriptMessage
import com.m57.hermescontrol.data.ws.rpc.generated.Usage as WireUsage

// ── Context breakdown ────────────────────────────────────────────────────

data class ContextCategoryUi(
    val id: String,
    val label: String,
    val tokens: Long,
    val color: String,
    val fraction: Float,
)

data class ContextFileUi(
    val label: String,
    val path: String,
    val chars: Long,
    val estTokens: Long,
    val loaded: Boolean,
    val status: String,
)

data class ContextBreakdownUi(
    val model: String,
    val usedTokens: Long,
    val maxTokens: Long,
    val percent: Long,
    val estimated: Boolean,
    val source: String,
    val estimatedTotal: Long,
    val categories: List<ContextCategoryUi>,
    val contextFiles: List<ContextFileUi>,
)

sealed interface ContextSheetState {
    data object Loading : ContextSheetState

    data class Loaded(val breakdown: ContextBreakdownUi) : ContextSheetState

    data class Failed(val message: String) : ContextSheetState
}

data class ContextSheetUi(
    val state: ContextSheetState = ContextSheetState.Loading,
    val compressing: Boolean = false,
    val compressSummary: String? = null,
)

fun mapContextBreakdown(result: SessionContextBreakdownResult): ContextBreakdownUi {
    val total =
        result.categories.sumOf { it.tokens }.takeIf { it > 0L }
            ?: result.contextUsed.coerceAtLeast(0L)
    return ContextBreakdownUi(
        model = result.model,
        usedTokens = result.contextUsed,
        maxTokens = result.contextMax,
        percent = result.contextPercent,
        estimated = result.contextEstimated,
        source = result.contextSource,
        estimatedTotal = result.estimatedTotal,
        categories =
            result.categories.map { category ->
                ContextCategoryUi(
                    id = category.id,
                    label = category.label,
                    tokens = category.tokens,
                    color = category.color,
                    fraction =
                        if (total > 0L) {
                            (category.tokens.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        },
                )
            },
        contextFiles =
            result.contextFiles.map { file: ContextFileSource ->
                ContextFileUi(
                    label = file.label,
                    path = file.path,
                    chars = file.chars,
                    estTokens = file.estTokens,
                    loaded = file.loaded,
                    status = file.status,
                )
            },
    )
}

// ── Compression ──────────────────────────────────────────────────────────

sealed interface SessionCompressOutcome {
    /** The transcript was rewritten and the gauge moved. */
    data class Applied(
        val messages: List<ChatMessage>,
        val usage: ContextUsage?,
        val summary: String,
    ) : SessionCompressOutcome

    /** Refused / no-op / lock held — the transcript must not change. */
    data class Unchanged(val message: String) : SessionCompressOutcome
}

fun formatCompressSummary(result: SessionCompressResult): String {
    val beforeMessages = result.beforeMessages ?: 0L
    val afterMessages = result.afterMessages ?: 0L
    val removed = result.removed ?: (beforeMessages - afterMessages).coerceAtLeast(0L)
    val beforeTokens = result.beforeTokens ?: 0L
    val afterTokens = result.afterTokens ?: 0L
    return "removed $removed messages, $beforeTokens→$afterTokens tokens"
}

fun mapCompressUsage(usage: WireUsage): ContextUsage =
    ContextUsage(
        usedTokens = usage.contextUsed,
        maxTokens = usage.contextMax,
        inputTokens = usage.input,
        outputTokens = usage.output,
        reasoningTokens = usage.reasoning,
        totalTokens = usage.total,
        apiCalls = usage.calls,
        compressions = usage.compressions ?: 0L,
        model = usage.model,
    )

internal fun WireTranscriptMessage.toResumeRaw(): Map<String, Any?> =
    buildMap {
        put("role", role)
        text?.let { put("text", it) }
        content?.let { element ->
            if (element is JsonPrimitive && !element.isString) put("content", element.content)
            if (element is JsonPrimitive && element.isString) put("content", element.content)
        }
        reasoning?.let { put("reasoning", it) }
        timestamp?.let { put("timestamp", it) }
        rowId?.let { put("row_id", it) }
        displayKind?.let { put("display_kind", it) }
        name?.let { put("name", it) }
        context?.let { put("context", it) }
        toolCallId?.let { put("tool_call_id", it) }
    }

fun reduceSessionCompress(
    result: SessionCompressResult,
    sessionId: String,
    nowMillis: Long,
): SessionCompressOutcome {
    if (result.lockHeld == true) {
        return SessionCompressOutcome.Unchanged(
            result.message?.takeIf { it.isNotBlank() } ?: "Context compression is already running.",
        )
    }
    if (result.compressed == false) {
        return SessionCompressOutcome.Unchanged(
            result.message?.takeIf { it.isNotBlank() } ?: "Nothing to compress.",
        )
    }
    val messages = result.messages
    if (messages == null) {
        return SessionCompressOutcome.Unchanged(
            result.message?.takeIf { it.isNotBlank() } ?: formatCompressSummary(result),
        )
    }
    return SessionCompressOutcome.Applied(
        messages = parseResumeMessages(sessionId, messages.map { it.toResumeRaw() }, nowMillis),
        usage = result.usage?.let(::mapCompressUsage),
        summary = formatCompressSummary(result),
    )
}

// ── Checkpoints / rollback ───────────────────────────────────────────────

data class CheckpointUi(
    val hash: String,
    val message: String,
    val timestamp: String,
) {
    val shortHash: String get() = hash.take(7)
}

sealed interface CheckpointsListState {
    data object Loading : CheckpointsListState

    data object Disabled : CheckpointsListState

    data object Empty : CheckpointsListState

    data class Loaded(
        val checkpoints: List<CheckpointUi>,
        val undoHint: String? = null,
    ) : CheckpointsListState

    data class Failed(val message: String) : CheckpointsListState
}

data class CheckpointDiffUi(
    val hash: String,
    val diffText: String,
    val stat: String,
    val loading: Boolean = false,
    val error: String? = null,
)

data class RestoreWarning(
    val label: String,
    val files: List<String>,
)

data class RestoreResultUi(
    val restoredFiles: List<String>,
    val warnings: List<RestoreWarning>,
    val historyRemoved: Long?,
)

data class CheckpointsSheetUi(
    val list: CheckpointsListState = CheckpointsListState.Loading,
    val diff: CheckpointDiffUi? = null,
    val restoringHash: String? = null,
    val restoreResult: RestoreResultUi? = null,
)

sealed interface RollbackRestoreOutcome {
    data class Failure(val message: String) : RollbackRestoreOutcome

    data class Success(val result: RestoreResultUi) : RollbackRestoreOutcome
}

fun mapRollbackList(result: RollbackListResult): CheckpointsListState {
    if (!result.enabled) return CheckpointsListState.Disabled
    val checkpoints = result.checkpoints.orEmpty()
    if (checkpoints.isEmpty()) return CheckpointsListState.Empty
    return CheckpointsListState.Loaded(
        checkpoints =
            checkpoints.map { checkpoint: RollbackCheckpoint ->
                CheckpointUi(
                    hash = checkpoint.hash,
                    message = checkpoint.message,
                    timestamp = checkpoint.timestamp,
                )
            },
        undoHint = result.undoHint?.text?.takeIf { it.isNotBlank() },
    )
}

fun reduceRollbackRestore(result: RollbackRestoreResult): RollbackRestoreOutcome {
    if (!result.success) {
        val message =
            result.reason?.takeIf { it.isNotBlank() }
                ?: result.error?.takeIf { it.isNotBlank() }
                ?: "Restore failed."
        return RollbackRestoreOutcome.Failure(message)
    }
    val warnings =
        buildList {
            result.skippedUserEdits?.takeIf { it.isNotEmpty() }?.let {
                add(RestoreWarning("Skipped (local edits)", it))
            }
            result.skippedOversize?.takeIf { it.isNotEmpty() }?.let {
                add(RestoreWarning("Skipped (too large)", it))
            }
            result.failedDeletes?.takeIf { it.isNotEmpty() }?.let {
                add(RestoreWarning("Failed to delete", it))
            }
        }
    return RollbackRestoreOutcome.Success(
        RestoreResultUi(
            restoredFiles = result.restoredFiles.orEmpty(),
            warnings = warnings,
            historyRemoved = result.historyRemoved,
        ),
    )
}
