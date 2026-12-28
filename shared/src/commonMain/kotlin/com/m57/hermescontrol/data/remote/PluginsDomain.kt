package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.AchievementsResponse
import com.m57.hermescontrol.data.model.AgentPluginInstallBody
import com.m57.hermescontrol.data.model.PluginAutoUpdateState
import com.m57.hermescontrol.data.model.PluginCatalogResponse
import com.m57.hermescontrol.data.model.PluginInstallResult
import com.m57.hermescontrol.data.model.PluginUpdateAllResult
import com.m57.hermescontrol.data.model.PluginUpdateResult
import com.m57.hermescontrol.data.model.RecentUnlock
import com.m57.hermescontrol.data.model.ScanStatus
import com.m57.hermescontrol.data.remote.generated.AchievementsApiPluginsHermesAchievementsAchievementsGetRequest
import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import com.m57.hermescontrol.data.remote.generated.GetPluginsAutoUpdateApiDashboardPluginsAutoUpdateGetRequest
import com.m57.hermescontrol.data.remote.generated.GetPluginsAutoUpdateApiDashboardPluginsAutoUpdateGetResponse
import com.m57.hermescontrol.data.remote.generated.GetPluginsCatalogApiDashboardPluginsCatalogGetRequest
import com.m57.hermescontrol.data.remote.generated.PluginAutoUpdateBody
import com.m57.hermescontrol.data.remote.generated.PluginCapabilityConsentBody
import com.m57.hermescontrol.data.remote.generated.PostAgentPluginInstallApiDashboardAgentPluginsInstallPostRequest
import com.m57.hermescontrol.data.remote.generated.PostAgentPluginsUpdateAllApiDashboardAgentPluginsUpdateAllPostRequest
import com.m57.hermescontrol.data.remote.generated.PutPluginsAutoUpdateApiDashboardPluginsAutoUpdatePutRequest
import com.m57.hermescontrol.data.remote.generated.RecentUnlocksApiPluginsHermesAchievementsRecentUnlocksGetRequest
import com.m57.hermescontrol.data.remote.generated.ScanStatusApiPluginsHermesAchievementsScanStatusGetRequest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import com.m57.hermescontrol.data.remote.generated.AgentPluginInstallBody as GeneratedAgentPluginInstallBody

/** Plugin API domains: achievement reads, install/update results, catalog and auto-update state. */
internal class PluginsDomain(
    private val executor: HttpExecutor,
) {
    suspend fun getAchievements(): GatewayResponse<AchievementsResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.achievementsApiPluginsHermesAchievementsAchievementsGet,
            AchievementsApiPluginsHermesAchievementsAchievementsGetRequest(),
        ).mapBody { it.toAchievementsDomain() }

    suspend fun getAchievementScanStatus(): GatewayResponse<ScanStatus> =
        executor.execute(
            GeneratedHttpRouteDescriptors.scanStatusApiPluginsHermesAchievementsScanStatusGet,
            ScanStatusApiPluginsHermesAchievementsScanStatusGetRequest(),
        ).mapBody { it.toScanStatusDomain() }

    suspend fun getRecentUnlocks(): GatewayResponse<List<RecentUnlock>> =
        executor.execute(
            GeneratedHttpRouteDescriptors.recentUnlocksApiPluginsHermesAchievementsRecentUnlocksGet,
            RecentUnlocksApiPluginsHermesAchievementsRecentUnlocksGetRequest(),
        ).mapBody { unlocks -> unlocks.map { it.toRecentUnlockDomain() } }

    suspend fun installPluginResult(body: AgentPluginInstallBody): GatewayResponse<PluginInstallResult> =
        executor.execute(
            GeneratedHttpRouteDescriptors.postAgentPluginInstallApiDashboardAgentPluginsInstallPost,
            PostAgentPluginInstallApiDashboardAgentPluginsInstallPostRequest(body.toGenerated()),
        ).mapJson { it.toPluginInstallResult() }

    suspend fun updatePluginResult(
        name: String,
        acceptCapabilities: Boolean = false,
        force: Boolean = false,
    ): GatewayResponse<PluginUpdateResult> =
        executor.post<JsonObject, JsonElement>(
            path = "api/dashboard/agent-plugins/$name/update",
            body =
                buildJsonObject {
                    put("accept_capabilities", acceptCapabilities)
                    put("force", force)
                },
        ).mapJson { it.toPluginUpdateResult() }

    suspend fun updateAllPlugins(): GatewayResponse<PluginUpdateAllResult> =
        executor.execute(
            GeneratedHttpRouteDescriptors.postAgentPluginsUpdateAllApiDashboardAgentPluginsUpdateAllPost,
            PostAgentPluginsUpdateAllApiDashboardAgentPluginsUpdateAllPostRequest(),
        ).mapJson { it.toPluginUpdateAllResult() }

    suspend fun getPluginsCatalog(): GatewayResponse<PluginCatalogResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getPluginsCatalogApiDashboardPluginsCatalogGet,
            GetPluginsCatalogApiDashboardPluginsCatalogGetRequest(),
        ).mapJson { it.toPluginCatalogResponse() }

    suspend fun getAutoUpdate(): GatewayResponse<PluginAutoUpdateState> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getPluginsAutoUpdateApiDashboardPluginsAutoUpdateGet,
            GetPluginsAutoUpdateApiDashboardPluginsAutoUpdateGetRequest(),
        ).mapBody { it.toDomain() }

    suspend fun setAutoUpdate(enabled: Boolean): GatewayResponse<PluginAutoUpdateState> =
        executor.execute(
            GeneratedHttpRouteDescriptors.putPluginsAutoUpdateApiDashboardPluginsAutoUpdatePut,
            PutPluginsAutoUpdateApiDashboardPluginsAutoUpdatePutRequest(PluginAutoUpdateBody(enabled)),
        ).mapJson { it.toPluginAutoUpdateState() }
}

private fun AgentPluginInstallBody.toGenerated(): GeneratedAgentPluginInstallBody =
    GeneratedAgentPluginInstallBody(
        capabilityConsent =
            capabilityConsent?.let {
                PluginCapabilityConsentBody(
                    hash = it.hash,
                    sha = it.sha,
                )
            },
        catalogName = catalogName,
        enable = enable,
        force = force,
        identifier = identifier,
        inspectedSha = inspectedSha,
        ref = ref,
    )

private fun <T> GatewayResponse<JsonElement>.mapJson(transform: (JsonElement) -> T): GatewayResponse<T> =
    mapBody(transform)

private fun JsonElement.toPluginInstallResult(): PluginInstallResult =
    HermesJson.instance.decodeFromJsonElement(PluginInstallResult.serializer(), this)

private fun JsonElement.toPluginUpdateResult(): PluginUpdateResult =
    HermesJson.instance.decodeFromJsonElement(PluginUpdateResult.serializer(), this)

private fun JsonElement.toPluginUpdateAllResult(): PluginUpdateAllResult =
    HermesJson.instance.decodeFromJsonElement(PluginUpdateAllResult.serializer(), this)

private fun JsonElement.toPluginCatalogResponse(): PluginCatalogResponse =
    HermesJson.instance.decodeFromJsonElement(PluginCatalogResponse.serializer(), this)

private fun JsonElement.toPluginAutoUpdateState(): PluginAutoUpdateState =
    HermesJson.instance.decodeFromJsonElement(PluginAutoUpdateState.serializer(), this)

private fun GetPluginsAutoUpdateApiDashboardPluginsAutoUpdateGetResponse.toDomain() =
    PluginAutoUpdateState(
        autoApply = autoApply ?: false,
        checkHours = checkHours ?: 0.0,
    )
