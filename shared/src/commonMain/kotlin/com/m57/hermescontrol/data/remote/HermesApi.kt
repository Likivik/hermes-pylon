package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.edge.GatewayError
import com.m57.hermescontrol.data.edge.GatewayResult
import com.m57.hermescontrol.data.model.AchievementsResponse
import com.m57.hermescontrol.data.model.ActionResponse
import com.m57.hermescontrol.data.model.ActionStatusResponse
import com.m57.hermescontrol.data.model.ActiveProfileResponse
import com.m57.hermescontrol.data.model.AddMcpServerRequest
import com.m57.hermescontrol.data.model.AgentPluginInstallBody
import com.m57.hermescontrol.data.model.AnalyticsResponse
import com.m57.hermescontrol.data.model.AuxiliaryModelsResponse
import com.m57.hermescontrol.data.model.BulkDeleteRequest
import com.m57.hermescontrol.data.model.BulkDeleteResponse
import com.m57.hermescontrol.data.model.CheckpointsResponse
import com.m57.hermescontrol.data.model.ConfigSchemaResponse
import com.m57.hermescontrol.data.model.ConfigUpdateRequest
import com.m57.hermescontrol.data.model.CreateCronJobRequest
import com.m57.hermescontrol.data.model.CreateProfileRequest
import com.m57.hermescontrol.data.model.CreateTaskBody
import com.m57.hermescontrol.data.model.CreateWebhookRequest
import com.m57.hermescontrol.data.model.CredentialPoolResponse
import com.m57.hermescontrol.data.model.CronJob
import com.m57.hermescontrol.data.model.CuratorResponse
import com.m57.hermescontrol.data.model.DebugShareResponse
import com.m57.hermescontrol.data.model.DeleteWebhookResponse
import com.m57.hermescontrol.data.model.DoctorResponse
import com.m57.hermescontrol.data.model.EnvVarConfig
import com.m57.hermescontrol.data.model.EnvVarDeleteRequest
import com.m57.hermescontrol.data.model.EnvVarRevealRequest
import com.m57.hermescontrol.data.model.EnvVarRevealResponse
import com.m57.hermescontrol.data.model.EnvVarUpdate
import com.m57.hermescontrol.data.model.HookResponse
import com.m57.hermescontrol.data.model.KanbanBoardResponse
import com.m57.hermescontrol.data.model.KanbanBoardsResponse
import com.m57.hermescontrol.data.model.KanbanTask
import com.m57.hermescontrol.data.model.LearningGraphResponse
import com.m57.hermescontrol.data.model.LogResponse
import com.m57.hermescontrol.data.model.ManagedDirectoryCreate
import com.m57.hermescontrol.data.model.ManagedFileActionResponse
import com.m57.hermescontrol.data.model.ManagedFileDelete
import com.m57.hermescontrol.data.model.ManagedFileRead
import com.m57.hermescontrol.data.model.ManagedFileUpload
import com.m57.hermescontrol.data.model.ManagedFilesListResponse
import com.m57.hermescontrol.data.model.McpCatalogInstallRequest
import com.m57.hermescontrol.data.model.McpCatalogResponse
import com.m57.hermescontrol.data.model.McpOAuthFlowResponse
import com.m57.hermescontrol.data.model.McpServer
import com.m57.hermescontrol.data.model.McpServerTestResponse
import com.m57.hermescontrol.data.model.McpServerToggleRequest
import com.m57.hermescontrol.data.model.McpServersResponse
import com.m57.hermescontrol.data.model.MemoryResetRequest
import com.m57.hermescontrol.data.model.MemoryResetResponse
import com.m57.hermescontrol.data.model.MemoryResponse
import com.m57.hermescontrol.data.model.MessagingPlatformResponse
import com.m57.hermescontrol.data.model.MessagingPlatformTestResult
import com.m57.hermescontrol.data.model.MessagingPlatformUpdate
import com.m57.hermescontrol.data.model.MoaConfigResponse
import com.m57.hermescontrol.data.model.ModelAssignmentRequest
import com.m57.hermescontrol.data.model.ModelAssignmentResponse
import com.m57.hermescontrol.data.model.ModelInfoResponse
import com.m57.hermescontrol.data.model.ModelOptionsResponse
import com.m57.hermescontrol.data.model.ModelsAnalyticsResponse
import com.m57.hermescontrol.data.model.OAuthPollResponse
import com.m57.hermescontrol.data.model.OAuthProvidersResponse
import com.m57.hermescontrol.data.model.OAuthStartResponse
import com.m57.hermescontrol.data.model.OAuthSubmitRequest
import com.m57.hermescontrol.data.model.OAuthSubmitResponse
import com.m57.hermescontrol.data.model.PluginProvidersPutRequest
import com.m57.hermescontrol.data.model.PluginsHubResponse
import com.m57.hermescontrol.data.model.PortalResponse
import com.m57.hermescontrol.data.model.ProfileSoulResponse
import com.m57.hermescontrol.data.model.ProfilesResponse
import com.m57.hermescontrol.data.model.PruneRequest
import com.m57.hermescontrol.data.model.RawConfigResponse
import com.m57.hermescontrol.data.model.RecentUnlock
import com.m57.hermescontrol.data.model.SaveSkillContentRequest
import com.m57.hermescontrol.data.model.ScanStatus
import com.m57.hermescontrol.data.model.SessionFence
import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionLatestDescendantResponse
import com.m57.hermescontrol.data.model.SessionListResponse
import com.m57.hermescontrol.data.model.SessionMessagesResponse
import com.m57.hermescontrol.data.model.SessionMutationSnapshot
import com.m57.hermescontrol.data.model.SessionRenameRequest
import com.m57.hermescontrol.data.model.SessionSearchResponse
import com.m57.hermescontrol.data.model.SessionStatsResponse
import com.m57.hermescontrol.data.model.SetActiveProfileRequest
import com.m57.hermescontrol.data.model.Skill
import com.m57.hermescontrol.data.model.SkillContentResponse
import com.m57.hermescontrol.data.model.SkillHubInstallRequest
import com.m57.hermescontrol.data.model.SkillHubSearchResponse
import com.m57.hermescontrol.data.model.SkillHubUninstallRequest
import com.m57.hermescontrol.data.model.SkillScanResponse
import com.m57.hermescontrol.data.model.StatusResponse
import com.m57.hermescontrol.data.model.SystemStatsResponse
import com.m57.hermescontrol.data.model.TelegramOnboardingApplyRequest
import com.m57.hermescontrol.data.model.TelegramOnboardingApplyResponse
import com.m57.hermescontrol.data.model.TelegramOnboardingStartRequest
import com.m57.hermescontrol.data.model.TelegramOnboardingStartResponse
import com.m57.hermescontrol.data.model.TelegramOnboardingStatusResponse
import com.m57.hermescontrol.data.model.ToggleSkillRequest
import com.m57.hermescontrol.data.model.Toolset
import com.m57.hermescontrol.data.model.ToolsetToggleRequest
import com.m57.hermescontrol.data.model.UpdateCheckResponse
import com.m57.hermescontrol.data.model.UpdateCronJobRequest
import com.m57.hermescontrol.data.model.UpdateProfileDescriptionRequest
import com.m57.hermescontrol.data.model.UpdateProfileModelRequest
import com.m57.hermescontrol.data.model.UpdateProfileSoulRequest
import com.m57.hermescontrol.data.model.UpdateRawConfigRequest
import com.m57.hermescontrol.data.model.UpdateReceiptResponse
import com.m57.hermescontrol.data.model.WebhookSubscription
import com.m57.hermescontrol.data.model.WebhookToggleSubscriptionRequest
import com.m57.hermescontrol.data.model.WebhooksResponse
import com.m57.hermescontrol.data.model.WebhooksToggleRequest
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlinx.serialization.json.JsonObject

/**
 * Gateway endpoints over the Ktor floor, for targets that cannot use Retrofit.
 *
 * This exists to prove the transport migration is viable: the endpoints here hit
 * the same paths, decode with the same [HermesJson], and expose the same result
 * shape as `HermesApiService`, which stays untouched for Android. [GatewayResponse]
 * mirrors Retrofit's `isSuccessful` / `body()` / `errorBody()` deliberately,
 * because that is what `safeApiCall` and the pinned `HermesApiServiceTest` cases
 * are written against — call sites move without changing.
 *
 * Parities that are easy to get wrong, all asserted in [HermesApiTest]:
 * - request bodies are encoded by [HermesJson], so defaulted fields are omitted:
 *   `BulkDeleteRequest(ids = listOf("session_1"))` encodes to `{"ids":["session_1"]}`.
 * - a malformed body on a 2xx **throws** the bare `SerializationException`, as
 *   Retrofit's converter did (Ktor's wrapping is undone in `decode`).
 * - **session IDs keep their slashes** (issue #468); [ServerBaseUrl.resolve]
 *   concatenates without re-encoding, matching Retrofit's `encoded = true`.
 * - query values are percent-encoded with `%20` for spaces, as OkHttp did, rather
 *   than the `+` some Ktor helpers emit.
 */
@Suppress("TooManyFunctions")
class HermesApi(
    private val client: HttpClient,
    private val baseUrl: ServerBaseUrl,
) : ChatApi {
    private val executor = HttpExecutor(client, baseUrl)

    /**
     * Password login — the one call the app makes before it has a session.
     *
     * Status-only by design: the call site switches on 401 and 403 to explain the failure and never reads a body,
     * and this route answers errors with FastAPI's `{"detail": ...}` shape, which a typed decode would throw on.
     *
     * It is here rather than in `GatewayConnection` so the base-URL join, the JSON content type and the body handling are
     * the same code path as every other call. What it adds is the timeout: login is the one place where hanging is
     * worse than failing, so it carries its own.
     *
     * It must never travel through `safeApiCall`: there a 401 means "session expired" and forces a sign-out,
     * while for login a 401 means "wrong password". The 401 fork is caller-classified: this response's
     * [GatewayResponse.error] is a `GatewayError.Refused(401, ...)`, and
     * [GatewayResponse.authFailure] with [HttpAuthContext.Login] says [HttpAuthFailure.WrongPassword].
     */
    suspend fun loginWithPassword(
        jsonBody: String,
        timeoutMillis: Long = 10_000,
    ): GatewayResponse<Unit> = executor.postRawJsonUnit("auth/password-login", jsonBody, timeoutMillis)

    // ── plugins / status ──────────────────────────────────────────────────
    suspend fun getStatus(): GatewayResponse<StatusResponse> = executor.get("api/status")

    suspend fun getSkills(): GatewayResponse<List<Skill>> = executor.get("api/skills")

    // ── sessions ──────────────────────────────────────────────────────────
    override suspend fun getSessions(
        limit: Int,
        offset: Int,
        order: String,
        source: String?,
        excludeSources: String?,
        profile: String?,
    ): GatewayResponse<SessionListResponse> =
        executor.get(
            queryPath(
                "api/sessions",
                "limit" to limit.toString(),
                "offset" to offset.toString(),
                "order" to order,
                "source" to source,
                "exclude_sources" to excludeSources,
                "profile" to profile,
            ),
        )

    override suspend fun getSession(sessionId: String): GatewayResponse<SessionInfo> =
        executor.get(sessionPath(sessionId))

    override suspend fun getSessionMutationSnapshot(
        sessionId: String,
        profile: String?,
    ): GatewayResponse<SessionMutationSnapshot> =
        executor.get(queryPath("${sessionPath(sessionId)}/mutation-snapshot", "profile" to profile))

    suspend fun getSessionLatestDescendant(sessionId: String): GatewayResponse<SessionLatestDescendantResponse> =
        executor.get("${sessionPath(sessionId)}/latest-descendant")

    suspend fun searchSessions(
        q: String,
        profile: String? = null,
        source: String? = null,
        excludeSources: String? = null,
    ): GatewayResponse<SessionSearchResponse> =
        executor.get(
            queryPath(
                "api/sessions/search",
                "q" to q,
                "profile" to profile,
                "source" to source,
                "exclude_sources" to excludeSources,
            ),
        )

    override suspend fun getSessionMessages(
        sessionId: String,
        limit: Int?,
        offset: Int,
        includeCompacted: Boolean?,
        order: String?,
    ): GatewayResponse<SessionMessagesResponse> =
        executor.get(
            queryPath(
                "${sessionPath(sessionId)}/messages",
                "limit" to limit?.toString(),
                "offset" to offset.toString(),
                "include_compacted" to includeCompacted?.toString(),
                "order" to order,
            ),
        )

    suspend fun getSessionStats(): GatewayResponse<SessionStatsResponse> = executor.get("api/sessions/stats")

    /**
     * Rename or flag a session.
     *
     * PATCH, not PUT `/rename`: the gateway exposes one mutation route per session
     * (`web_routers/sessions.py:933`) and it requires the fence carried in [body].
     */
    override suspend fun renameSession(
        sessionId: String,
        body: SessionRenameRequest,
    ): GatewayResponse<Unit> = executor.patchUnit(sessionPath(sessionId), body)

    /**
     * Delete one session. The fence travels as query parameters on this route
     * (`web_routers/sessions.py:853`); without it the gateway answers 409.
     */
    suspend fun deleteSession(
        sessionId: String,
        fence: SessionFence,
        profile: String? = null,
    ): GatewayResponse<Unit> =
        executor.deleteUnit(
            queryPath(
                sessionPath(sessionId),
                "profile" to profile,
                "request_id" to fence.requestId,
                "expected_revision" to fence.revision?.toString(),
                "expected_generation" to fence.generation?.toString(),
            ),
        )

    /**
     * The profile this gateway process serves: `current` when the gateway reports it,
     * `active` otherwise. Mutations must name it — an omitted profile on a
     * multi-profile host is a 400, not a default.
     */
    suspend fun activeProfileName(): String? {
        val response = getActiveProfile()
        val body = response.body() ?: return null
        return body.current ?: body.active
    }

    suspend fun pruneSessions(body: PruneRequest): GatewayResponse<Unit> = executor.postUnit("api/sessions/prune", body)

    suspend fun bulkDeleteSessions(request: BulkDeleteRequest): GatewayResponse<BulkDeleteResponse> =
        executor.post("api/sessions/bulk-delete", request)

    // ── cron jobs ─────────────────────────────────────────────────────────
    suspend fun getCronJobs(): GatewayResponse<List<CronJob>> = executor.get("api/cron/jobs")

    suspend fun getCronJob(id: String): GatewayResponse<CronJob> = executor.get("api/cron/jobs/$id")

    suspend fun createCronJob(body: CreateCronJobRequest): GatewayResponse<CronJob> =
        executor.post("api/cron/jobs", body)

    suspend fun updateCronJob(
        id: String,
        body: UpdateCronJobRequest,
    ): GatewayResponse<CronJob> = executor.put("api/cron/jobs/$id", body)

    /**
     * The pause/resume/trigger/delete family answers 200 with an **empty** body,
     * which the pinned cases mock exactly; nothing is parsed.
     */
    suspend fun pauseCronJob(id: String): GatewayResponse<Unit> = executor.postUnit("api/cron/jobs/$id/pause")

    suspend fun resumeCronJob(id: String): GatewayResponse<Unit> = executor.postUnit("api/cron/jobs/$id/resume")

    suspend fun triggerCronJob(id: String): GatewayResponse<Unit> = executor.postUnit("api/cron/jobs/$id/trigger")

    suspend fun deleteCronJob(id: String): GatewayResponse<Unit> = executor.deleteUnit("api/cron/jobs/$id")

    // ── skills ────────────────────────────────────────────────────────────
    suspend fun getSkillContent(name: String): GatewayResponse<SkillContentResponse> =
        executor.get(queryPath("api/skills/content", "name" to name))

    suspend fun saveSkillContent(body: SaveSkillContentRequest): GatewayResponse<Unit> =
        executor.putUnit("api/skills/content", body)

    suspend fun searchSkillsHub(
        q: String,
        source: String? = null,
        limit: Int? = null,
    ): GatewayResponse<SkillHubSearchResponse> =
        executor.get(queryPath("api/skills/hub/search", "q" to q, "source" to source, "limit" to limit?.toString()))

    suspend fun previewHubSkill(identifier: String): GatewayResponse<SkillContentResponse> =
        executor.get(queryPath("api/skills/hub/preview", "identifier" to identifier))

    suspend fun scanHubSkill(identifier: String): GatewayResponse<SkillScanResponse> =
        executor.get(queryPath("api/skills/hub/scan", "identifier" to identifier))

    suspend fun getHubSources(): GatewayResponse<List<String>> = executor.get("api/skills/hub/sources")

    suspend fun installHubSkill(body: SkillHubInstallRequest): GatewayResponse<ActionResponse> =
        executor.post("api/skills/hub/install", body)

    suspend fun uninstallHubSkill(body: SkillHubUninstallRequest): GatewayResponse<ActionResponse> =
        executor.post("api/skills/hub/uninstall", body)

    suspend fun toggleSkill(body: ToggleSkillRequest): GatewayResponse<Unit> =
        executor.putUnit("api/skills/toggle", body)

    // ── plugins: hermes-achievements ──────────────────────────────────────
    suspend fun getAchievements(): GatewayResponse<AchievementsResponse> =
        executor.get("api/plugins/hermes-achievements/achievements")

    suspend fun getAchievementScanStatus(): GatewayResponse<ScanStatus> =
        executor.get("api/plugins/hermes-achievements/scan-status")

    suspend fun rescanAchievements(): GatewayResponse<AchievementsResponse> =
        executor.post("api/plugins/hermes-achievements/rescan")

    suspend fun resetAchievementState(): GatewayResponse<Unit> =
        executor.postUnit("api/plugins/hermes-achievements/reset-state")

    suspend fun getRecentUnlocks(): GatewayResponse<List<RecentUnlock>> =
        executor.get("api/plugins/hermes-achievements/recent-unlocks")

    /** Pinned by testRescanPlugins: a GET that answers with an empty body. */
    suspend fun rescanPlugins(): GatewayResponse<Unit> = executor.getUnit("api/dashboard/plugins/rescan")

    // ── plugins: kanban ───────────────────────────────────────────────────
    suspend fun getKanbanBoards(): GatewayResponse<KanbanBoardsResponse> = executor.get("api/plugins/kanban/boards")

    suspend fun getKanbanBoard(): GatewayResponse<KanbanBoardResponse> = executor.get("api/plugins/kanban/board")

    suspend fun switchKanbanBoard(slug: String): GatewayResponse<Unit> =
        executor.postUnit("api/plugins/kanban/boards/$slug/switch")

    suspend fun updateKanbanTask(
        taskId: String,
        body: Map<String, String?>,
    ): GatewayResponse<Unit> = executor.patchUnit("api/plugins/kanban/tasks/$taskId", body)

    suspend fun createKanbanTask(
        board: String?,
        task: CreateTaskBody,
    ): GatewayResponse<KanbanTask> = executor.post(queryPath("api/plugins/kanban/tasks", "board" to board), task)

    // ── mcp servers ───────────────────────────────────────────────────────
    suspend fun getMcpServers(): GatewayResponse<McpServersResponse> = executor.get("api/mcp/servers")

    suspend fun toggleMcpServer(
        name: String,
        body: McpServerToggleRequest,
    ): GatewayResponse<Unit> = executor.putUnit("api/mcp/servers/$name/enabled", body)

    suspend fun testMcpServer(name: String): GatewayResponse<McpServerTestResponse> =
        executor.post("api/mcp/servers/$name/test")

    suspend fun deleteMcpServer(name: String): GatewayResponse<Unit> = executor.deleteUnit("api/mcp/servers/$name")

    suspend fun addMcpServer(body: AddMcpServerRequest): GatewayResponse<McpServer> =
        executor.post("api/mcp/servers", body)

    /**
     * The Retrofit signature was `Map<String, Any>`, which kotlinx-serialization
     * cannot encode at all (no serializer for `Any`) — it only ever worked
     * because no test exercised it. `JsonObject` carries the same payload and
     * actually serialises.
     */
    suspend fun updateMcpServer(
        name: String,
        body: JsonObject,
    ): GatewayResponse<McpServer> = executor.put("api/mcp/servers/$name", body)

    suspend fun authMcpServer(name: String): GatewayResponse<McpOAuthFlowResponse> =
        executor.post("api/mcp/servers/$name/auth")

    suspend fun getMcpOAuthFlowStatus(flowId: String): GatewayResponse<McpOAuthFlowResponse> =
        executor.get("api/mcp/oauth/flows/$flowId")

    suspend fun getMcpCatalog(): GatewayResponse<McpCatalogResponse> = executor.get("api/mcp/catalog")

    /** Same `Any` problem as [updateMcpServer]; returned as a JSON object instead. */
    suspend fun installMcpCatalogEntry(body: McpCatalogInstallRequest): GatewayResponse<JsonObject> =
        executor.post("api/mcp/catalog/install", body)

    // ── ops ───────────────────────────────────────────────────────────────
    suspend fun triggerBackup(): GatewayResponse<ActionResponse> = executor.post("api/ops/backup")

    suspend fun runDoctor(): GatewayResponse<DoctorResponse> = executor.post("api/ops/doctor")

    suspend fun runSecurityAudit(): GatewayResponse<ActionResponse> = executor.post("api/ops/security-audit")

    suspend fun runPromptSize(): GatewayResponse<ActionResponse> = executor.post("api/ops/prompt-size")

    suspend fun runDump(): GatewayResponse<ActionResponse> = executor.post("api/ops/dump")

    suspend fun runConfigMigrate(): GatewayResponse<ActionResponse> = executor.post("api/ops/config-migrate")

    /** The Retrofit default was `emptyMap()`, so the wire body is `{}`. */
    suspend fun updateSkillsFromHub(body: Map<String, String> = emptyMap()): GatewayResponse<ActionResponse> =
        executor.post("api/skills/hub/update", body)

    /**
     * Returns the archive as raw bytes. The Retrofit signature was
     * `Response<ResponseBody>` and nothing decoded it as JSON — a download must
     * pass through untouched, which is asserted with a deliberately non-JSON
     * payload. This buffers the whole archive in memory; a console client
     * streaming multi-hundred-MB backups should switch to `bodyAsChannel()`.
     */
    suspend fun downloadBackup(archive: String): GatewayResponse<ByteArray> =
        executor.getBytes(queryPath("api/ops/backup/download", "archive" to archive))

    /** `Map<String, Any>` in Retrofit; unusable with kotlinx, so `JsonObject`. */
    suspend fun runImport(body: JsonObject): GatewayResponse<ActionResponse> = executor.post("api/ops/import", body)

    suspend fun runDebugShare(body: JsonObject): GatewayResponse<DebugShareResponse> =
        executor.post("api/ops/debug-share", body)

    suspend fun getCheckpoints(): GatewayResponse<CheckpointsResponse> = executor.get("api/ops/checkpoints")

    suspend fun pruneCheckpoints(): GatewayResponse<ActionResponse> = executor.post("api/ops/checkpoints/prune")

    suspend fun getHooks(): GatewayResponse<HookResponse> = executor.get("api/ops/hooks")

    suspend fun createHook(body: JsonObject): GatewayResponse<JsonObject> = executor.post("api/ops/hooks", body)

    /** A DELETE that carries a JSON body — Retrofit allowed it; so does Ktor. */
    suspend fun deleteHook(body: Map<String, String>): GatewayResponse<JsonObject> =
        executor.delete("api/ops/hooks", body)

    // ── system / analytics ────────────────────────────────────────────────
    suspend fun getSystemStats(): GatewayResponse<SystemStatsResponse> = executor.get("api/system/stats")

    suspend fun getAnalytics(
        days: Int,
        profile: String? = null,
    ): GatewayResponse<AnalyticsResponse> =
        executor.get(queryPath("api/analytics/usage", "days" to days.toString(), "profile" to profile))

    suspend fun getModelsAnalytics(
        days: Int,
        profile: String? = null,
    ): GatewayResponse<ModelsAnalyticsResponse> =
        executor.get(queryPath("api/analytics/models", "days" to days.toString(), "profile" to profile))

    // ── gateway control ───────────────────────────────────────────────────
    suspend fun startGateway(): GatewayResponse<Unit> = executor.postUnit("api/gateway/start")

    // `interrupt` is the only per-call knob the dashboard offers here; the profile is already
    // appended to every request by the client's ProfileScope plugin (HermesHttpClient).
    suspend fun stopGateway(interrupt: Boolean = false): GatewayResponse<Unit> =
        executor.postUnit(queryPath("api/gateway/stop", "interrupt" to "true".takeIf { interrupt }))

    suspend fun restartGateway(): GatewayResponse<Unit> = executor.postUnit("api/gateway/restart")

    // ── profiles ───────────────────────────────────────────────────────────
    suspend fun getProfiles(): GatewayResponse<ProfilesResponse> = executor.get("api/profiles")

    suspend fun createProfile(body: CreateProfileRequest): GatewayResponse<Unit> =
        executor.postUnit("api/profiles", body)

    suspend fun getActiveProfile(): GatewayResponse<ActiveProfileResponse> = executor.get("api/profiles/active")

    suspend fun setActiveProfile(body: SetActiveProfileRequest): GatewayResponse<Unit> =
        executor.postUnit("api/profiles/active", body)

    suspend fun getProfileSoul(name: String): GatewayResponse<ProfileSoulResponse> =
        executor.get("api/profiles/$name/soul")

    suspend fun updateProfileSoul(
        name: String,
        body: UpdateProfileSoulRequest,
    ): GatewayResponse<Unit> = executor.putUnit("api/profiles/$name/soul", body)

    suspend fun updateProfileModel(
        name: String,
        body: UpdateProfileModelRequest,
    ): GatewayResponse<Unit> = executor.putUnit("api/profiles/$name/model", body)

    suspend fun updateProfileDescription(
        name: String,
        body: UpdateProfileDescriptionRequest,
    ): GatewayResponse<Unit> = executor.putUnit("api/profiles/$name/description", body)

    // ── tools ─────────────────────────────────────────────────────────────
    suspend fun getToolsets(): GatewayResponse<List<Toolset>> = executor.get("api/tools/toolsets")

    suspend fun toggleToolset(
        name: String,
        body: ToolsetToggleRequest,
    ): GatewayResponse<Unit> = executor.putUnit("api/tools/toolsets/$name", body)

    // ── config ────────────────────────────────────────────────────────────
    suspend fun getRawConfig(): GatewayResponse<RawConfigResponse> = executor.get("api/config/raw")

    suspend fun updateRawConfig(body: UpdateRawConfigRequest): GatewayResponse<Unit> =
        executor.putUnit("api/config/raw", body)

    /**
     * `Map<String, JsonElement>` in Retrofit: kotlinx-serialization can decode it
     * but it cannot encode the write side. This endpoint is GET-only, so the
     * return type is enough — no JsonObject dance is required here.
     */
    suspend fun getConfig(): GatewayResponse<Map<String, kotlinx.serialization.json.JsonElement>> =
        executor.get("api/config")

    suspend fun getConfigSchema(): GatewayResponse<ConfigSchemaResponse> = executor.get("api/config/schema")

    suspend fun getConfigDefaults(): GatewayResponse<Map<String, kotlinx.serialization.json.JsonElement>> =
        executor.get("api/config/defaults")

    suspend fun updateConfig(body: ConfigUpdateRequest): GatewayResponse<Unit> = executor.putUnit("api/config", body)

    // ── webhooks ──────────────────────────────────────────────────────────
    suspend fun getWebhooks(): GatewayResponse<WebhooksResponse> = executor.get("api/webhooks")

    suspend fun toggleWebhooks(body: WebhooksToggleRequest): GatewayResponse<Unit> =
        executor.postUnit("api/webhooks/enable", body)

    suspend fun createWebhook(body: CreateWebhookRequest): GatewayResponse<WebhookSubscription> =
        executor.post("api/webhooks", body)

    suspend fun deleteWebhook(name: String): GatewayResponse<DeleteWebhookResponse> =
        executor.delete("api/webhooks/$name")

    suspend fun setWebhookEnabled(
        name: String,
        body: WebhookToggleSubscriptionRequest,
    ): GatewayResponse<Unit> = executor.putUnit("api/webhooks/$name/enabled", body)

    // ── model ─────────────────────────────────────────────────────────────
    override suspend fun getModelInfo(): GatewayResponse<ModelInfoResponse> = executor.get("api/model/info")

    override suspend fun getModelOptions(
        refresh: Boolean,
        includeUnconfigured: Boolean,
    ): GatewayResponse<ModelOptionsResponse> =
        executor.get(
            queryPath(
                "api/model/options",
                "refresh" to refresh.toString(),
                "include_unconfigured" to includeUnconfigured.toString(),
            ),
        )

    suspend fun getAuxiliaryModels(): GatewayResponse<AuxiliaryModelsResponse> = executor.get("api/model/auxiliary")

    suspend fun getMoaModels(): GatewayResponse<MoaConfigResponse> = executor.get("api/model/moa")

    suspend fun saveMoaModels(body: MoaConfigResponse): GatewayResponse<MoaConfigResponse> =
        executor.put("api/model/moa", body)

    suspend fun setModelAssignment(body: ModelAssignmentRequest): GatewayResponse<ModelAssignmentResponse> =
        executor.post("api/model/set", body)

    // ── logs ──────────────────────────────────────────────────────────────
    suspend fun getLogs(
        file: String = "agent",
        lines: Int = 100,
        level: String = "ALL",
        component: String = "all",
    ): GatewayResponse<LogResponse> =
        executor.get(
            queryPath(
                "api/logs",
                "file" to file,
                "lines" to lines.toString(),
                "level" to level,
                "component" to component,
            ),
        )

    // ── dashboard plugins ─────────────────────────────────────────────────
    suspend fun getPlugins(): GatewayResponse<PluginsHubResponse> = executor.get("api/dashboard/plugins/hub")

    suspend fun installPlugin(body: AgentPluginInstallBody): GatewayResponse<Unit> =
        executor.postUnit("api/dashboard/agent-plugins/install", body)

    /** Plugin names preserve slashes (`owner/repo`); issue #468. */
    suspend fun uninstallPlugin(name: String): GatewayResponse<Unit> =
        executor.deleteUnit("api/dashboard/agent-plugins/$name")

    suspend fun updatePlugin(name: String): GatewayResponse<Unit> =
        executor.postUnit("api/dashboard/agent-plugins/$name/update")

    suspend fun enablePlugin(name: String): GatewayResponse<Unit> =
        executor.postUnit("api/dashboard/agent-plugins/$name/enable")

    suspend fun disablePlugin(name: String): GatewayResponse<Unit> =
        executor.postUnit("api/dashboard/agent-plugins/$name/disable")

    suspend fun savePluginProviders(body: PluginProvidersPutRequest): GatewayResponse<Unit> =
        executor.putUnit("api/dashboard/plugin-providers", body)

    suspend fun setPluginVisibility(
        name: String,
        body: Map<String, Boolean>,
    ): GatewayResponse<Unit> = executor.postUnit("api/dashboard/plugins/$name/visibility", body)

    // ── messaging platforms ───────────────────────────────────────────────
    suspend fun getMessagingPlatforms(profile: String? = null): GatewayResponse<MessagingPlatformResponse> =
        executor.get(queryPath("api/messaging/platforms", "profile" to profile))

    suspend fun configurePlatform(
        platformId: String,
        config: MessagingPlatformUpdate,
    ): GatewayResponse<Unit> = executor.putUnit("api/messaging/platforms/$platformId", config)

    suspend fun testMessagingPlatform(platformId: String): GatewayResponse<MessagingPlatformTestResult> =
        executor.post("api/messaging/platforms/$platformId/test")

    suspend fun removeMessagingPlatform(platformId: String): GatewayResponse<Unit> =
        executor.deleteUnit("api/messaging/platforms/$platformId")

    suspend fun startTelegramOnboarding(
        body: TelegramOnboardingStartRequest,
    ): GatewayResponse<TelegramOnboardingStartResponse> = executor.post("api/messaging/telegram/onboarding/start", body)

    suspend fun getTelegramOnboardingStatus(pairingId: String): GatewayResponse<TelegramOnboardingStatusResponse> =
        executor.get("api/messaging/telegram/onboarding/$pairingId")

    suspend fun applyTelegramOnboarding(
        pairingId: String,
        body: TelegramOnboardingApplyRequest,
    ): GatewayResponse<TelegramOnboardingApplyResponse> =
        executor.post("api/messaging/telegram/onboarding/$pairingId/apply", body)

    /** Retrofit used `@HTTP(method = "DELETE", hasBody = false)` — a DELETE with no body. */
    suspend fun cancelTelegramOnboarding(pairingId: String): GatewayResponse<Unit> =
        executor.deleteUnit("api/messaging/telegram/onboarding/$pairingId")

    // ── OAuth providers (issue #534) ──────────────────────────────────────
    suspend fun getOAuthProviders(): GatewayResponse<OAuthProvidersResponse> = executor.get("api/providers/oauth")

    suspend fun disconnectOAuthProvider(providerId: String): GatewayResponse<Unit> =
        executor.deleteUnit("api/providers/oauth/$providerId")

    suspend fun startOAuthLogin(providerId: String): GatewayResponse<OAuthStartResponse> =
        executor.post("api/providers/oauth/$providerId/start")

    suspend fun submitOAuthCode(
        providerId: String,
        body: OAuthSubmitRequest,
    ): GatewayResponse<OAuthSubmitResponse> = executor.post("api/providers/oauth/$providerId/submit", body)

    suspend fun pollOAuthSession(
        providerId: String,
        sessionId: String,
    ): GatewayResponse<OAuthPollResponse> = executor.get("api/providers/oauth/$providerId/poll/$sessionId")

    /** Different path: `oauth/sessions/{session_id}`, not `oauth/{provider}/...`. */
    suspend fun cancelOAuthSession(sessionId: String): GatewayResponse<Unit> =
        executor.deleteUnit("api/providers/oauth/sessions/$sessionId")

    // ── env vars ──────────────────────────────────────────────────────────
    suspend fun getEnvVars(): GatewayResponse<Map<String, EnvVarConfig>> = executor.get("api/env")

    suspend fun updateEnvVar(body: EnvVarUpdate): GatewayResponse<Unit> = executor.putUnit("api/env", body)

    suspend fun revealEnvVar(request: EnvVarRevealRequest): GatewayResponse<EnvVarRevealResponse> =
        executor.post("api/env/reveal", request)

    /** Retrofit `@HTTP(method = "DELETE", hasBody = true)` — a DELETE carrying a JSON body. */
    suspend fun deleteEnvVar(request: EnvVarDeleteRequest): GatewayResponse<Unit> =
        executor.deleteUnit("api/env", request)

    // ── admin: Hermes update ──────────────────────────────────────────────
    suspend fun checkHermesUpdate(force: Boolean = false): GatewayResponse<UpdateCheckResponse> =
        executor.get(queryPath("api/hermes/update/check", "force" to force.toString()))

    suspend fun updateHermes(): GatewayResponse<ActionResponse> = executor.post("api/hermes/update")

    suspend fun getUpdateReceipt(): GatewayResponse<UpdateReceiptResponse> = executor.get("api/hermes/update/receipt")

    // ── admin: portal / learning ──────────────────────────────────────────
    suspend fun getPortal(): GatewayResponse<PortalResponse> = executor.get("api/portal")

    suspend fun getLearningGraph(profile: String? = null): GatewayResponse<LearningGraphResponse> =
        executor.get(queryPath("api/learning/graph", "profile" to profile))

    // ── admin: curator ────────────────────────────────────────────────────
    suspend fun getCurator(): GatewayResponse<CuratorResponse> = executor.get("api/curator")

    /** `Map<String, Any>` in Retrofit; using `JsonObject` to make it actually serialise. */
    suspend fun setCuratorPaused(body: JsonObject): GatewayResponse<JsonObject> =
        executor.put("api/curator/paused", body)

    suspend fun runCurator(): GatewayResponse<ActionResponse> = executor.post("api/curator/run")

    // ── admin: memory ─────────────────────────────────────────────────────
    suspend fun getMemory(): GatewayResponse<MemoryResponse> = executor.get("api/memory")

    suspend fun resetMemory(body: MemoryResetRequest): GatewayResponse<MemoryResetResponse> =
        executor.post("api/memory/reset", body)

    // ── admin: credential pool ────────────────────────────────────────────
    suspend fun getCredentialPool(): GatewayResponse<CredentialPoolResponse> = executor.get("api/credentials/pool")

    /** Retrofit `@Body body: Map<String, String>`; kotlinx encodes a `Map<String, String>` fine. */
    suspend fun addCredentialPoolEntry(body: Map<String, String>): GatewayResponse<JsonObject> =
        executor.post("api/credentials/pool", body)

    suspend fun removeCredentialPoolEntry(
        provider: String,
        index: Int,
    ): GatewayResponse<JsonObject> = executor.delete("api/credentials/pool/$provider/$index")

    // ── admin: action status (log viewer) ─────────────────────────────────
    suspend fun getActionStatus(
        name: String,
        lines: Int = 200,
    ): GatewayResponse<ActionStatusResponse> =
        executor.get(queryPath("api/actions/$name/status", "lines" to lines.toString()))

    // ── managed files ─────────────────────────────────────────────────────
    suspend fun listManagedFiles(path: String? = null): GatewayResponse<ManagedFilesListResponse> =
        executor.get(queryPath("api/files", "path" to path))

    suspend fun readManagedFile(path: String): GatewayResponse<ManagedFileRead> =
        executor.get(queryPath("api/files/read", "path" to path))

    /**
     * Streaming download. Like [downloadBackup] this returns raw bytes — the
     * backend may send `application/octet-stream`, and the file might be large
     * enough that parsing it as JSON would corrupt the response. The whole file
     * is buffered in memory; console clients should switch to `bodyAsChannel()`
     * for multi-hundred-MB media.
     */
    suspend fun downloadManagedFile(path: String): GatewayResponse<ByteArray> =
        executor.getBytes(queryPath("api/files/download", "path" to path))

    suspend fun uploadManagedFile(body: ManagedFileUpload): GatewayResponse<ManagedFileActionResponse> =
        executor.post("api/files/upload", body)

    /**
     * Multipart upload, mirroring `@Multipart` with `@Part("path")`,
     * `@Part("overwrite")` and the file part.
     *
     * The Retrofit types were JVM-only (`okhttp3.RequestBody`,
     * `okhttp3.MultipartBody.Part`), so the multiplatform port takes the bytes
     * directly. That buffers the whole file; a streaming variant would pass an
     * `InputProvider` over a channel instead. `io.ktor.client.request.forms`
     * ships inside ktor-client-core, so no extra dependency is involved.
     */
    suspend fun uploadManagedFileStream(
        path: String,
        overwrite: Boolean,
        fileName: String,
        content: ByteArray,
        mimeType: String? = null,
    ): GatewayResponse<ManagedFileActionResponse> =
        executor.postMultipart(
            "api/files/upload-stream",
            MultiPartFormDataContent(
                formData {
                    append("path", path)
                    append("overwrite", overwrite.toString())
                    append(
                        "file",
                        content,
                        Headers.build {
                            append(
                                HttpHeaders.ContentType,
                                mimeType ?: ContentType.Application.OctetStream.toString(),
                            )
                            append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
                        },
                    )
                },
            ),
        )

    suspend fun createManagedDirectory(body: ManagedDirectoryCreate): GatewayResponse<ManagedFileActionResponse> =
        executor.post("api/files/mkdir", body)

    /** Retrofit `@HTTP(method = "DELETE", hasBody = true)`. */
    suspend fun deleteManagedFile(body: ManagedFileDelete): GatewayResponse<ManagedFileActionResponse> =
        executor.delete("api/files", body)

    // ── internals ─

    /**
     * Session IDs are generated with `/` in them (issue #468). [resolve] appends
     * the path without re-encoding, so those slashes survive — the same thing
     * Retrofit's `@Path(encoded = true)` did.
     */
    private fun sessionPath(sessionId: String): String = "api/sessions/$sessionId"
}

/**
 * What the wire said: status code, decoded body, failure text.
 *
 * This is the data layer's result, not a decision. Callers that need retry, backoff or auth-expiry policy go
 * through `safeApiCall`, which turns this into `NetworkResult`. The two types are not duplicates: one is the
 * response, the other is the outcome of an attempt.
 *
 * Ktor-side counterpart of `retrofit2.Response<T>`, shaped to match so migration of call sites is mechanical
 * rather than a rewrite.
 */
class GatewayResponse<out T>(
    val code: Int,
    private val value: T?,
    private val failureText: String?,
) {
    val isSuccessful: Boolean get() = code in 200..299

    /**
     * Typed classification of a failure; null when successful.
     *
     * The raw [failureText] stays available through [errorBody] for legacy callers, but policy
     * (retry, 401 fork) reads this value instead of re-parsing strings.
     */
    val error: GatewayError? = if (code in 200..299) null else httpGatewayError(code, failureText)

    fun body(): T? = value

    fun errorBody(): String? = failureText

    companion object {
        const val OK: Int = 200

        /** A successful response carrying [value]. */
        fun <T> success(value: T): GatewayResponse<T> = GatewayResponse(OK, value, null)

        /** A failed response carrying no value and an optional error body. */
        fun <T> error(
            code: Int,
            failureText: String? = null,
        ): GatewayResponse<T> = GatewayResponse(code, null, failureText)
    }
}

/** Compatibility adapter: a [GatewayResponse] as the shared typed outcome. */
fun <T> GatewayResponse<T>.toGatewayResult(): GatewayResult<T> {
    if (!isSuccessful) {
        return GatewayResult.Failure(error ?: httpGatewayError(code, errorBody()))
    }
    @Suppress("UNCHECKED_CAST")
    return GatewayResult.Success(body() as T)
}
