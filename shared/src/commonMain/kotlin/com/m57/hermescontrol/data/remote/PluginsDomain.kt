package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.AchievementsResponse
import com.m57.hermescontrol.data.model.RecentUnlock
import com.m57.hermescontrol.data.model.ScanStatus
import com.m57.hermescontrol.data.remote.generated.AchievementsApiPluginsHermesAchievementsAchievementsGetRequest
import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import com.m57.hermescontrol.data.remote.generated.RecentUnlocksApiPluginsHermesAchievementsRecentUnlocksGetRequest
import com.m57.hermescontrol.data.remote.generated.ScanStatusApiPluginsHermesAchievementsScanStatusGetRequest

/** Achievement-plugin reads migrated to generated wire DTOs. */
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
}
