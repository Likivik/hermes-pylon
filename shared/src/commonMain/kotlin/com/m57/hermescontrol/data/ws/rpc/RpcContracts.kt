package com.m57.hermescontrol.data.ws.rpc

import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.data.ws.CommandCatalog
import com.m57.hermescontrol.data.ws.CommandCategory
import com.m57.hermescontrol.data.ws.WsMethods
import com.m57.hermescontrol.data.ws.rpc.generated.ClientCapabilitiesParams
import com.m57.hermescontrol.data.ws.rpc.generated.ClientCapabilitiesResult
import com.m57.hermescontrol.data.ws.rpc.generated.GeneratedWsContracts
import com.m57.hermescontrol.data.ws.toContractElement
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import com.m57.hermescontrol.data.ws.rpc.generated.CommandDispatchParams as WireCommandDispatchParams
import com.m57.hermescontrol.data.ws.rpc.generated.CommandsCatalogParams as WireCommandsCatalogParams
import com.m57.hermescontrol.data.ws.rpc.generated.CommandsCatalogResult as WireCommandsCatalogResult
import com.m57.hermescontrol.data.ws.rpc.generated.FileAttachParams as WireFileAttachParams
import com.m57.hermescontrol.data.ws.rpc.generated.ImageAttachBytesParams as WireImageAttachBytesParams
import com.m57.hermescontrol.data.ws.rpc.generated.SlashExecParams as WireSlashExecParams

/**
 * One gateway verb, declared once: its wire name plus the typed params and result it speaks.
 *
 * Params are encoded from the typed [P] — never hand-assembled at a call site — so an unknown or
 * missing key is a compile error here instead of a `4001 invalid_params` at runtime. The gateway's
 * canonical dispatcher refuses both unknown and missing keys (`contracts/registry.py`).
 */
class RpcEndpoint<P, R>(
    val method: String,
    internal val paramsSerializer: KSerializer<P>,
    internal val resultSerializer: KSerializer<R>,
    internal val emittedParamFields: Set<String>? = null,
) {
    internal val paramsDescriptor get() = paramsSerializer.descriptor
    internal val resultDescriptor get() = resultSerializer.descriptor

    /**
     * Encode typed params to the JSON-RPC params map. Null fields are dropped rather than sent as
     * `null`: the gateway's canonical contracts are `extra="forbid"` with typed (non-nullable)
     * fields, and an explicit null for a required int fails validation the same as a wrong value.
     *
     */
    fun encodeParams(params: P): Map<String, JsonElement> {
        val element = HermesJson.wire.encodeToJsonElement(paramsSerializer, params)
        val obj = element as? JsonObject ?: return emptyMap()
        return obj.mapNotNull { (key, value) -> if (value is JsonNull) null else key to value }.toMap()
    }

    /** Decode a JSON-RPC `result` payload, or null when the wire value is absent or null. */
    fun decodeResult(result: Any?): R? {
        val element = result.toContractElement()
        if (element is JsonNull) return null
        return HermesJson.wire.decodeFromJsonElement(resultSerializer, element)
    }
}

// ── Correction verbs (`session.redirect`, `session.steer`) ─────────────────────────────────────

data class CorrectionParams(
    val sessionId: String,
    val text: String,
    /**
     * The turn's execution generation. Required by the gateway's canonical contract for redirect
     * and steer (`4001 invalid_params` without it); callers without a known generation must send
     * a plain prompt instead, so this field is non-null and never omitted from the wire.
     */
    val executionGeneration: Int,
)

data class CorrectionAck(
    val status: String,
    val text: String = "",
    val executionGeneration: Int? = null,
)

data class PromptSubmitParams(
    val sessionId: String,
    val text: String,
    /** Client-generated idempotency key; the live gateway (1.0.8) rejects prompt.submit without it (4001). */
    val submissionId: String,
    /** Only present when true: ask the gateway to queue behind a running turn. */
    val queued: Boolean? = null,
)

/** Session reads and lifecycle: `session.resume`, `session.list`, `session.create`. */
data class SessionResumeParams(
    val sessionId: String,
    /** Skip the transcript when the caller only needs the runtime id or a rename ack. */
    val omitMessages: Boolean? = null,
    val profile: String? = null,
)

data class SessionCreateParams(
    /** Origin hint; the desktop app identifies itself. */
    val source: String? = null,
    val profile: String? = null,
)

/**
 * Typed `session.events.since` params. `replay_epoch` is the **per-session** epoch from the
 * session snapshot/replay frames, never `gateway.ready`'s process epoch; it is non-null and
 * non-optional so a replay request without a per-session epoch is unrepresentable on the wire.
 */
data class SessionEventsSinceParams(
    val sessionId: String,
    val replayEpoch: String,
    val lastSeen: Int,
)

data class SessionListParams(
    val profile: String? = null,
)

/** `config.set`: one typed envelope for every per-session/global setting write. */
data class ConfigSetParams(
    val key: String,
    /** Values vary by key (model spec string, reasoning level, booleans); JSON type is the contract. */
    val value: JsonElement,
    val sessionId: String? = null,
    /** Only present when true: the user accepted an expensive-model warning. */
    val confirmExpensiveModel: Boolean? = null,
    val profile: String? = null,
    val scope: String? = null,
)

// ── Legacy session mutations ──────────────────────────────────────────────
// The installed gateway registers these in the legacy registry (not the canonical one), so their
// params models are the legacy shapes: required ids plus optional fields, extra keys tolerated.

data class SessionDeleteParams(
    val sessionId: String,
    val profile: String? = null,
)

data class SessionBranchParams(
    val sessionId: String,
    val name: String? = null,
    val profile: String? = null,
)

data class SessionTitleParams(
    val sessionId: String,
    val title: String? = null,
    val profile: String? = null,
)

data class SessionCloseParams(
    val sessionId: String,
    val profile: String? = null,
)

data class SessionActiveListParams(
    val currentSessionId: String? = null,
    val profile: String? = null,
)

/** `projects.tree`: the server-owned project rail overview, page size per project. */
data class ProjectsTreeParams(
    val perProjectLimit: Int? = null,
)

/** `projects.project_sessions`: one hydrated project page for cursor drill-in. */
data class ProjectsProjectSessionsParams(
    val projectId: String,
    val limit: Int? = null,
    val cursor: String? = null,
)

data class InterruptParams(
    val sessionId: String,
    /**
     * The turn generation to stop. Required: the live gateway refuses `session.interrupt` without
     * it as `stale_generation`, so callers with no known generation must not send the verb.
     */
    val executionGeneration: Int,
    /** A person's Stop holds the queued input; send-now omits it. */
    val holdQueue: Boolean? = null,
)

/** The wire keys an endpoint's params serializer can emit, for contract-drift checks. */
internal fun RpcEndpoint<*, *>.paramFieldNames(): Set<String> =
    emittedParamFields
        ?: (0 until paramsSerializer.descriptor.elementsCount)
            .map { paramsSerializer.descriptor.getElementName(it) }
            .toSet()

/**
 * Canonical approval answer. The gateway identifies the prompt by `prompt_id` from the
 * `approval.request` event and requires the turn's `execution_generation`; a missing prompt or a
 * stale generation is refused, never replayed.
 */
data class ApprovalRespondParams(
    val sessionId: String,
    val executionGeneration: Int,
    val promptId: String,
    val choice: String,
)

/** Canonical clarify answer; same identity rule as approval, with a free-text `answer`. */
data class ClarifyRespondParams(
    val sessionId: String,
    val executionGeneration: Int,
    val promptId: String,
    val answer: String,
)

data class PromptResponseResult(
    val status: String,
    val promptId: String? = null,
)

/** Every typed gateway verb this client speaks. Add new verbs here, never as raw param maps. */
object WsContracts {
    val clientCapabilities: RpcEndpoint<ClientCapabilitiesParams, ClientCapabilitiesResult> =
        GeneratedWsContracts.clientCapabilities

    val promptSubmit =
        mappedRawEndpoint(
            GeneratedWsContracts.promptSubmit,
            { params: PromptSubmitParams -> params.toWire() },
            paramFields = setOf("session_id", "text", "submission_id", "queued"),
        )

    val sessionInterrupt =
        mappedRawEndpoint(
            GeneratedWsContracts.sessionInterrupt,
            { params: InterruptParams -> params.toWire() },
            paramFields = setOf("session_id", "execution_generation", "hold_queue"),
        )

    val sessionRedirect =
        mappedEndpoint(
            GeneratedWsContracts.sessionRedirect,
            { params: CorrectionParams -> params.toWire() },
            { result -> result.toDomain() },
            paramFields = setOf("session_id", "text", "execution_generation"),
        )

    val sessionSteer =
        mappedEndpoint(
            GeneratedWsContracts.sessionSteer,
            { params: CorrectionParams -> params.toWire() },
            { result -> result.toDomain() },
            paramFields = setOf("session_id", "text", "execution_generation"),
        )

    val clarifyRespond = clarifyRespondEndpoint()

    val approvalRespond =
        mappedEndpoint(
            GeneratedWsContracts.approvalRespond,
            { params: ApprovalRespondParams -> params.toWire() },
            { result -> result.toDomain() },
            paramFields = setOf("session_id", "execution_generation", "prompt_id", "choice"),
        )

    val sessionResume =
        mappedEndpoint(
            GeneratedWsContracts.sessionResume,
            { params: SessionResumeParams -> params.toWire() },
            { result -> result.toDomain() },
            paramFields = setOf("session_id", "omit_messages", "profile"),
        )

    val sessionCreate =
        mappedEndpoint(
            GeneratedWsContracts.sessionCreate,
            { params: SessionCreateParams -> params.toWire() },
            { result -> result.toDomain() },
            paramFields = setOf("source", "profile"),
        )

    val sessionEventsSince =
        mappedEndpoint(
            GeneratedWsContracts.sessionEventsSince,
            { params: SessionEventsSinceParams -> params.toWire() },
            { result -> result.toDomain() },
            paramFields = setOf("session_id", "replay_epoch", "last_seen"),
        )

    val sessionList =
        mappedEndpoint(
            GeneratedWsContracts.sessionList,
            { params: SessionListParams -> params.toWire() },
            { result -> result.toDomain() },
            paramFields = setOf("profile"),
        )

    val configSet =
        mappedEndpoint(
            GeneratedWsContracts.configSet,
            { params: ConfigSetParams -> params.toWire() },
            { result -> result.toDomain() },
            paramFields =
                setOf(
                    "key",
                    "value",
                    "session_id",
                    "confirm_expensive_model",
                    "profile",
                    "scope",
                ),
        )

    val sessionDelete =
        mappedRawEndpoint(
            GeneratedWsContracts.sessionDelete,
            { params: SessionDeleteParams -> params.toWire() },
            paramFields = setOf("session_id", "profile"),
        )

    val sessionBranch =
        mappedRawEndpoint(
            GeneratedWsContracts.sessionBranch,
            { params: SessionBranchParams -> params.toWire() },
            paramFields = setOf("session_id", "name", "profile"),
        )

    val sessionTitle =
        mappedRawEndpoint(
            GeneratedWsContracts.sessionTitle,
            { params: SessionTitleParams -> params.toWire() },
            paramFields = setOf("session_id", "title", "profile"),
        )

    val sessionClose =
        mappedRawEndpoint(
            GeneratedWsContracts.sessionClose,
            { params: SessionCloseParams -> params.toWire() },
            paramFields = setOf("session_id", "profile"),
        )

    val sessionActiveList =
        mappedRawEndpoint(
            GeneratedWsContracts.sessionActiveList,
            { params: SessionActiveListParams -> params.toWire() },
            paramFields = setOf("current_session_id", "profile"),
        )

    val sessionContextBreakdown = GeneratedWsContracts.sessionContextBreakdown

    val sessionCompress = GeneratedWsContracts.sessionCompress

    val rollbackList = GeneratedWsContracts.rollbackList

    val rollbackDiff = GeneratedWsContracts.rollbackDiff

    val rollbackRestore = GeneratedWsContracts.rollbackRestore

    val skillsReload = GeneratedWsContracts.skillsReload

    val projectsTree =
        mappedEndpoint(
            GeneratedWsContracts.projectsTree,
            { params: ProjectsTreeParams -> params.toWire() },
            { result -> result.toDomain() },
            paramFields = setOf("per_project_limit"),
        )

    val projectsProjectSessions =
        mappedEndpoint(
            GeneratedWsContracts.projectsProjectSessions,
            { params: ProjectsProjectSessionsParams -> params.toWire() },
            { result -> result.toDomain() },
            paramFields = setOf("project_id", "limit", "cursor"),
        )

    // ── Billing ──────────────────────────────────────────────────────────────

    val subscriptionState = GeneratedWsContracts.subscriptionState

    val subscriptionPreview = GeneratedWsContracts.subscriptionPreview

    val subscriptionChange = GeneratedWsContracts.subscriptionChange

    val subscriptionResume = GeneratedWsContracts.subscriptionResume

    val subscriptionUpgrade = GeneratedWsContracts.subscriptionUpgrade

    val usageBars = GeneratedWsContracts.usageBars

    // ── Processes ────────────────────────────────────────────────────────────

    val processList = GeneratedWsContracts.processList

    val processKill = GeneratedWsContracts.processKill

    // ── Slash commands / config ──────────────────────────────────────────────

    val commandsCatalog =
        mappedEndpoint(
            GeneratedWsContracts.commandsCatalog,
            { params: WireCommandsCatalogParams -> params },
            WireCommandsCatalogResult::toCommandCatalog,
            paramFields = setOf("session_id", "profile"),
        )

    val commandDispatch =
        mappedRawEndpoint(
            GeneratedWsContracts.commandDispatch,
            { params: WireCommandDispatchParams -> params },
            paramFields = setOf("name", "arg", "session_id", "profile"),
        )

    val slashExec =
        mappedRawEndpoint(
            GeneratedWsContracts.slashExec,
            { params: WireSlashExecParams -> params },
            paramFields = setOf("session_id", "command", "profile", "ask_owner"),
        )

    // ── Slash completion / subagent control ──────────────────────────────────

    val completeSlash = GeneratedWsContracts.completeSlash

    val subagentList = GeneratedWsContracts.subagentList

    val subagentSteer = GeneratedWsContracts.subagentSteer

    val subagentInterrupt = GeneratedWsContracts.subagentInterrupt

    // ── Attachments ──────────────────────────────────────────────────────────

    val imageAttachBytes =
        mappedRawEndpoint(
            GeneratedWsContracts.imageAttachBytes,
            { params: WireImageAttachBytesParams -> params },
            paramFields = setOf("session_id", "profile", "content_base64", "data", "filename", "ext"),
        )

    val fileAttach =
        mappedRawEndpoint(
            GeneratedWsContracts.fileAttach,
            { params: WireFileAttachParams -> params },
            paramFields = setOf("session_id", "profile", "path", "data_url", "name", "staged_upload"),
        )

    // ── Connectors ───────────────────────────────────────────────────────────

    val connectorsAccounts = GeneratedWsContracts.connectorsAccounts

    val connectorsAccountsRemove = GeneratedWsContracts.connectorsAccountsRemove

    val connectorsAccountsRename = GeneratedWsContracts.connectorsAccountsRename

    val connectorsCatalog = GeneratedWsContracts.connectorsCatalog

    val connectorsConnect = GeneratedWsContracts.connectorsConnect

    val connectorsList = GeneratedWsContracts.connectorsList

    val connectorsOperationStatus = GeneratedWsContracts.connectorsOperationStatus

    /** Every declared endpoint; the contract-drift test walks this. */
    val all: List<RpcEndpoint<*, *>> =
        listOf(
            promptSubmit,
            sessionInterrupt,
            sessionRedirect,
            sessionSteer,
            clarifyRespond,
            approvalRespond,
            sessionResume,
            sessionCreate,
            sessionEventsSince,
            sessionList,
            configSet,
            sessionDelete,
            sessionBranch,
            sessionTitle,
            sessionClose,
            sessionActiveList,
            projectsTree,
            projectsProjectSessions,
            subscriptionState,
            subscriptionPreview,
            subscriptionChange,
            subscriptionResume,
            subscriptionUpgrade,
            usageBars,
            processList,
            processKill,
            commandsCatalog,
            commandDispatch,
            slashExec,
            completeSlash,
            subagentList,
            subagentSteer,
            subagentInterrupt,
            imageAttachBytes,
            fileAttach,
            connectorsAccounts,
            connectorsAccountsRemove,
            connectorsAccountsRename,
            connectorsCatalog,
            connectorsConnect,
            connectorsList,
            connectorsOperationStatus,
            // session.context_breakdown / session.compress / rollback.* / skills.reload
            // stay OUT of this drift-checked list: the runtime gateway registry that
            // generates the fixture does not declare them yet (they exist only in the
            // generated contract models). Call sites still use the typed WsContracts
            // entries above.
        )
}

private fun WireCommandsCatalogResult.toCommandCatalog(): CommandCatalog =
    CommandCatalog(
        pairs = pairs ?: emptyList(),
        sub = sub ?: emptyMap(),
        canon = canon ?: emptyMap(),
        categories =
            categories?.map { category ->
                CommandCategory(
                    name = category.name,
                    pairs = category.pairs ?: emptyList(),
                )
            } ?: emptyList(),
        skillCount = skillCount.toDouble(),
        warning = warning,
    )

// ── Refusals and the policy table ──────────────────────────────────────────────────────────────

/** Numeric JSON-RPC / gateway refusal codes this client keys behaviour on. */
object RpcCodes {
    /** Canonical dispatcher refused params (unknown or missing key) — client/backend out of sync. */
    const val INVALID_PARAMS = 4001

    /** The gateway reached a handler that refused the params. */
    const val HANDLER_INVALID_PARAMS = 4000

    /** Running agent cannot accept an active-turn redirect or steer. */
    const val CORRECTION_UNSUPPORTED = 4010
}

/** A gateway refusal, kept as a value: callers branch on it, it never throws. */
data class RpcRefusal(
    val code: Int,
    val message: String,
    val data: JsonElement? = null,
) {
    val reason: String?
        get() = ((data as? JsonObject)?.get("reason") as? JsonPrimitive)?.content
}

/** What the UI should do when a verb is refused with a given code. */
enum class RpcPolicyAction {
    /**
     * Resend the parked text as a plain `prompt.submit` instead of surfacing an error — the user's
     * text is never discarded. Applies to correction verbs only.
     */
    FallbackPrompt,

    /** Surface the refusal to the user as an error banner. */
    Surface,
}

/**
 * The single policy table for gateway refusals: `(method, code)` → action.
 *
 * Only correction verbs fall back to a plain prompt. A `4001`/`4000` on `prompt.submit` or an
 * approval means something else is wrong and must surface — silently resending those would hide
 * the real bug and risk double-delivery.
 */
object RpcErrorPolicy {
    private val CORRECTION_METHODS =
        setOf(WsMethods.SESSION_REDIRECT, WsMethods.SESSION_STEER)

    private val CORRECTION_FALLBACK_CODES =
        setOf(
            RpcCodes.CORRECTION_UNSUPPORTED,
            RpcCodes.INVALID_PARAMS,
            RpcCodes.HANDLER_INVALID_PARAMS,
        )

    fun actionFor(
        method: String,
        code: Int?,
    ): RpcPolicyAction {
        if (method in CORRECTION_METHODS && code in CORRECTION_FALLBACK_CODES) {
            return RpcPolicyAction.FallbackPrompt
        }
        return RpcPolicyAction.Surface
    }
}
