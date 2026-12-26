package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.Achievement
import com.m57.hermescontrol.data.model.AchievementsResponse
import com.m57.hermescontrol.data.model.AuxiliaryModelsResponse
import com.m57.hermescontrol.data.model.AuxiliaryTaskAssignment
import com.m57.hermescontrol.data.model.BuiltinFileSizes
import com.m57.hermescontrol.data.model.ConfigSchemaResponse
import com.m57.hermescontrol.data.model.CredentialPoolEntry
import com.m57.hermescontrol.data.model.CredentialPoolProvider
import com.m57.hermescontrol.data.model.CredentialPoolResponse
import com.m57.hermescontrol.data.model.CuratorResponse
import com.m57.hermescontrol.data.model.EnvVarConfig
import com.m57.hermescontrol.data.model.MainModelAssignment
import com.m57.hermescontrol.data.model.MemoryResponse
import com.m57.hermescontrol.data.model.ModelInfoResponse
import com.m57.hermescontrol.data.model.PortalFeature
import com.m57.hermescontrol.data.model.PortalResponse
import com.m57.hermescontrol.data.model.RecentUnlock
import com.m57.hermescontrol.data.model.ScanMeta
import com.m57.hermescontrol.data.model.ScanStatus
import com.m57.hermescontrol.data.model.SchemaField
import com.m57.hermescontrol.data.model.Toolset
import com.m57.hermescontrol.data.model.UpdateCheckResponse
import com.m57.hermescontrol.data.model.WebhookSubscription
import com.m57.hermescontrol.data.model.WebhooksResponse
import com.m57.hermescontrol.data.remote.generated.AchievementsApiPluginsHermesAchievementsAchievementsGetResponse
import com.m57.hermescontrol.data.remote.generated.AchievementsApiPluginsHermesAchievementsAchievementsGetResponseAchievementsItem
import com.m57.hermescontrol.data.remote.generated.AchievementsApiPluginsHermesAchievementsAchievementsGetResponseScanMeta
import com.m57.hermescontrol.data.remote.generated.AchievementsApiPluginsHermesAchievementsAchievementsGetResponseScanMetaStatus
import com.m57.hermescontrol.data.remote.generated.CheckHermesUpdateApiHermesUpdateCheckGetResponse
import com.m57.hermescontrol.data.remote.generated.GetAuxiliaryModelsApiModelAuxiliaryGetResponse
import com.m57.hermescontrol.data.remote.generated.GetAuxiliaryModelsApiModelAuxiliaryGetResponseMain
import com.m57.hermescontrol.data.remote.generated.GetAuxiliaryModelsApiModelAuxiliaryGetResponseTasksItem
import com.m57.hermescontrol.data.remote.generated.GetCuratorStatusApiCuratorGetResponse
import com.m57.hermescontrol.data.remote.generated.GetEnvVarsApiEnvGetResponseValue
import com.m57.hermescontrol.data.remote.generated.GetMemoryStatusApiMemoryGetResponse
import com.m57.hermescontrol.data.remote.generated.GetMemoryStatusApiMemoryGetResponseBuiltinFiles
import com.m57.hermescontrol.data.remote.generated.GetModelInfoApiModelInfoGetResponse
import com.m57.hermescontrol.data.remote.generated.GetPortalStatusApiPortalGetResponse
import com.m57.hermescontrol.data.remote.generated.GetPortalStatusApiPortalGetResponseFeaturesItem
import com.m57.hermescontrol.data.remote.generated.GetSchemaApiConfigSchemaGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSchemaApiConfigSchemaGetResponseFieldsValue
import com.m57.hermescontrol.data.remote.generated.GetToolsetsApiToolsToolsetsGetResponseItem
import com.m57.hermescontrol.data.remote.generated.ListCredentialPoolApiCredentialsPoolGetResponse
import com.m57.hermescontrol.data.remote.generated.ListCredentialPoolApiCredentialsPoolGetResponseProvidersItem
import com.m57.hermescontrol.data.remote.generated.ListCredentialPoolApiCredentialsPoolGetResponseProvidersItemEntriesItem
import com.m57.hermescontrol.data.remote.generated.ListWebhooksApiWebhooksGetResponse
import com.m57.hermescontrol.data.remote.generated.ListWebhooksApiWebhooksGetResponseSubscriptionsItem
import com.m57.hermescontrol.data.remote.generated.RecentUnlocksApiPluginsHermesAchievementsRecentUnlocksGetResponseItem
import com.m57.hermescontrol.data.remote.generated.ScanStatusApiPluginsHermesAchievementsScanStatusGetResponse

private typealias AchievementItemWire = AchievementsApiPluginsHermesAchievementsAchievementsGetResponseAchievementsItem
private typealias AchievementsMetaStatusWire =
    AchievementsApiPluginsHermesAchievementsAchievementsGetResponseScanMetaStatus
private typealias AchievementsWire = AchievementsApiPluginsHermesAchievementsAchievementsGetResponse
private typealias AuxTaskWire = GetAuxiliaryModelsApiModelAuxiliaryGetResponseTasksItem
private typealias CredentialEntryWire = ListCredentialPoolApiCredentialsPoolGetResponseProvidersItemEntriesItem
private typealias CredentialProviderWire = ListCredentialPoolApiCredentialsPoolGetResponseProvidersItem
private typealias RecentUnlockItemWire = RecentUnlocksApiPluginsHermesAchievementsRecentUnlocksGetResponseItem

private fun CheckHermesUpdateApiHermesUpdateCheckGetResponse.toUpdateCheckResponse(): UpdateCheckResponse =
    this.let { wire ->
        UpdateCheckResponse(
            install_method = wire.installMethod,
            current_version = wire.currentVersion,
            behind = wire.behind.wireIntOrNull("behind"),
            update_available = wire.updateAvailable,
            can_apply = wire.canApply,
            update_command = wire.updateCommand,
            message = wire.message,
        )
    }

private fun ScanStatusApiPluginsHermesAchievementsScanStatusGetResponse.toScanStatus(): ScanStatus =
    this.let { wire ->
        ScanStatus(
            state = wire.state ?: "idle",
            startedAt = wire.startedAt,
            finishedAt = wire.finishedAt,
            lastError = wire.lastError.wireStringOrNull("last_error"),
            lastDurationMs = wire.lastDurationMs,
            runCount = (wire.runCount ?: 0).wireInt("run_count"),
        )
    }

private fun AchievementItemWire.toAchievement(): Achievement =
    this.let { wire ->
        Achievement(
            id = requireWire(wire.id, "achievements.id"),
            name = requireWire(wire.name, "achievements.name"),
            description = wire.description,
            category = wire.category,
            kind = wire.kind,
            icon = wire.icon,
            unlocked = requireWire(wire.unlocked, "achievements.unlocked"),
            discovered = requireWire(wire.discovered, "achievements.discovered"),
            state = wire.state,
            tier = wire.tier,
            progress = wire.progress?.toDouble(),
            nextTier = wire.nextTier,
            nextThreshold = wire.nextThreshold?.toDouble(),
            progressPct = wire.progressPct?.toDouble(),
            unlockedAt = wire.unlockedAt,
            secret = wire.secret,
            criteria = wire.criteria,
        )
    }

private fun AchievementsMetaStatusWire.toScanStatusWire(): ScanStatus =
    this.let { wire ->
        ScanStatus(
            state = wire.state ?: "idle",
            startedAt = wire.startedAt,
            finishedAt = wire.finishedAt,
            lastError = wire.lastError.wireStringOrNull("scan_meta.status.last_error"),
            lastDurationMs = wire.lastDurationMs,
            runCount = (wire.runCount ?: 0).wireInt("scan_meta.status.run_count"),
        )
    }

private fun AchievementsApiPluginsHermesAchievementsAchievementsGetResponseScanMeta.toScanMeta(): ScanMeta =
    this.let { wire ->
        ScanMeta(
            status = wire.status?.toScanStatusWire(),
        )
    }

private fun AchievementsWire.toAchievementsResponse(): AchievementsResponse =
    this.let { wire ->
        AchievementsResponse(
            achievements =
                wire.achievements?.map {
                    it.toAchievement()
                },
            unlockedCount = (wire.unlockedCount ?: 0).wireInt("unlocked_count"),
            discoveredCount = (wire.discoveredCount ?: 0).wireInt("discovered_count"),
            secretCount = (wire.secretCount ?: 0).wireInt("secret_count"),
            totalCount = (wire.totalCount ?: 0).wireInt("total_count"),
            isStale = wire.isStale ?: false,
            generatedAt = wire.generatedAt,
            scanMeta = wire.scanMeta?.toScanMeta(),
            error = wire.error.wireStringOrNull("error"),
        )
    }

private fun AuxTaskWire.toAuxiliaryTaskAssignment(): AuxiliaryTaskAssignment =
    this.let { wire ->
        AuxiliaryTaskAssignment(
            task = requireWire(wire.task, "tasks.task"),
            provider = requireWire(wire.provider, "tasks.provider"),
            model = requireWire(wire.model, "tasks.model"),
            base_url = wire.baseUrl,
        )
    }

private fun GetAuxiliaryModelsApiModelAuxiliaryGetResponseMain.toMainModelAssignment(): MainModelAssignment =
    this.let { wire ->
        MainModelAssignment(
            provider = requireWire(wire.provider, "main.provider"),
            model = requireWire(wire.model, "main.model"),
        )
    }

private fun GetAuxiliaryModelsApiModelAuxiliaryGetResponse.toAuxiliaryModelsResponse(): AuxiliaryModelsResponse =
    this.let { wire ->
        AuxiliaryModelsResponse(
            tasks =
                requireWire(
                    wire.tasks?.map {
                        it.toAuxiliaryTaskAssignment()
                    },
                    "tasks",
                ),
            main =
                requireWire(
                    wire.main?.toMainModelAssignment(),
                    "main",
                ),
        )
    }

private fun GetSchemaApiConfigSchemaGetResponseFieldsValue.toSchemaField(): SchemaField =
    this.let { wire ->
        SchemaField(
            type = requireWire(wire.type, "fields.type"),
            description = wire.description,
            category = wire.category,
            options = wire.options,
            searchable = wire.searchable ?: false,
            clearable = wire.clearable ?: false,
        )
    }

private fun GetSchemaApiConfigSchemaGetResponse.toConfigSchemaResponse(): ConfigSchemaResponse =
    this.let { wire ->
        ConfigSchemaResponse(
            fields =
                requireWire(
                    wire.fields?.mapValues {
                            (_, v) ->
                        v.toSchemaField()
                    },
                    "fields",
                ),
            category_order = requireWire(wire.categoryOrder, "category_order"),
        )
    }

private fun CredentialEntryWire.toCredentialPoolEntry(): CredentialPoolEntry =
    this.let { wire ->
        CredentialPoolEntry(
            index = wire.index?.wireInt("providers.entries.index"),
            label = wire.label,
            token_preview = wire.tokenPreview,
            auth_type = wire.authType,
            last_status = wire.lastStatus.wireStringOrNull("providers.entries.last_status"),
        )
    }

private fun CredentialProviderWire.toCredentialPoolProvider(): CredentialPoolProvider =
    this.let { wire ->
        CredentialPoolProvider(
            provider = wire.provider,
            entries =
                wire.entries?.map {
                    it.toCredentialPoolEntry()
                },
        )
    }

private fun ListCredentialPoolApiCredentialsPoolGetResponse.toCredentialPoolResponse(): CredentialPoolResponse =
    this.let { wire ->
        CredentialPoolResponse(
            providers =
                wire.providers?.map {
                    it.toCredentialPoolProvider()
                },
        )
    }

private fun GetCuratorStatusApiCuratorGetResponse.toCuratorResponse(): CuratorResponse =
    this.let { wire ->
        CuratorResponse(
            enabled = wire.enabled,
            paused = wire.paused,
            interval_hours = wire.intervalHours?.wireInt("interval_hours"),
            last_run_at = wire.lastRunAt.wireStringOrNull("last_run_at"),
            min_idle_hours = wire.minIdleHours?.wireDoubleToIntOrNull("min_idle_hours"),
            stale_after_days = wire.staleAfterDays?.wireInt("stale_after_days"),
            archive_after_days = wire.archiveAfterDays?.wireInt("archive_after_days"),
        )
    }

private fun GetEnvVarsApiEnvGetResponseValue.toEnvVarConfig(): EnvVarConfig =
    this.let { wire ->
        EnvVarConfig(
            isSet = requireWire(wire.isSet, "is_set"),
            redactedValue = wire.redactedValue,
            description = wire.description,
            url = wire.url,
            category = wire.category,
            isPassword = requireWire(wire.isPassword, "is_password"),
        )
    }

private fun GetMemoryStatusApiMemoryGetResponseBuiltinFiles.toBuiltinFileSizes(): BuiltinFileSizes =
    this.let { wire ->
        BuiltinFileSizes(
            memory = wire.memory,
            user = wire.user,
        )
    }

private fun GetMemoryStatusApiMemoryGetResponse.toMemoryResponse(): MemoryResponse =
    this.let { wire ->
        MemoryResponse(
            active = wire.active,
            builtin_files = wire.builtinFiles?.toBuiltinFileSizes(),
        )
    }

private fun GetModelInfoApiModelInfoGetResponse.toModelInfoResponse(): ModelInfoResponse =
    this.let { wire ->
        ModelInfoResponse(
            model = wire.model,
            provider = wire.provider,
            effectiveContextLength = wire.effectiveContextLength,
            autoContextLength = wire.autoContextLength,
            configContextLength = wire.configContextLength,
        )
    }

private fun GetPortalStatusApiPortalGetResponseFeaturesItem.toPortalFeature(): PortalFeature =
    this.let { wire ->
        PortalFeature(
            label = wire.label,
            state = wire.state,
        )
    }

private fun GetPortalStatusApiPortalGetResponse.toPortalResponse(): PortalResponse =
    this.let { wire ->
        PortalResponse(
            logged_in = wire.loggedIn,
            portal_url = wire.portalUrl.wireStringOrNull("portal_url"),
            inference_url = wire.inferenceUrl.wireStringOrNull("inference_url"),
            provider = wire.provider,
            subscription_url = wire.subscriptionUrl,
            features = wire.features?.map { it.toPortalFeature() },
        )
    }

private fun RecentUnlockItemWire.toRecentUnlock(): RecentUnlock =
    this.let { wire ->
        RecentUnlock(
            id = requireWire(wire.id, "id"),
            name = requireWire(wire.name, "name"),
            description = wire.description,
            category = wire.category,
            kind = wire.kind,
            icon = wire.icon,
            unlocked = requireWire(wire.unlocked, "unlocked"),
            discovered = requireWire(wire.discovered, "discovered"),
            state = wire.state,
            tier = wire.tier,
            progress = wire.progress?.toDouble(),
            nextTier = wire.nextTier,
            nextThreshold = wire.nextThreshold?.toDouble(),
            progressPct = wire.progressPct?.toDouble(),
            unlockedAt = wire.unlockedAt,
            secret = wire.secret,
            criteria = wire.criteria,
        )
    }

private fun GetToolsetsApiToolsToolsetsGetResponseItem.toToolset(): Toolset =
    this.let { wire ->
        Toolset(
            name = requireWire(wire.name, "name"),
            label = wire.label,
            description = wire.description,
            enabled = requireWire(wire.enabled, "enabled"),
            available = wire.available,
            configured = wire.configured,
            tools = wire.tools,
        )
    }

private fun ListWebhooksApiWebhooksGetResponseSubscriptionsItem.toWebhookSubscription(): WebhookSubscription =
    this.let { wire ->
        WebhookSubscription(
            name = requireWire(wire.name, "subscriptions.name"),
            description = wire.description,
            events = wire.events,
            deliver = wire.deliver,
            deliver_only = wire.deliverOnly,
            prompt = wire.prompt,
            skills = wire.skills.wireStringListOrNull("subscriptions.skills"),
            created_at = wire.createdAt,
            url = requireWire(wire.url, "subscriptions.url"),
            secret_set = wire.secretSet,
            enabled = wire.enabled,
        )
    }

private fun ListWebhooksApiWebhooksGetResponse.toWebhooksResponse(): WebhooksResponse =
    this.let { wire ->
        WebhooksResponse(
            enabled = requireWire(wire.enabled, "enabled"),
            base_url = wire.baseUrl,
            subscriptions =
                wire.subscriptions?.map {
                    it.toWebhookSubscription()
                },
        )
    }

internal fun CheckHermesUpdateApiHermesUpdateCheckGetResponse.toUpdateCheckDomain(): UpdateCheckResponse =
    toUpdateCheckResponse()

internal fun ScanStatusApiPluginsHermesAchievementsScanStatusGetResponse.toScanStatusDomain(): ScanStatus =
    toScanStatus()

internal fun AchievementsWire.toAchievementsDomain(): AchievementsResponse = toAchievementsResponse()

internal fun RecentUnlockItemWire.toRecentUnlockDomain(): RecentUnlock = toRecentUnlock()

internal fun GetAuxiliaryModelsApiModelAuxiliaryGetResponse.toAuxiliaryModelsDomain(): AuxiliaryModelsResponse =
    toAuxiliaryModelsResponse()

internal fun GetSchemaApiConfigSchemaGetResponse.toConfigSchemaDomain(): ConfigSchemaResponse = toConfigSchemaResponse()

internal fun ListCredentialPoolApiCredentialsPoolGetResponse.toCredentialPoolDomain(): CredentialPoolResponse =
    toCredentialPoolResponse()

internal fun GetCuratorStatusApiCuratorGetResponse.toCuratorDomain(): CuratorResponse = toCuratorResponse()

internal fun GetEnvVarsApiEnvGetResponseValue.toEnvVarConfigDomain(): EnvVarConfig = toEnvVarConfig()

internal fun GetMemoryStatusApiMemoryGetResponse.toMemoryDomain(): MemoryResponse = toMemoryResponse()

internal fun GetModelInfoApiModelInfoGetResponse.toModelInfoDomain(): ModelInfoResponse = toModelInfoResponse()

internal fun GetPortalStatusApiPortalGetResponse.toPortalDomain(): PortalResponse = toPortalResponse()

internal fun GetToolsetsApiToolsToolsetsGetResponseItem.toToolsetDomain(): Toolset = toToolset()

internal fun ListWebhooksApiWebhooksGetResponse.toWebhooksDomain(): WebhooksResponse = toWebhooksResponse()
