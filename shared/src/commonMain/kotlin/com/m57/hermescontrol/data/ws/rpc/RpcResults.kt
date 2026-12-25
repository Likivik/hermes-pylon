package com.m57.hermescontrol.data.ws.rpc

import kotlinx.serialization.json.JsonElement

// ── session.resume / session.create — CanonicalSnapshot ───────────────────────────────────────

/**
 * Typed result contracts for the canonical `session.resume`, `session.create`, `session.list` and
 * `config.set` verbs.
 *
 * Shapes mirror the gateway's pydantic result models (`tui_gateway.contracts`). Fields without a
 * default are required by the contract; nullable fields without a default are required-but-nullable
 * (the gateway serialises explicit `null`). Closed unions stay [String] with the allowed values in
 * KDoc so a newer gateway adding a variant does not fail decoding.
 */

data class CanonicalSnapshot(
    val sessionId: String,
    val storedSessionId: String,
    val messages: List<TranscriptMessage>,
    val messageCount: Int,
    val running: Boolean,
    val authorityEpoch: Int,
    val replayEpoch: String,
    val lastSequence: Int,
    val subscriptionId: String,
    val revision: Int,
    val executionGeneration: Int,
    val pending: List<CanonicalPendingAdmission>,
    val prompts: List<CanonicalPendingPrompt>,
    val info: CanonicalSnapshotInfo,
    val messagesOmitted: Boolean? = null,
    val displayMessages: List<TranscriptMessage>? = null,
    val queueHeld: Boolean? = null,
    val pendingConnection: ConnectionRequestPayload? = null,
    val todoState: TodoState? = null,
    val openRequests: List<OpenRequestEntry>? = null,
)

data class CanonicalSessionRef(
    val profileId: String,
    val sessionId: String,
)

data class CanonicalPendingAdmission(
    val admissionId: String,
    val ref: CanonicalSessionRef,
    val sequence: Int,
    /** "queued" | "started" | "unknown" | "terminal" */
    val status: String,
    /** REQUIRED, nullable: "started" | "terminal" | "interrupted" | "cancelled" | ... | null */
    val outcome: String?,
    val authorityEpoch: Int,
    /** REQUIRED, nullable */
    val executionGeneration: Int?,
    val inputId: String,
    val text: String,
    /** "steer" | "replace" */
    val controls: List<String>? = null,
    val steering: Boolean? = null,
    val client: CanonicalClientLabel? = null,
    val automation: Boolean? = null,
    /** "hidden" | null */
    val displayKind: String? = null,
)

data class CanonicalClientLabel(
    val name: String,
    val version: String? = null,
    /** "desktop" | "webapp" | "tui" | "mobile" | ... */
    val kind: String? = null,
)

data class CanonicalPendingPrompt(
    /** "approval" | "clarify" */
    val kind: String,
    val promptId: String,
    val executionGeneration: Int,
    val choices: List<String>,
    val command: String? = null,
    val description: String? = null,
    val edit: Map<String, JsonElement>? = null,
    val question: String? = null,
    val multiSelect: Boolean? = null,
    val timeoutSeconds: Int? = null,
)

data class CanonicalSnapshotInfo(
    /** Literal: "hermes-gateway-v1" */
    val desktopProtocol: String,
    val provider: String? = null,
    val tools: Map<String, List<String>>? = null,
    val skills: Map<String, List<String>>? = null,
    val mcpServers: List<McpServerStatus>? = null,
    val version: String? = null,
    val releaseDate: String? = null,
    val updateBehind: JsonElement? = null,
    val updateCommand: String? = null,
    val branch: String? = null,
    val project: ProjectRef? = null,
    val systemPrompt: String? = null,
    val contextLength: Int? = null,
    val enabledToolsets: List<String>? = null,
    val toolAvailability: Map<String, JsonElement>? = null,
    val toolAvailabilityWarnings: List<String>? = null,
    val unknownToolsets: List<String>? = null,
    val usage: Usage? = null,
    val source: String? = null,
    val model: String? = null,
    val lazy: Boolean? = null,
    val profileId: String? = null,
    val profileName: String? = null,
    val cwd: String? = null,
    val terminalBackend: String? = null,
    /** "ask" | "workspace_session" | "session" | null */
    val editApprovalPolicy: String? = null,
    val launchRequest: Map<String, JsonElement>? = null,
    val client: CanonicalClientLabel? = null,
    val reasoningEffort: String? = null,
    val reasoningEffortWire: String? = null,
    val serviceTier: String? = null,
    val fast: Boolean? = null,
    val title: String? = null,
    val archived: Boolean? = null,
    val startedAt: Double? = null,
    val lastActiveAt: Double? = null,
    val yolo: Boolean? = null,
    val approvalMode: String? = null,
    val apiMode: String? = null,
    val toolCount: Int? = null,
    val credentialHint: String? = null,
    val configWarning: String? = null,
)

data class TranscriptMessage(
    val role: String,
    val text: String? = null,
    val content: JsonElement? = null,
    val toolCallId: String? = null,
    val timestamp: Double? = null,
    val rowId: Int? = null,
    val displayKind: String? = null,
    val displayMetadata: JsonElement? = null,
    val name: String? = null,
    val context: String? = null,
    val args: Map<String, JsonElement>? = null,
    val labels: List<ToolLabel>? = null,
    val reasoning: String? = null,
)

data class ToolLabel(
    /** "connector" | "mcp" | "tool" */
    val kind: String,
    val app: String,
    val action: String,
    val emoji: String,
    val text: String,
    val name: String,
    val preview: String = "",
)

data class TodoState(
    val todos: List<Map<String, JsonElement>>,
    val revision: Int,
)

data class OpenRequestEntry(
    val id: String,
    val method: String,
    val params: Map<String, JsonElement>,
)

data class ConnectionRequestPayload(
    val opId: String,
    val seq: Int,
    val deadlineAt: Double,
    val timeoutSeconds: Double,
    val targets: List<ConnectionOperationTarget>,
    val toolCallId: String? = null,
    val display: ConnectionDisplay? = null,
)

data class ConnectionDisplay(
    val suggested: List<String>,
)

data class ConnectionOperationTarget(
    val name: String,
    // kind = connector|mcp|plugin|skill;
    // action = authorize|connect|disable|enable|install|reconnect|remove;
    // state = pending|initiated|connected|skipped|failed|expired|not_connected
    val kind: String,
    val action: String,
    val state: String,
    val resolved: Boolean? = null,
    val detail: String? = null,
    val instructions: String? = null,
    val discoveryError: String? = null,
    val connectUrl: String? = null,
    val connectionId: String? = null,
    val alias: String? = null,
    val attempt: String? = null,
    val requiredEnv: List<ConnectionTargetEnvField>? = null,
    val launch: ConnectionTargetLaunch? = null,
    val tools: List<String>? = null,
    val toolCount: Int? = null,
    val toolsListing: String? = null,
    val serverInstructions: String? = null,
    val update: Boolean? = null,
    val disabled: Boolean? = null,
    val removed: Boolean? = null,
    val hint: String? = null,
    val display: String? = null,
    val description: String? = null,
    /** "official" | "verified" | "community" | null */
    val tier: String? = null,
    val platforms: List<String>? = null,
    val repo: String? = null,
    val sha: String? = null,
    val subdir: String? = null,
    val scan: CatalogScan? = null,
    val requiresHermes: String? = null,
    val hasDesktopHalf: Boolean? = null,
    val targetProfile: String? = null,
    /** "present" | "missing_app" | "app_not_running" | "unknown" | null */
    val appState: String? = null,
    val skill: String? = null,
    /** "downloading" | "python_packages" | "loading_tools" | null */
    val phase: String? = null,
    val approved: CatalogApproved? = null,
    val enabled: Boolean? = null,
    val missingEnv: List<String>? = null,
    val serverErrors: List<CatalogServerError>? = null,
    val alreadyInstalled: Boolean? = null,
    val upstreamRepo: String? = null,
)

data class ConnectionTargetEnvField(
    val name: String,
    val required: Boolean,
    val secret: Boolean,
    val default: String,
    val prompt: String? = null,
)

data class ConnectionTargetLaunch(
    /** "remote" | "stdio" */
    val kind: String,
    val target: String,
    val env: List<String>? = null,
    val cwd: String? = null,
    val previousTarget: String? = null,
)

data class CatalogScan(
    /** "passed" | "warnings" | "failed" */
    val status: String,
    val summary: String,
)

data class CatalogApproved(
    val force: Boolean,
    val enable: Boolean,
    val ref: String? = null,
)

data class CatalogServerError(
    val name: String,
    val error: String,
)

data class ProjectRef(
    val id: String,
    val slug: String,
    val name: String,
    val primaryPath: String? = null,
)

data class McpServerStatus(
    val name: String = "",
    val status: String? = null,
    val toolCount: Int? = null,
    val error: String? = null,
)

data class Usage(
    val model: String = "",
    val input: Int = 0,
    val output: Int = 0,
    val reasoning: Int = 0,
    val prompt: Int = 0,
    val completion: Int = 0,
    val total: Int = 0,
    val calls: Int = 0,
    val compressions: Int? = null,
    val contextUsed: Int? = null,
    val contextMax: Int? = null,
    val contextPercent: Int? = null,
    val contextSource: String? = null,
    val contextEstimated: Boolean? = null,
    val cacheHitPct: Int? = null,
    val cacheRead: Int? = null,
    val cacheWrite: Int? = null,
    val avgLatencyS: Double? = null,
    val avgTps: Double? = null,
    val activeSubagents: Int? = null,
    val devCreditsSpentMicros: Int? = null,
    val costUsd: Double? = null,
    val costStatus: String? = null,
    val planGauge: PlanGauge? = null,
    val cacheWarmUntil: Double? = null,
)

data class PlanGauge(
    val id: String,
    val label: String,
    val usedBp: Int,
    val resetsAtMs: Int? = null,
)

// ── session.list — CanonicalListResult ────────────────────────────────────────────────────────

data class CanonicalListResult(
    val sessions: List<CanonicalSessionListRow>,
    /** "stored" | "live" */
    val scope: String,
    val nextCursor: String? = null,
)

data class CanonicalSessionListRow(
    val sessionId: String,
    val id: String,
    val title: String,
    /** REQUIRED, nullable */
    val source: String?,
    /** REQUIRED, nullable */
    val startedAt: Double?,
    val messageCount: Int,
    val running: Boolean,
    val model: String? = null,
    val resolvedId: String? = null,
    val rootTitle: String? = null,
    // Picker fields: present only when params.picker = true
    val preview: String? = null,
    val lastReply: String? = null,
    val cwd: String? = null,
    val gitBranch: String? = null,
    val workspace: String? = null,
    val lastActiveAt: Double? = null,
    val pinned: Boolean? = null,
)

// ── config.set — ConfigSetResult ──────────────────────────────────────────────────────────────

data class ConfigSetResult(
    /** Canonical owners always answer with the requested key; defaulted for minimal/legacy acks. */
    val key: String = "",
    /**
     * Union in contract: str | bool | null. JSON string for most keys; JSON boolean for display
     * toggles (`density`/`battery`/`timestamps`/`daybreak`/`voice.voice_chat_mode`); null when no
     * value is reported. Read via `JsonPrimitive.content` / `.booleanOrNull`.
     */
    val value: JsonElement? = null,
    val warning: String? = null,
    val confirmRequired: Boolean? = null,
    val confirmMessage: String? = null,
    val scope: String? = null,
    val deferred: Boolean? = null,
    val toolProgress: String? = null,
    val cwd: String? = null,
    val branch: String? = null,
    val historyReset: Boolean? = null,
    val info: SessionLiveInfo? = null,
    /**
     * Legacy model-switch reply extras: the standalone `config.set key="model"` handler answers
     * with the resolved provider/model alongside `key`/`value`, and the app labels the switch from
     * them. They are not part of the canonical result model but arrive verbatim on the wire.
     */
    val provider: String? = null,
    val model: String? = null,
)

data class SessionLiveInfo(
    val model: String = "",
    val provider: String = "",
    val reasoningEffort: String = "",
    val reasoningEffortWire: String = "",
    val serviceTier: String = "",
    val fast: Boolean = false,
    val yolo: Boolean = false,
    val approvalMode: String = "manual",
    val tools: Map<String, List<String>> = emptyMap(),
    val skills: Map<String, List<String>> = emptyMap(),
    val cwd: String = "",
    val branch: String? = null,
    val project: ProjectRef? = null,
    val terminalBackend: String = "",
    val personality: String = "",
    val running: Boolean = false,
    val turnStartedAt: Double? = null,
    val title: String = "",
    val storedSessionId: String = "",
    /** Union in contract: int | str | null */
    val desktopContract: JsonElement? = null,
    val version: String = "",
    val releaseDate: String = "",
    val updateBehind: JsonElement? = null,
    val updateCommand: String = "",
    val usage: Usage? = null,
    val profileName: String? = null,
    val mcpServers: List<McpServerStatus> = emptyList(),
    val systemPrompt: String? = null,
    val credentialWarning: String? = null,
    val lazy: Boolean? = null,
)
