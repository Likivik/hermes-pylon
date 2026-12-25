package com.m57.hermescontrol.data.ws.rpc

import com.m57.hermescontrol.data.remote.HermesJson
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.m57.hermescontrol.data.ws.rpc.generated.ApprovalRespondParams as WireApprovalRespondParams
import com.m57.hermescontrol.data.ws.rpc.generated.CanonicalClientLabel as WireCanonicalClientLabel
import com.m57.hermescontrol.data.ws.rpc.generated.CanonicalListResult as WireCanonicalListResult
import com.m57.hermescontrol.data.ws.rpc.generated.CanonicalPendingAdmission as WireCanonicalPendingAdmission
import com.m57.hermescontrol.data.ws.rpc.generated.CanonicalPendingPrompt as WireCanonicalPendingPrompt
import com.m57.hermescontrol.data.ws.rpc.generated.CanonicalReplayEvent as WireCanonicalReplayEvent
import com.m57.hermescontrol.data.ws.rpc.generated.CanonicalSessionListRow as WireCanonicalSessionListRow
import com.m57.hermescontrol.data.ws.rpc.generated.CanonicalSessionRef as WireCanonicalSessionRef
import com.m57.hermescontrol.data.ws.rpc.generated.CanonicalSnapshot as WireCanonicalSnapshot
import com.m57.hermescontrol.data.ws.rpc.generated.CanonicalSnapshotInfo as WireCanonicalSnapshotInfo
import com.m57.hermescontrol.data.ws.rpc.generated.CatalogApproved as WireCatalogApproved
import com.m57.hermescontrol.data.ws.rpc.generated.CatalogScan as WireCatalogScan
import com.m57.hermescontrol.data.ws.rpc.generated.CatalogServerError as WireCatalogServerError
import com.m57.hermescontrol.data.ws.rpc.generated.ClarifyRespondParams as WireClarifyRespondParams
import com.m57.hermescontrol.data.ws.rpc.generated.ConfigSetParams as WireConfigSetParams
import com.m57.hermescontrol.data.ws.rpc.generated.ConfigSetResult as WireConfigSetResult
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectionDisplay as WireConnectionDisplay
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectionOperationTarget as WireConnectionOperationTarget
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectionRequestPayload as WireConnectionRequestPayload
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectionTargetEnvField as WireConnectionTargetEnvField
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectionTargetLaunch as WireConnectionTargetLaunch
import com.m57.hermescontrol.data.ws.rpc.generated.McpServerStatus as WireMcpServerStatus
import com.m57.hermescontrol.data.ws.rpc.generated.OpenRequestEntry as WireOpenRequestEntry
import com.m57.hermescontrol.data.ws.rpc.generated.PlanGauge as WirePlanGauge
import com.m57.hermescontrol.data.ws.rpc.generated.ProjectRef as WireProjectRef
import com.m57.hermescontrol.data.ws.rpc.generated.PromptResponseResult as WirePromptResponseResult
import com.m57.hermescontrol.data.ws.rpc.generated.PromptSubmitParams as WirePromptSubmitParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionActiveListParams as WireSessionActiveListParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionBranchParams as WireSessionBranchParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionCloseParams as WireSessionCloseParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionCorrectionParams as WireSessionCorrectionParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionCorrectionResult as WireSessionCorrectionResult
import com.m57.hermescontrol.data.ws.rpc.generated.SessionCreateParams as WireSessionCreateParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionDeleteParams as WireSessionDeleteParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionEventsSinceParams as WireSessionEventsSinceParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionEventsSinceResult as WireSessionEventsSinceResult
import com.m57.hermescontrol.data.ws.rpc.generated.SessionInterruptParams as WireSessionInterruptParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionListParams as WireSessionListParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionLiveInfo as WireSessionLiveInfo
import com.m57.hermescontrol.data.ws.rpc.generated.SessionResumeParams as WireSessionResumeParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionTitleParams as WireSessionTitleParams
import com.m57.hermescontrol.data.ws.rpc.generated.TodoState as WireTodoState
import com.m57.hermescontrol.data.ws.rpc.generated.ToolLabel as WireToolLabel
import com.m57.hermescontrol.data.ws.rpc.generated.TranscriptMessage as WireTranscriptMessage
import com.m57.hermescontrol.data.ws.rpc.generated.Usage as WireUsage

/** Explicit generated-wire -> hand-written WS domain mappings. */
internal fun WireCanonicalClientLabel.toDomain(): CanonicalClientLabel {
    val wire = this
    return CanonicalClientLabel(
        name = wire.name,
        version = wire.version,
        kind = wire.kind,
    )
}

internal fun WireCanonicalListResult.toDomain(): CanonicalListResult {
    val wire = this
    return CanonicalListResult(
        sessions = wire.sessions.map { it.toDomain() },
        scope = wire.scope,
        nextCursor = wire.nextCursor,
    )
}

internal fun WireCanonicalPendingAdmission.toDomain(): CanonicalPendingAdmission {
    val wire = this
    return CanonicalPendingAdmission(
        admissionId = wire.admissionId,
        ref = wire.ref.toDomain(),
        sequence = wire.sequence.toInt(),
        status = wire.status,
        outcome = wire.outcome,
        authorityEpoch = wire.authorityEpoch.toInt(),
        executionGeneration = wire.executionGeneration?.toInt(),
        inputId = wire.inputId,
        text = wire.text,
        controls = wire.controls,
        steering = wire.steering,
        client = wire.client?.toDomain(),
        automation = wire.automation,
        displayKind = wire.displayKind,
    )
}

internal fun WireCanonicalPendingPrompt.toDomain(): CanonicalPendingPrompt {
    val wire = this
    return CanonicalPendingPrompt(
        kind = wire.kind,
        promptId = wire.promptId,
        executionGeneration = wire.executionGeneration.toInt(),
        choices = wire.choices,
        command = wire.command,
        description = wire.description,
        edit = wire.edit.asJsonMapOrNull(),
        question = wire.question,
        multiSelect = wire.multiSelect,
        timeoutSeconds = wire.timeoutS?.toInt(),
    )
}

internal fun WireCanonicalReplayEvent.toDomain(): CanonicalReplayEvent {
    val wire = this
    return CanonicalReplayEvent(
        type = wire.type,
        sessionId = wire.sessionId,
        payload = wire.payload.asJsonMap(),
        replayEpoch = wire.replayEpoch,
        seq = wire.seq.toInt(),
        authorityEpoch = wire.authorityEpoch?.toInt(),
        executionGeneration = wire.executionGeneration?.toInt(),
        admissionId = wire.admissionId,
    )
}

internal fun WireCanonicalSessionListRow.toDomain(): CanonicalSessionListRow {
    val wire = this
    return CanonicalSessionListRow(
        sessionId = wire.sessionId,
        id = wire.id,
        title = wire.title,
        source = wire.source,
        startedAt = wire.startedAt,
        messageCount = wire.messageCount.toInt(),
        running = wire.running,
        model = wire.model,
        resolvedId = wire.resolvedId,
        rootTitle = wire.rootTitle,
        preview = wire.preview,
        lastReply = wire.lastReply,
        cwd = wire.cwd,
        gitBranch = wire.gitBranch,
        workspace = wire.workspace,
        lastActiveAt = wire.lastActiveAt,
        pinned = wire.pinned,
    )
}

internal fun WireCanonicalSessionRef.toDomain(): CanonicalSessionRef {
    val wire = this
    return CanonicalSessionRef(
        profileId = wire.profileId,
        sessionId = wire.sessionId,
    )
}

internal fun WireCanonicalSnapshot.toDomain(): CanonicalSnapshot {
    val wire = this
    return CanonicalSnapshot(
        sessionId = wire.sessionId,
        storedSessionId = wire.storedSessionId,
        messages = wire.messages.map { it.toDomain() },
        messageCount = wire.messageCount.toInt(),
        running = wire.running,
        authorityEpoch = wire.authorityEpoch.toInt(),
        replayEpoch = wire.replayEpoch,
        lastSequence = wire.lastSequence.toInt(),
        subscriptionId = wire.subscriptionId,
        revision = wire.revision.toInt(),
        executionGeneration = wire.executionGeneration.toInt(),
        pending = wire.pending.map { it.toDomain() },
        prompts = wire.prompts.map { it.toDomain() },
        info = wire.info.toDomain(),
        messagesOmitted = wire.messagesOmitted,
        displayMessages = wire.displayMessages?.map { it.toDomain() },
        queueHeld = wire.queueHeld,
        pendingConnection = wire.pendingConnection?.toDomain(),
        todoState = wire.todoState?.toDomain(),
        openRequests = wire.openRequests?.map { it.toDomain() },
    )
}

internal fun WireCanonicalSnapshotInfo.toDomain(): CanonicalSnapshotInfo {
    val wire = this
    return CanonicalSnapshotInfo(
        desktopProtocol = wire.desktopProtocol,
        provider = wire.provider,
        tools = wire.tools,
        skills = wire.skills,
        mcpServers = wire.mcpServers?.map { it.toDomain() },
        version = wire.version,
        releaseDate = wire.releaseDate,
        updateBehind = wire.updateBehind,
        updateCommand = wire.updateCommand,
        branch = wire.branch,
        project = wire.project?.toDomain(),
        systemPrompt = wire.systemPrompt,
        contextLength = wire.contextLength?.toInt(),
        enabledToolsets = wire.enabledToolsets,
        toolAvailability = wire.toolAvailability.asJsonMapOrNull(),
        toolAvailabilityWarnings = wire.toolAvailabilityWarnings,
        unknownToolsets = wire.unknownToolsets,
        usage = wire.usage?.toDomain(),
        source = wire.source,
        model = wire.model,
        lazy = wire.lazy,
        profileId = wire.profileId,
        profileName = wire.profileName,
        cwd = wire.cwd,
        terminalBackend = wire.terminalBackend,
        editApprovalPolicy = wire.editApprovalPolicy,
        launchRequest = wire.launchRequest.asJsonMapOrNull(),
        client = wire.client?.toDomain(),
        reasoningEffort = wire.reasoningEffort,
        reasoningEffortWire = wire.reasoningEffortWire,
        serviceTier = wire.serviceTier,
        fast = wire.fast,
        title = wire.title,
        archived = wire.archived,
        startedAt = wire.startedAt,
        lastActiveAt = wire.lastActiveAt,
        yolo = wire.yolo,
        approvalMode = wire.approvalMode,
        apiMode = wire.apiMode,
        toolCount = wire.toolCount?.toInt(),
        credentialHint = wire.credentialHint,
        configWarning = wire.configWarning,
    )
}

internal fun WireCatalogApproved.toDomain(): CatalogApproved {
    val wire = this
    return CatalogApproved(
        force = wire.force,
        enable = wire.enable,
        ref = wire.ref,
    )
}

internal fun WireCatalogScan.toDomain(): CatalogScan {
    val wire = this
    return CatalogScan(
        status = enumToWire(wire.status),
        summary = wire.summary,
    )
}

internal fun WireCatalogServerError.toDomain(): CatalogServerError {
    val wire = this
    return CatalogServerError(
        name = wire.name,
        error = wire.error,
    )
}

internal fun WireConfigSetResult.toDomain(): ConfigSetResult {
    val wire = this
    return ConfigSetResult(
        key = (wire.key ?: ""),
        value = wire.value,
        warning = wire.warning,
        confirmRequired = wire.confirmRequired,
        confirmMessage = wire.confirmMessage,
        scope = wire.scope,
        deferred = wire.deferred,
        toolProgress = wire.toolProgress,
        cwd = wire.cwd,
        branch = wire.branch,
        historyReset = wire.historyReset,
        info = wire.info?.toDomain(),
        provider = wire.provider,
        model = wire.model,
    )
}

internal fun WireConnectionDisplay.toDomain(): ConnectionDisplay {
    val wire = this
    return ConnectionDisplay(
        suggested = wire.suggested,
    )
}

internal fun WireConnectionOperationTarget.toDomain(): ConnectionOperationTarget {
    val wire = this
    return ConnectionOperationTarget(
        name = wire.name,
        kind = enumToWire(wire.kind),
        action = enumToWire(wire.action),
        state = enumToWire(wire.state),
        resolved = wire.resolved,
        detail = wire.detail,
        instructions = wire.instructions,
        discoveryError = wire.discoveryError,
        connectUrl = wire.connectUrl,
        connectionId = wire.connectionId,
        alias = wire.alias,
        attempt = wire.attempt,
        requiredEnv = wire.requiredEnv?.map { it.toDomain() },
        launch = wire.launch?.toDomain(),
        tools = wire.tools,
        toolCount = wire.toolCount?.toInt(),
        toolsListing = wire.toolsListing,
        serverInstructions = wire.serverInstructions,
        update = wire.update,
        disabled = wire.disabled,
        removed = wire.removed,
        hint = wire.hint,
        display = wire.display,
        description = wire.description,
        tier = wire.tier?.let { enumToWire(it) },
        platforms = wire.platforms,
        repo = wire.repo,
        sha = wire.sha,
        subdir = wire.subdir,
        scan = wire.scan?.toDomain(),
        requiresHermes = wire.requiresHermes,
        hasDesktopHalf = wire.hasDesktopHalf,
        targetProfile = wire.targetProfile,
        appState = wire.appState?.let { enumToWire(it) },
        skill = wire.skill,
        phase = wire.phase?.let { enumToWire(it) },
        approved = wire.approved?.toDomain(),
        enabled = wire.enabled,
        missingEnv = wire.missingEnv,
        serverErrors = wire.serverErrors?.map { it.toDomain() },
        alreadyInstalled = wire.alreadyInstalled,
        upstreamRepo = wire.upstreamRepo,
    )
}

internal fun WireConnectionRequestPayload.toDomain(): ConnectionRequestPayload {
    val wire = this
    return ConnectionRequestPayload(
        opId = wire.opId,
        seq = wire.seq.toInt(),
        deadlineAt = wire.deadlineAt,
        timeoutSeconds = wire.timeoutSeconds,
        targets = wire.targets.map { it.toDomain() },
        toolCallId = wire.toolCallId,
        display = wire.display?.toDomain(),
    )
}

internal fun WireConnectionTargetEnvField.toDomain(): ConnectionTargetEnvField {
    val wire = this
    return ConnectionTargetEnvField(
        name = wire.name,
        required = wire.required,
        secret = wire.secret,
        default = wire.default,
        prompt = wire.prompt,
    )
}

internal fun WireConnectionTargetLaunch.toDomain(): ConnectionTargetLaunch {
    val wire = this
    return ConnectionTargetLaunch(
        kind = enumToWire(wire.kind),
        target = wire.target,
        env = wire.env,
        cwd = wire.cwd,
        previousTarget = wire.previousTarget,
    )
}

internal fun WireMcpServerStatus.toDomain(): McpServerStatus {
    val wire = this
    return McpServerStatus(
        name = wire.name,
        status = wire.status,
        toolCount = wire.toolCount?.toInt(),
        error = wire.error,
    )
}

internal fun WireOpenRequestEntry.toDomain(): OpenRequestEntry {
    val wire = this
    return OpenRequestEntry(
        id = wire.id,
        method = wire.method,
        params = wire.params.asJsonMap(),
    )
}

internal fun WirePlanGauge.toDomain(): PlanGauge {
    val wire = this
    return PlanGauge(
        id = wire.id,
        label = wire.label,
        usedBp = wire.usedBp.toInt(),
        resetsAtMs = wire.resetsAtMs?.toInt(),
    )
}

internal fun WireProjectRef.toDomain(): ProjectRef {
    val wire = this
    return ProjectRef(
        id = wire.id,
        slug = wire.slug,
        name = wire.name,
        primaryPath = wire.primaryPath,
    )
}

internal fun WireSessionEventsSinceResult.toDomain(): SessionEventsSinceResult {
    val wire = this
    return SessionEventsSinceResult(
        events = wire.events.map { it.toDomain() },
        latestSeq = wire.latestSeq.toInt(),
        truncated = wire.truncated,
        count = wire.count.toInt(),
        epoch = wire.epoch,
        openRequests = wire.openRequests.map { it.toDomain() },
        lastSequence = wire.lastSequence?.toInt(),
        replayEpoch = wire.replayEpoch,
        snapshotRequired = (wire.snapshotRequired ?: false),
    )
}

internal fun WireSessionLiveInfo.toDomain(): SessionLiveInfo {
    val wire = this
    return SessionLiveInfo(
        model = wire.model,
        provider = wire.provider,
        reasoningEffort = wire.reasoningEffort,
        reasoningEffortWire = wire.reasoningEffortWire,
        serviceTier = wire.serviceTier,
        fast = wire.fast,
        yolo = wire.yolo,
        approvalMode = wire.approvalMode,
        tools = (wire.tools ?: emptyMap()),
        skills = (wire.skills ?: emptyMap()),
        cwd = wire.cwd,
        branch = wire.branch,
        project = wire.project?.toDomain(),
        terminalBackend = wire.terminalBackend,
        personality = wire.personality,
        running = wire.running,
        turnStartedAt = wire.turnStartedAt,
        title = wire.title,
        storedSessionId = wire.storedSessionId,
        desktopContract = wire.desktopContract,
        version = wire.version,
        releaseDate = wire.releaseDate,
        updateBehind = wire.updateBehind,
        updateCommand = wire.updateCommand,
        usage = wire.usage?.toDomain(),
        profileName = wire.profileName,
        mcpServers = wire.mcpServers?.map { it.toDomain() } ?: emptyList(),
        systemPrompt = wire.systemPrompt,
        credentialWarning = wire.credentialWarning,
        lazy = wire.lazy,
    )
}

internal fun WireTodoState.toDomain(): TodoState {
    val wire = this
    return TodoState(
        todos = wire.todos.map { it.asJsonMap() },
        revision = wire.revision.toInt(),
    )
}

internal fun WireToolLabel.toDomain(): ToolLabel {
    val wire = this
    return ToolLabel(
        kind = enumToWire(wire.kind),
        app = wire.app,
        action = wire.action,
        emoji = wire.emoji,
        text = wire.text,
        name = wire.name,
        preview = wire.preview,
    )
}

internal fun WireTranscriptMessage.toDomain(): TranscriptMessage {
    val wire = this
    return TranscriptMessage(
        role = wire.role,
        text = wire.text,
        content = wire.content,
        toolCallId = wire.toolCallId,
        timestamp = wire.timestamp,
        rowId = wire.rowId?.toInt(),
        displayKind = wire.displayKind,
        displayMetadata = wire.displayMetadata,
        name = wire.name,
        context = wire.context,
        args = wire.args.asJsonMapOrNull(),
        labels = wire.labels?.map { it.toDomain() },
        reasoning = wire.reasoning,
    )
}

internal fun WireUsage.toDomain(): Usage {
    val wire = this
    return Usage(
        model = wire.model,
        input = wire.input.toInt(),
        output = wire.output.toInt(),
        reasoning = wire.reasoning.toInt(),
        prompt = wire.prompt.toInt(),
        completion = wire.completion.toInt(),
        total = wire.total.toInt(),
        calls = wire.calls.toInt(),
        compressions = wire.compressions?.toInt(),
        contextUsed = wire.contextUsed?.toInt(),
        contextMax = wire.contextMax?.toInt(),
        contextPercent = wire.contextPercent?.toInt(),
        contextSource = wire.contextSource,
        contextEstimated = wire.contextEstimated,
        cacheHitPct = wire.cacheHitPct?.toInt(),
        cacheRead = wire.cacheRead?.toInt(),
        cacheWrite = wire.cacheWrite?.toInt(),
        avgLatencyS = wire.avgLatencyS,
        avgTps = wire.avgTps,
        activeSubagents = wire.activeSubagents?.toInt(),
        devCreditsSpentMicros = wire.devCreditsSpentMicros?.toInt(),
        costUsd = wire.costUsd,
        costStatus = wire.costStatus,
        planGauge = wire.planGauge?.toDomain(),
        cacheWarmUntil = wire.cacheWarmUntil,
    )
}

private inline fun <reified T : Enum<T>> enumToWire(value: T): String =
    HermesJson.instance.encodeToJsonElement(kotlinx.serialization.serializer<T>(), value).jsonPrimitive.content

private fun JsonElement?.asJsonMap(): Map<String, JsonElement> = (this as? JsonObject)?.toMap().orEmpty()

private fun JsonElement?.asJsonMapOrNull(): Map<String, JsonElement>? = (this as? JsonObject)?.toMap()

internal fun WirePromptResponseResult.toDomain(): PromptResponseResult {
    val wire = this
    return PromptResponseResult(status = wire.status, promptId = wire.promptId)
}

internal fun WireSessionCorrectionResult.toDomain(): CorrectionAck {
    val wire = this
    return CorrectionAck(
        status = enumToWire(wire.status),
        text = wire.text,
        executionGeneration = wire.executionGeneration?.toInt(),
    )
}

internal fun PromptSubmitParams.toWire(): WirePromptSubmitParams =
    WirePromptSubmitParams(
        sessionId = sessionId,
        text = text,
        submissionId = submissionId,
        queued = queued,
    )

internal fun InterruptParams.toWire(): WireSessionInterruptParams =
    WireSessionInterruptParams(
        sessionId = sessionId,
        executionGeneration = executionGeneration.toLong(),
        holdQueue = holdQueue,
    )

internal fun CorrectionParams.toWire(): WireSessionCorrectionParams =
    WireSessionCorrectionParams(
        sessionId = sessionId,
        text = text,
        executionGeneration = executionGeneration.toLong(),
    )

internal fun ClarifyRespondParams.toWire(): WireClarifyRespondParams =
    WireClarifyRespondParams(
        sessionId = sessionId,
        executionGeneration = executionGeneration.toLong(),
        promptId = promptId,
        answer = answer,
    )

internal fun ApprovalRespondParams.toWire(): WireApprovalRespondParams =
    WireApprovalRespondParams(
        sessionId = sessionId,
        executionGeneration = executionGeneration.toLong(),
        promptId = promptId,
        choice = choice,
    )

internal fun SessionResumeParams.toWire(): WireSessionResumeParams =
    WireSessionResumeParams(
        sessionId = sessionId,
        profile = profile,
        omitMessages = omitMessages ?: false,
    )

internal fun SessionCreateParams.toWire(): WireSessionCreateParams =
    WireSessionCreateParams(
        source = source,
        profile = profile,
    )

internal fun SessionEventsSinceParams.toWire(): WireSessionEventsSinceParams =
    WireSessionEventsSinceParams(
        sessionId = sessionId,
        lastSeen = lastSeen.toLong(),
        replayEpoch = replayEpoch,
    )

internal fun SessionListParams.toWire(): WireSessionListParams = WireSessionListParams(profile = profile)

internal fun ConfigSetParams.toWire(): WireConfigSetParams =
    WireConfigSetParams(
        key = key,
        value = value,
        sessionId = sessionId,
        scope = scope,
        confirmExpensiveModel = confirmExpensiveModel ?: false,
        profile = profile,
    )

internal fun SessionDeleteParams.toWire(): WireSessionDeleteParams =
    WireSessionDeleteParams(sessionId = sessionId, profile = profile)

internal fun SessionBranchParams.toWire(): WireSessionBranchParams =
    WireSessionBranchParams(sessionId = sessionId, name = name, profile = profile)

internal fun SessionTitleParams.toWire(): WireSessionTitleParams =
    WireSessionTitleParams(sessionId = sessionId, title = title, profile = profile)

internal fun SessionCloseParams.toWire(): WireSessionCloseParams =
    WireSessionCloseParams(sessionId = sessionId, profile = profile)

internal fun SessionActiveListParams.toWire(): WireSessionActiveListParams =
    WireSessionActiveListParams(currentSessionId = currentSessionId, profile = profile)
