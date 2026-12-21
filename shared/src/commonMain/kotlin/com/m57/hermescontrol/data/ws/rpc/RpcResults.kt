package com.m57.hermescontrol.data.ws.rpc

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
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

@Serializable
data class CanonicalSnapshot(
    @SerialName("session_id") val sessionId: String,
    @SerialName("stored_session_id") val storedSessionId: String,
    val messages: List<TranscriptMessage>,
    @SerialName("message_count") val messageCount: Int,
    val running: Boolean,
    @SerialName("authority_epoch") val authorityEpoch: Int,
    @SerialName("replay_epoch") val replayEpoch: String,
    @SerialName("last_sequence") val lastSequence: Int,
    @SerialName("subscription_id") val subscriptionId: String,
    val revision: Int,
    @SerialName("execution_generation") val executionGeneration: Int,
    val pending: List<CanonicalPendingAdmission>,
    val prompts: List<CanonicalPendingPrompt>,
    val info: CanonicalSnapshotInfo,
    @SerialName("messages_omitted") val messagesOmitted: Boolean? = null,
    @SerialName("display_messages") val displayMessages: List<TranscriptMessage>? = null,
    @SerialName("queue_held") val queueHeld: Boolean? = null,
    @SerialName("pending_connection") val pendingConnection: ConnectionRequestPayload? = null,
    @SerialName("todo_state") val todoState: TodoState? = null,
    @SerialName("open_requests") val openRequests: List<OpenRequestEntry>? = null,
)

@Serializable
data class CanonicalSessionRef(
    @SerialName("profile_id") val profileId: String,
    @SerialName("session_id") val sessionId: String,
)

@Serializable
data class CanonicalPendingAdmission(
    @SerialName("admission_id") val admissionId: String,
    val ref: CanonicalSessionRef,
    val sequence: Int,
    /** "queued" | "started" | "unknown" | "terminal" */
    val status: String,
    /** REQUIRED, nullable: "started" | "terminal" | "interrupted" | "cancelled" | ... | null */
    val outcome: String?,
    @SerialName("authority_epoch") val authorityEpoch: Int,
    /** REQUIRED, nullable */
    @SerialName("execution_generation") val executionGeneration: Int?,
    @SerialName("input_id") val inputId: String,
    val text: String,
    /** "steer" | "replace" */
    val controls: List<String>? = null,
    val steering: Boolean? = null,
    val client: CanonicalClientLabel? = null,
    val automation: Boolean? = null,
    /** "hidden" | null */
    @SerialName("display_kind") val displayKind: String? = null,
)

@Serializable
data class CanonicalClientLabel(
    val name: String,
    val version: String? = null,
    /** "desktop" | "webapp" | "tui" | "mobile" | ... */
    val kind: String? = null,
)

@Serializable
data class CanonicalPendingPrompt(
    /** "approval" | "clarify" */
    val kind: String,
    @SerialName("prompt_id") val promptId: String,
    @SerialName("execution_generation") val executionGeneration: Int,
    val choices: List<String>,
    val command: String? = null,
    val description: String? = null,
    val edit: Map<String, JsonElement>? = null,
    val question: String? = null,
    @SerialName("multi_select") val multiSelect: Boolean? = null,
    @SerialName("timeout_s") val timeoutSeconds: Int? = null,
)

@Serializable
data class CanonicalSnapshotInfo(
    /** Literal: "hermes-gateway-v1" */
    @SerialName("desktop_protocol") val desktopProtocol: String,
    val provider: String? = null,
    val tools: Map<String, List<String>>? = null,
    val skills: Map<String, List<String>>? = null,
    @SerialName("mcp_servers") val mcpServers: List<McpServerStatus>? = null,
    val version: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("update_behind") val updateBehind: JsonElement? = null,
    @SerialName("update_command") val updateCommand: String? = null,
    val branch: String? = null,
    val project: ProjectRef? = null,
    @SerialName("system_prompt") val systemPrompt: String? = null,
    @SerialName("context_length") val contextLength: Int? = null,
    @SerialName("enabled_toolsets") val enabledToolsets: List<String>? = null,
    @SerialName("tool_availability") val toolAvailability: Map<String, JsonElement>? = null,
    @SerialName("tool_availability_warnings") val toolAvailabilityWarnings: List<String>? = null,
    @SerialName("unknown_toolsets") val unknownToolsets: List<String>? = null,
    val usage: Usage? = null,
    val source: String? = null,
    val model: String? = null,
    val lazy: Boolean? = null,
    @SerialName("profile_id") val profileId: String? = null,
    @SerialName("profile_name") val profileName: String? = null,
    val cwd: String? = null,
    @SerialName("terminal_backend") val terminalBackend: String? = null,
    /** "ask" | "workspace_session" | "session" | null */
    @SerialName("edit_approval_policy") val editApprovalPolicy: String? = null,
    @SerialName("launch_request") val launchRequest: Map<String, JsonElement>? = null,
    val client: CanonicalClientLabel? = null,
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
    @SerialName("reasoning_effort_wire") val reasoningEffortWire: String? = null,
    @SerialName("service_tier") val serviceTier: String? = null,
    val fast: Boolean? = null,
    val title: String? = null,
    val archived: Boolean? = null,
    @SerialName("started_at") val startedAt: Double? = null,
    @SerialName("last_active_at") val lastActiveAt: Double? = null,
    val yolo: Boolean? = null,
    @SerialName("approval_mode") val approvalMode: String? = null,
    @SerialName("api_mode") val apiMode: String? = null,
    @SerialName("tool_count") val toolCount: Int? = null,
    @SerialName("credential_hint") val credentialHint: String? = null,
    @SerialName("config_warning") val configWarning: String? = null,
)

@Serializable
data class TranscriptMessage(
    val role: String,
    val text: String? = null,
    val content: JsonElement? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
    val timestamp: Double? = null,
    @SerialName("row_id") val rowId: Int? = null,
    @SerialName("display_kind") val displayKind: String? = null,
    @SerialName("display_metadata") val displayMetadata: JsonElement? = null,
    val name: String? = null,
    val context: String? = null,
    val args: Map<String, JsonElement>? = null,
    val labels: List<ToolLabel>? = null,
    val reasoning: String? = null,
)

@Serializable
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

@Serializable
data class TodoState(
    val todos: List<Map<String, JsonElement>>,
    val revision: Int,
)

@Serializable
data class OpenRequestEntry(
    val id: String,
    val method: String,
    val params: Map<String, JsonElement>,
)

@Serializable
data class ConnectionRequestPayload(
    @SerialName("op_id") val opId: String,
    val seq: Int,
    @SerialName("deadline_at") val deadlineAt: Double,
    @SerialName("timeout_seconds") val timeoutSeconds: Double,
    val targets: List<ConnectionOperationTarget>,
    @SerialName("tool_call_id") val toolCallId: String? = null,
    val display: ConnectionDisplay? = null,
)

@Serializable
data class ConnectionDisplay(
    val suggested: List<String>,
)

@Serializable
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
    @SerialName("discovery_error") val discoveryError: String? = null,
    @SerialName("connect_url") val connectUrl: String? = null,
    @SerialName("connection_id") val connectionId: String? = null,
    val alias: String? = null,
    val attempt: String? = null,
    @SerialName("required_env") val requiredEnv: List<ConnectionTargetEnvField>? = null,
    val launch: ConnectionTargetLaunch? = null,
    val tools: List<String>? = null,
    @SerialName("tool_count") val toolCount: Int? = null,
    @SerialName("tools_listing") val toolsListing: String? = null,
    @SerialName("server_instructions") val serverInstructions: String? = null,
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
    @SerialName("requires_hermes") val requiresHermes: String? = null,
    @SerialName("has_desktop_half") val hasDesktopHalf: Boolean? = null,
    @SerialName("target_profile") val targetProfile: String? = null,
    /** "present" | "missing_app" | "app_not_running" | "unknown" | null */
    @SerialName("app_state") val appState: String? = null,
    val skill: String? = null,
    /** "downloading" | "python_packages" | "loading_tools" | null */
    val phase: String? = null,
    val approved: CatalogApproved? = null,
    val enabled: Boolean? = null,
    @SerialName("missing_env") val missingEnv: List<String>? = null,
    @SerialName("server_errors") val serverErrors: List<CatalogServerError>? = null,
    @SerialName("already_installed") val alreadyInstalled: Boolean? = null,
    @SerialName("upstream_repo") val upstreamRepo: String? = null,
)

@Serializable
data class ConnectionTargetEnvField(
    val name: String,
    val required: Boolean,
    val secret: Boolean,
    val default: String,
    val prompt: String? = null,
)

@Serializable
data class ConnectionTargetLaunch(
    /** "remote" | "stdio" */
    val kind: String,
    val target: String,
    val env: List<String>? = null,
    val cwd: String? = null,
    @SerialName("previous_target") val previousTarget: String? = null,
)

@Serializable
data class CatalogScan(
    /** "passed" | "warnings" | "failed" */
    val status: String,
    val summary: String,
)

@Serializable
data class CatalogApproved(
    val force: Boolean,
    val enable: Boolean,
    val ref: String? = null,
)

@Serializable
data class CatalogServerError(
    val name: String,
    val error: String,
)

@Serializable
data class ProjectRef(
    val id: String,
    val slug: String,
    val name: String,
    @SerialName("primary_path") val primaryPath: String? = null,
)

@Serializable
data class McpServerStatus(
    val name: String = "",
    val status: String? = null,
    @SerialName("tool_count") val toolCount: Int? = null,
    val error: String? = null,
)

@Serializable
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
    @SerialName("context_used") val contextUsed: Int? = null,
    @SerialName("context_max") val contextMax: Int? = null,
    @SerialName("context_percent") val contextPercent: Int? = null,
    @SerialName("context_source") val contextSource: String? = null,
    @SerialName("context_estimated") val contextEstimated: Boolean? = null,
    @SerialName("cache_hit_pct") val cacheHitPct: Int? = null,
    @SerialName("cache_read") val cacheRead: Int? = null,
    @SerialName("cache_write") val cacheWrite: Int? = null,
    @SerialName("avg_latency_s") val avgLatencyS: Double? = null,
    @SerialName("avg_tps") val avgTps: Double? = null,
    @SerialName("active_subagents") val activeSubagents: Int? = null,
    @SerialName("dev_credits_spent_micros") val devCreditsSpentMicros: Int? = null,
    @SerialName("cost_usd") val costUsd: Double? = null,
    @SerialName("cost_status") val costStatus: String? = null,
    @SerialName("plan_gauge") val planGauge: PlanGauge? = null,
    @SerialName("cache_warm_until") val cacheWarmUntil: Double? = null,
)

@Serializable
data class PlanGauge(
    val id: String,
    val label: String,
    @SerialName("used_bp") val usedBp: Int,
    @SerialName("resets_at_ms") val resetsAtMs: Int? = null,
)

// ── session.list — CanonicalListResult ────────────────────────────────────────────────────────

@Serializable
data class CanonicalListResult(
    val sessions: List<CanonicalSessionListRow>,
    /** "stored" | "live" */
    val scope: String,
    @SerialName("next_cursor") val nextCursor: String? = null,
)

@Serializable
data class CanonicalSessionListRow(
    @SerialName("session_id") val sessionId: String,
    val id: String,
    val title: String,
    /** REQUIRED, nullable */
    val source: String?,
    /** REQUIRED, nullable */
    @SerialName("started_at") val startedAt: Double?,
    @SerialName("message_count") val messageCount: Int,
    val running: Boolean,
    val model: String? = null,
    @SerialName("resolved_id") val resolvedId: String? = null,
    @SerialName("root_title") val rootTitle: String? = null,
    // Picker fields: present only when params.picker = true
    val preview: String? = null,
    @SerialName("last_reply") val lastReply: String? = null,
    val cwd: String? = null,
    @SerialName("git_branch") val gitBranch: String? = null,
    val workspace: String? = null,
    @SerialName("last_active_at") val lastActiveAt: Double? = null,
    val pinned: Boolean? = null,
)

// ── config.set — ConfigSetResult ──────────────────────────────────────────────────────────────

@Serializable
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
    @SerialName("confirm_required") val confirmRequired: Boolean? = null,
    @SerialName("confirm_message") val confirmMessage: String? = null,
    val scope: String? = null,
    val deferred: Boolean? = null,
    @SerialName("tool_progress") val toolProgress: String? = null,
    val cwd: String? = null,
    val branch: String? = null,
    @SerialName("history_reset") val historyReset: Boolean? = null,
    val info: SessionLiveInfo? = null,
    /**
     * Legacy model-switch reply extras: the standalone `config.set key="model"` handler answers
     * with the resolved provider/model alongside `key`/`value`, and the app labels the switch from
     * them. They are not part of the canonical result model but arrive verbatim on the wire.
     */
    val provider: String? = null,
    val model: String? = null,
)

@Serializable
data class SessionLiveInfo(
    val model: String = "",
    val provider: String = "",
    @SerialName("reasoning_effort") val reasoningEffort: String = "",
    @SerialName("reasoning_effort_wire") val reasoningEffortWire: String = "",
    @SerialName("service_tier") val serviceTier: String = "",
    val fast: Boolean = false,
    val yolo: Boolean = false,
    @SerialName("approval_mode") val approvalMode: String = "manual",
    val tools: Map<String, List<String>> = emptyMap(),
    val skills: Map<String, List<String>> = emptyMap(),
    val cwd: String = "",
    val branch: String? = null,
    val project: ProjectRef? = null,
    @SerialName("terminal_backend") val terminalBackend: String = "",
    val personality: String = "",
    val running: Boolean = false,
    @SerialName("turn_started_at") val turnStartedAt: Double? = null,
    val title: String = "",
    @SerialName("stored_session_id") val storedSessionId: String = "",
    /** Union in contract: int | str | null */
    @SerialName("desktop_contract") val desktopContract: JsonElement? = null,
    val version: String = "",
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("update_behind") val updateBehind: JsonElement? = null,
    @SerialName("update_command") val updateCommand: String = "",
    val usage: Usage? = null,
    @SerialName("profile_name") val profileName: String? = null,
    @SerialName("mcp_servers") val mcpServers: List<McpServerStatus> = emptyList(),
    @SerialName("system_prompt") val systemPrompt: String? = null,
    @SerialName("credential_warning") val credentialWarning: String? = null,
    val lazy: Boolean? = null,
)
