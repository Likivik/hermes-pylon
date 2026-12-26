# HTTP Wire-Model Migration Inventory

Generated 2026-12-26 from merged `main` (`ad376a86`, PR #494).

## Summary

- **migrated**: 42
- **migrate**: 0
- **seam**: 42
- **defer**: 63
- **no-call-site**: 295
- **Total routeIds**: 442
- **Generated route descriptors**: 419 (the remaining 23 are the manually declared files/cron/sessions routes)

Classification rules:
- `migrated`: client-used route already backed by a manually declared `HttpRoute` (files/cron/sessions).
- `migrate`: client-used route with a named generated response model; next migration work.
- `seam`: raw/binary/multipart/empty-body acknowledgement or open-ended JSON; registered with a reason below.
- `defer`: client-used route whose generated response is only `JsonElement`; typed schema gap, keep existing boundary until schema improves.
- `no-call-site`: generated catalog entry only; no runtime adapter needed.

## Client-used route details

| Route | Caller(s) | Class | Generated descriptor | Generated request → response |
|---|---|---|---|---|
| `GET /api/actions/{name}/status` | HermesApi.getActionStatus (get) | defer | `getActionStatusApiActionsNameStatusGet` | `GetActionStatusApiActionsNameStatusGetRequest` → `JsonElement` |
| `GET /api/analytics/models` | HermesApi.getModelsAnalytics (get) | defer | `getModelsAnalyticsApiAnalyticsModelsGet` | `GetModelsAnalyticsApiAnalyticsModelsGetRequest` → `GetModelsAnalyticsApiAnalyticsModelsGetResponse` |
| `GET /api/analytics/usage` | HermesApi.getAnalytics (get) | defer | `getUsageAnalyticsApiAnalyticsUsageGet` | `GetUsageAnalyticsApiAnalyticsUsageGetRequest` → `GetUsageAnalyticsApiAnalyticsUsageGetResponse` |
| `GET /api/config` | HermesApi.getConfig (get) | seam | `getConfigApiConfigGet` | `GetConfigApiConfigGetRequest` → `Map<String, JsonElement>` |
| `PUT /api/config` | HermesApi.updateConfig (putUnit) | seam | `updateConfigApiConfigPut` | `UpdateConfigApiConfigPutRequest` → `JsonElement` |
| `GET /api/config/defaults` | HermesApi.getConfigDefaults (get) | migrated | `getDefaultsApiConfigDefaultsGet` | `GetDefaultsApiConfigDefaultsGetRequest` → `Map<String, JsonElement>` |
| `GET /api/config/raw` | HermesApi.getRawConfig (get) | defer | `getConfigRawApiConfigRawGet` | `GetConfigRawApiConfigRawGetRequest` → `JsonElement` |
| `PUT /api/config/raw` | HermesApi.updateRawConfig (putUnit) | seam | `updateConfigRawApiConfigRawPut` | `UpdateConfigRawApiConfigRawPutRequest` → `JsonElement` |
| `GET /api/config/schema` | HermesApi.getConfigSchema (get) | migrated | `getSchemaApiConfigSchemaGet` | `GetSchemaApiConfigSchemaGetRequest` → `GetSchemaApiConfigSchemaGetResponse` |
| `GET /api/credentials/pool` | HermesApi.getCredentialPool (get) | migrated | `listCredentialPoolApiCredentialsPoolGet` | `ListCredentialPoolApiCredentialsPoolGetRequest` → `ListCredentialPoolApiCredentialsPoolGetResponse` |
| `POST /api/credentials/pool` | HermesApi.addCredentialPoolEntry (post) | defer | `addCredentialPoolEntryApiCredentialsPoolPost` | `AddCredentialPoolEntryApiCredentialsPoolPostRequest` → `JsonElement` |
| `DELETE /api/credentials/pool/{provider}/{index}` | HermesApi.removeCredentialPoolEntry (delete) | defer | `removeCredentialPoolEntryApiCredentialsPoolProviderIndexDelete` | `RemoveCredentialPoolEntryApiCredentialsPoolProviderIndexDeleteRequest` → `JsonElement` |
| `GET /api/curator` | HermesApi.getCurator (get) | migrated | `getCuratorStatusApiCuratorGet` | `GetCuratorStatusApiCuratorGetRequest` → `GetCuratorStatusApiCuratorGetResponse` |
| `PUT /api/curator/paused` | HermesApi.setCuratorPaused (put) | defer | `setCuratorPausedApiCuratorPausedPut` | `SetCuratorPausedApiCuratorPausedPutRequest` → `JsonElement` |
| `POST /api/curator/run` | HermesApi.runCurator (post) | defer | `runCuratorApiCuratorRunPost` | `RunCuratorApiCuratorRunPostRequest` → `JsonElement` |
| `POST /api/dashboard/agent-plugins/install` | HermesApi.installPlugin (postUnit) | seam | `postAgentPluginInstallApiDashboardAgentPluginsInstallPost` | `PostAgentPluginInstallApiDashboardAgentPluginsInstallPostRequest` → `JsonElement` |
| `DELETE /api/dashboard/agent-plugins/{name}` | HermesApi.uninstallPlugin (deleteUnit) | seam | `deleteAgentPluginApiDashboardAgentPluginsNameDelete` | `DeleteAgentPluginApiDashboardAgentPluginsNameDeleteRequest` → `JsonElement` |
| `POST /api/dashboard/agent-plugins/{name}/disable` | HermesApi.disablePlugin (postUnit) | seam | `postAgentPluginDisableApiDashboardAgentPluginsNameDisablePost` | `PostAgentPluginDisableApiDashboardAgentPluginsNameDisablePostRequest` → `JsonElement` |
| `POST /api/dashboard/agent-plugins/{name}/enable` | HermesApi.enablePlugin (postUnit) | seam | `postAgentPluginEnableApiDashboardAgentPluginsNameEnablePost` | `PostAgentPluginEnableApiDashboardAgentPluginsNameEnablePostRequest` → `JsonElement` |
| `POST /api/dashboard/agent-plugins/{name}/update` | HermesApi.updatePlugin (postUnit) | seam | `postAgentPluginUpdateApiDashboardAgentPluginsNameUpdatePost` | `PostAgentPluginUpdateApiDashboardAgentPluginsNameUpdatePostRequest` → `JsonElement` |
| `PUT /api/dashboard/plugin-providers` | HermesApi.savePluginProviders (putUnit) | seam | `putPluginProvidersApiDashboardPluginProvidersPut` | `PutPluginProvidersApiDashboardPluginProvidersPutRequest` → `JsonElement` |
| `GET /api/dashboard/plugins/hub` | HermesApi.getPlugins (get) | defer | `getPluginsHubApiDashboardPluginsHubGet` | `GetPluginsHubApiDashboardPluginsHubGetRequest` → `GetPluginsHubApiDashboardPluginsHubGetResponse` |
| `GET /api/dashboard/plugins/rescan` | HermesApi.rescanPlugins (getUnit) | seam | `rescanDashboardPluginsApiDashboardPluginsRescanGet` | `RescanDashboardPluginsApiDashboardPluginsRescanGetRequest` → `RescanDashboardPluginsApiDashboardPluginsRescanGetResponse` |
| `POST /api/dashboard/plugins/{name}/visibility` | HermesApi.setPluginVisibility (postUnit) | seam | `postPluginVisibilityApiDashboardPluginsNameVisibilityPost` | `PostPluginVisibilityApiDashboardPluginsNameVisibilityPostRequest` → `JsonElement` |
| `DELETE /api/env` | HermesApi.deleteEnvVar (deleteUnit) | seam | `removeEnvVarApiEnvDelete` | `RemoveEnvVarApiEnvDeleteRequest` → `JsonElement` |
| `GET /api/env` | HermesApi.getEnvVars (get) | migrated | `getEnvVarsApiEnvGet` | `GetEnvVarsApiEnvGetRequest` → `Map<String, GetEnvVarsApiEnvGetResponseValue>` |
| `PUT /api/env` | HermesApi.updateEnvVar (putUnit) | seam | `setEnvVarApiEnvPut` | `SetEnvVarApiEnvPutRequest` → `JsonElement` |
| `POST /api/env/reveal` | HermesApi.revealEnvVar (post) | defer | `revealEnvVarApiEnvRevealPost` | `RevealEnvVarApiEnvRevealPostRequest` → `JsonElement` |
| `POST /api/gateway/restart` | HermesApi.restartGateway (postUnit) | seam | `restartGatewayApiGatewayRestartPost` | `RestartGatewayApiGatewayRestartPostRequest` → `JsonElement` |
| `POST /api/gateway/start` | HermesApi.startGateway (postUnit) | seam | `startGatewayApiGatewayStartPost` | `StartGatewayApiGatewayStartPostRequest` → `JsonElement` |
| `POST /api/gateway/stop` | HermesApi.stopGateway (postUnit) | seam | `stopGatewayApiGatewayStopPost` | `StopGatewayApiGatewayStopPostRequest` → `JsonElement` |
| `GET /api/health` | HermesApi.getHealth (get), ServerSupport.check | migrated | `getHealthApiHealthGet` | `GetHealthApiHealthGetRequest` → `GetHealthApiHealthGetResponse` |
| `POST /api/hermes/update` | HermesApi.updateHermes (post) | defer | `updateHermesApiHermesUpdatePost` | `UpdateHermesApiHermesUpdatePostRequest` → `JsonElement` |
| `GET /api/hermes/update/check` | HermesApi.checkHermesUpdate (get) | migrated | `checkHermesUpdateApiHermesUpdateCheckGet` | `CheckHermesUpdateApiHermesUpdateCheckGetRequest` → `CheckHermesUpdateApiHermesUpdateCheckGetResponse` |
| `GET /api/hermes/update/receipt` | HermesApi.getUpdateReceipt (get) | defer | `getUpdateReceiptApiHermesUpdateReceiptGet` | `GetUpdateReceiptApiHermesUpdateReceiptGetRequest` → `JsonElement` |
| `GET /api/learning/graph` | HermesApi.getLearningGraph (get) | defer | `getLearningGraphApiLearningGraphGet` | `GetLearningGraphApiLearningGraphGetRequest` → `GetLearningGraphApiLearningGraphGetResponse` |
| `GET /api/logs` | HermesApi.getLogs (get) | migrated | `getLogsApiLogsGet` | `GetLogsApiLogsGetRequest` → `GetLogsApiLogsGetResponse` |
| `GET /api/mcp/catalog` | HermesApi.getMcpCatalog (get) | defer | `listRemovedCatalogApiMcpCatalogGet` | `ListRemovedCatalogApiMcpCatalogGetRequest` → `ListRemovedCatalogApiMcpCatalogGetResponse` |
| `POST /api/mcp/catalog/install` | HermesApi.installMcpCatalogEntry (post) | defer | `installRemovedCatalogEntryApiMcpCatalogInstallPost` | `InstallRemovedCatalogEntryApiMcpCatalogInstallPostRequest` → `JsonElement` |
| `GET /api/mcp/oauth/flows/{flow_id}` | HermesApi.getMcpOAuthFlowStatus (get) | defer | `mcpOauthFlowStatusApiMcpOauthFlowsFlowIdGet` | `McpOauthFlowStatusApiMcpOauthFlowsFlowIdGetRequest` → `JsonElement` |
| `GET /api/mcp/servers` | HermesApi.getMcpServers (get) | defer | `listMcpServersApiMcpServersGet` | `ListMcpServersApiMcpServersGetRequest` → `ListMcpServersApiMcpServersGetResponse` |
| `POST /api/mcp/servers` | HermesApi.addMcpServer (post) | defer | `addMcpServerApiMcpServersPost` | `AddMcpServerApiMcpServersPostRequest` → `JsonElement` |
| `DELETE /api/mcp/servers/{name}` | HermesApi.deleteMcpServer (deleteUnit) | seam | `removeMcpServerApiMcpServersNameDelete` | `RemoveMcpServerApiMcpServersNameDeleteRequest` → `JsonElement` |
| `POST /api/mcp/servers/{name}/auth` | HermesApi.authMcpServer (post) | defer | `authMcpServerApiMcpServersNameAuthPost` | `AuthMcpServerApiMcpServersNameAuthPostRequest` → `JsonElement` |
| `PUT /api/mcp/servers/{name}/enabled` | HermesApi.toggleMcpServer (putUnit) | seam | `setMcpServerEnabledApiMcpServersNameEnabledPut` | `SetMcpServerEnabledApiMcpServersNameEnabledPutRequest` → `JsonElement` |
| `POST /api/mcp/servers/{name}/test` | HermesApi.testMcpServer (post) | defer | `testMcpServerApiMcpServersNameTestPost` | `TestMcpServerApiMcpServersNameTestPostRequest` → `JsonElement` |
| `GET /api/memory` | HermesApi.getMemory (get) | migrated | `getMemoryStatusApiMemoryGet` | `GetMemoryStatusApiMemoryGetRequest` → `GetMemoryStatusApiMemoryGetResponse` |
| `POST /api/memory/reset` | HermesApi.resetMemory (post) | defer | `resetMemoryApiMemoryResetPost` | `ResetMemoryApiMemoryResetPostRequest` → `JsonElement` |
| `GET /api/messaging/platforms` | HermesApi.getMessagingPlatforms (get) | defer | `getMessagingPlatformsApiMessagingPlatformsGet` | `GetMessagingPlatformsApiMessagingPlatformsGetRequest` → `GetMessagingPlatformsApiMessagingPlatformsGetResponse` |
| `PUT /api/messaging/platforms/{platform_id}` | HermesApi.configurePlatform (putUnit) | seam | `updateMessagingPlatformApiMessagingPlatformsPlatformIdPut` | `UpdateMessagingPlatformApiMessagingPlatformsPlatformIdPutRequest` → `JsonElement` |
| `POST /api/messaging/platforms/{platform_id}/test` | HermesApi.testMessagingPlatform (post) | defer | `testMessagingPlatformApiMessagingPlatformsPlatformIdTestPost` | `TestMessagingPlatformApiMessagingPlatformsPlatformIdTestPostRequest` → `JsonElement` |
| `POST /api/messaging/telegram/onboarding/start` | HermesApi.startTelegramOnboarding (post) | defer | `startTelegramOnboardingApiMessagingTelegramOnboardingStartPost` | `StartTelegramOnboardingApiMessagingTelegramOnboardingStartPostRequest` → `JsonElement` |
| `DELETE /api/messaging/telegram/onboarding/{pairing_id}` | HermesApi.cancelTelegramOnboarding (deleteUnit) | seam | `cancelTelegramOnboardingApiMessagingTelegramOnboardingPairingIdDelete` | `CancelTelegramOnboardingApiMessagingTelegramOnboardingPairingIdDeleteRequest` → `JsonElement` |
| `GET /api/messaging/telegram/onboarding/{pairing_id}` | HermesApi.getTelegramOnboardingStatus (get) | defer | `getTelegramOnboardingStatusApiMessagingTelegramOnboardingPairingIdGet` | `GetTelegramOnboardingStatusApiMessagingTelegramOnboardingPairingIdGetRequest` → `JsonElement` |
| `POST /api/messaging/telegram/onboarding/{pairing_id}/apply` | HermesApi.applyTelegramOnboarding (post) | defer | `applyTelegramOnboardingApiMessagingTelegramOnboardingPairingIdApplyPost` | `ApplyTelegramOnboardingApiMessagingTelegramOnboardingPairingIdApplyPostRequest` → `JsonElement` |
| `GET /api/model/auxiliary` | HermesApi.getAuxiliaryModels (get) | migrated | `getAuxiliaryModelsApiModelAuxiliaryGet` | `GetAuxiliaryModelsApiModelAuxiliaryGetRequest` → `GetAuxiliaryModelsApiModelAuxiliaryGetResponse` |
| `GET /api/model/info` | HermesApi.getModelInfo (get) | migrated | `getModelInfoApiModelInfoGet` | `GetModelInfoApiModelInfoGetRequest` → `GetModelInfoApiModelInfoGetResponse` |
| `GET /api/model/moa` | HermesApi.getMoaModels (get) | defer | `getMoaModelsApiModelMoaGet` | `GetMoaModelsApiModelMoaGetRequest` → `GetMoaModelsApiModelMoaGetResponse` |
| `PUT /api/model/moa` | HermesApi.saveMoaModels (put) | defer | `setMoaModelsApiModelMoaPut` | `SetMoaModelsApiModelMoaPutRequest` → `JsonElement` |
| `GET /api/model/options` | HermesApi.getModelOptions (get) | defer | `getModelOptionsApiModelOptionsGet` | `GetModelOptionsApiModelOptionsGetRequest` → `GetModelOptionsApiModelOptionsGetResponse` |
| `POST /api/model/set` | HermesApi.setModelAssignment (post) | defer | `setModelAssignmentApiModelSetPost` | `SetModelAssignmentApiModelSetPostRequest` → `JsonElement` |
| `POST /api/ops/backup` | HermesApi.triggerBackup (post) | defer | `runBackupApiOpsBackupPost` | `RunBackupApiOpsBackupPostRequest` → `JsonElement` |
| `GET /api/ops/backup/download` | HermesApi.downloadBackup (getBytes) | seam | `downloadDashboardBackupApiOpsBackupDownloadGet` | `DownloadDashboardBackupApiOpsBackupDownloadGetRequest` → `JsonElement` |
| `GET /api/ops/checkpoints` | HermesApi.getCheckpoints (get) | defer | `listCheckpointsApiOpsCheckpointsGet` | `ListCheckpointsApiOpsCheckpointsGetRequest` → `ListCheckpointsApiOpsCheckpointsGetResponse` |
| `POST /api/ops/checkpoints/prune` | HermesApi.pruneCheckpoints (post) | defer | `pruneCheckpointsApiOpsCheckpointsPrunePost` | `PruneCheckpointsApiOpsCheckpointsPrunePostRequest` → `JsonElement` |
| `POST /api/ops/config-migrate` | HermesApi.runConfigMigrate (post) | defer | `runConfigMigrateApiOpsConfigMigratePost` | `RunConfigMigrateApiOpsConfigMigratePostRequest` → `JsonElement` |
| `POST /api/ops/debug-share` | HermesApi.runDebugShare (post) | defer | `runDebugShareEndpointApiOpsDebugSharePost` | `RunDebugShareEndpointApiOpsDebugSharePostRequest` → `JsonElement` |
| `POST /api/ops/doctor` | HermesApi.runDoctor (post) | defer | `runDoctorApiOpsDoctorPost` | `RunDoctorApiOpsDoctorPostRequest` → `JsonElement` |
| `POST /api/ops/dump` | HermesApi.runDump (post) | defer | `runDumpApiOpsDumpPost` | `RunDumpApiOpsDumpPostRequest` → `JsonElement` |
| `DELETE /api/ops/hooks` | HermesApi.deleteHook (delete) | defer | `deleteHookApiOpsHooksDelete` | `DeleteHookApiOpsHooksDeleteRequest` → `JsonElement` |
| `GET /api/ops/hooks` | HermesApi.getHooks (get) | defer | `listHooksApiOpsHooksGet` | `ListHooksApiOpsHooksGetRequest` → `ListHooksApiOpsHooksGetResponse` |
| `POST /api/ops/hooks` | HermesApi.createHook (post) | defer | `createHookApiOpsHooksPost` | `CreateHookApiOpsHooksPostRequest` → `JsonElement` |
| `POST /api/ops/import` | HermesApi.runImport (post) | defer | `runImportApiOpsImportPost` | `RunImportApiOpsImportPostRequest` → `JsonElement` |
| `POST /api/ops/prompt-size` | HermesApi.runPromptSize (post) | defer | `runPromptSizeApiOpsPromptSizePost` | `RunPromptSizeApiOpsPromptSizePostRequest` → `JsonElement` |
| `POST /api/ops/security-audit` | HermesApi.runSecurityAudit (post) | defer | `runSecurityAuditApiOpsSecurityAuditPost` | `RunSecurityAuditApiOpsSecurityAuditPostRequest` → `JsonElement` |
| `GET /api/plugins/hermes-achievements/achievements` | HermesApi.getAchievements (get) | migrated | `achievementsApiPluginsHermesAchievementsAchievementsGet` | `AchievementsApiPluginsHermesAchievementsAchievementsGetRequest` → `AchievementsApiPluginsHermesAchievementsAchievementsGetResponse` |
| `GET /api/plugins/hermes-achievements/recent-unlocks` | HermesApi.getRecentUnlocks (get) | migrated | `recentUnlocksApiPluginsHermesAchievementsRecentUnlocksGet` | `RecentUnlocksApiPluginsHermesAchievementsRecentUnlocksGetRequest` → `List<RecentUnlocksApiPluginsHermesAchievementsRecentUnlocksGetResponseItem>` |
| `POST /api/plugins/hermes-achievements/rescan` | HermesApi.rescanAchievements (post) | defer | `rescanApiPluginsHermesAchievementsRescanPost` | `RescanApiPluginsHermesAchievementsRescanPostRequest` → `JsonElement` |
| `POST /api/plugins/hermes-achievements/reset-state` | HermesApi.resetAchievementState (postUnit) | seam | `resetStateApiPluginsHermesAchievementsResetStatePost` | `ResetStateApiPluginsHermesAchievementsResetStatePostRequest` → `JsonElement` |
| `GET /api/plugins/hermes-achievements/scan-status` | HermesApi.getAchievementScanStatus (get) | migrated | `scanStatusApiPluginsHermesAchievementsScanStatusGet` | `ScanStatusApiPluginsHermesAchievementsScanStatusGetRequest` → `ScanStatusApiPluginsHermesAchievementsScanStatusGetResponse` |
| `GET /api/plugins/kanban/board` | HermesApi.getKanbanBoard (get) | defer | `getBoardEndpointApiPluginsKanbanBoardGet` | `GetBoardEndpointApiPluginsKanbanBoardGetRequest` → `GetBoardEndpointApiPluginsKanbanBoardGetResponse` |
| `GET /api/plugins/kanban/boards` | HermesApi.getKanbanBoards (get) | seam | `listBoardsApiPluginsKanbanBoardsGet` | `ListBoardsApiPluginsKanbanBoardsGetRequest` → `ListBoardsApiPluginsKanbanBoardsGetResponse` |
| `POST /api/plugins/kanban/boards/{slug}/switch` | HermesApi.switchKanbanBoard (postUnit) | seam | `switchBoardApiPluginsKanbanBoardsSlugSwitchPost` | `SwitchBoardApiPluginsKanbanBoardsSlugSwitchPostRequest` → `JsonElement` |
| `POST /api/plugins/kanban/tasks` | HermesApi.createKanbanTask (post) | defer | `createTaskApiPluginsKanbanTasksPost` | `CreateTaskApiPluginsKanbanTasksPostRequest` → `JsonElement` |
| `PATCH /api/plugins/kanban/tasks/{task_id}` | HermesApi.updateKanbanTask (patchUnit) | seam | `updateTaskApiPluginsKanbanTasksTaskIdPatch` | `UpdateTaskApiPluginsKanbanTasksTaskIdPatchRequest` → `JsonElement` |
| `GET /api/portal` | HermesApi.getPortal (get) | migrated | `getPortalStatusApiPortalGet` | `GetPortalStatusApiPortalGetRequest` → `GetPortalStatusApiPortalGetResponse` |
| `GET /api/profiles` | HermesApi.getProfiles (get) | defer | `listProfilesEndpointApiProfilesGet` | `ListProfilesEndpointApiProfilesGetRequest` → `ListProfilesEndpointApiProfilesGetResponse` |
| `POST /api/profiles` | HermesApi.createProfile (postUnit) | seam | `createProfileEndpointApiProfilesPost` | `CreateProfileEndpointApiProfilesPostRequest` → `JsonElement` |
| `GET /api/profiles/active` | HermesApi.getActiveProfile (get) | migrated | `getActiveProfileEndpointApiProfilesActiveGet` | `GetActiveProfileEndpointApiProfilesActiveGetRequest` → `GetActiveProfileEndpointApiProfilesActiveGetResponse` |
| `POST /api/profiles/active` | HermesApi.setActiveProfile (postUnit) | seam | `setActiveProfileEndpointApiProfilesActivePost` | `SetActiveProfileEndpointApiProfilesActivePostRequest` → `JsonElement` |
| `PUT /api/profiles/{name}/description` | HermesApi.updateProfileDescription (putUnit) | seam | `updateProfileDescriptionEndpointApiProfilesNameDescriptionPut` | `UpdateProfileDescriptionEndpointApiProfilesNameDescriptionPutRequest` → `JsonElement` |
| `PUT /api/profiles/{name}/model` | HermesApi.updateProfileModel (putUnit) | seam | `updateProfileModelEndpointApiProfilesNameModelPut` | `UpdateProfileModelEndpointApiProfilesNameModelPutRequest` → `JsonElement` |
| `GET /api/profiles/{name}/soul` | HermesApi.getProfileSoul (get) | migrated | `getProfileSoulApiProfilesNameSoulGet` | `GetProfileSoulApiProfilesNameSoulGetRequest` → `GetProfileSoulApiProfilesNameSoulGetResponse` |
| `PUT /api/profiles/{name}/soul` | HermesApi.updateProfileSoul (putUnit) | seam | `updateProfileSoulApiProfilesNameSoulPut` | `UpdateProfileSoulApiProfilesNameSoulPutRequest` → `JsonElement` |
| `GET /api/providers/oauth` | HermesApi.getOAuthProviders (get) | defer | `listOauthProvidersApiProvidersOauthGet` | `ListOauthProvidersApiProvidersOauthGetRequest` → `ListOauthProvidersApiProvidersOauthGetResponse` |
| `DELETE /api/providers/oauth/sessions/{session_id}` | HermesApi.cancelOAuthSession (deleteUnit) | seam | `cancelOauthSessionApiProvidersOauthSessionsSessionIdDelete` | `CancelOauthSessionApiProvidersOauthSessionsSessionIdDeleteRequest` → `JsonElement` |
| `DELETE /api/providers/oauth/{provider_id}` | HermesApi.disconnectOAuthProvider (deleteUnit) | seam | `disconnectOauthProviderApiProvidersOauthProviderIdDelete` | `DisconnectOauthProviderApiProvidersOauthProviderIdDeleteRequest` → `JsonElement` |
| `GET /api/providers/oauth/{provider_id}/poll/{session_id}` | HermesApi.pollOAuthSession (get) | defer | `pollOauthSessionApiProvidersOauthProviderIdPollSessionIdGet` | `PollOauthSessionApiProvidersOauthProviderIdPollSessionIdGetRequest` → `JsonElement` |
| `POST /api/providers/oauth/{provider_id}/start` | HermesApi.startOAuthLogin (post) | defer | `startOauthLoginApiProvidersOauthProviderIdStartPost` | `StartOauthLoginApiProvidersOauthProviderIdStartPostRequest` → `JsonElement` |
| `POST /api/providers/oauth/{provider_id}/submit` | HermesApi.submitOAuthCode (post) | defer | `submitOauthCodeApiProvidersOauthProviderIdSubmitPost` | `SubmitOauthCodeApiProvidersOauthProviderIdSubmitPostRequest` → `JsonElement` |
| `POST /api/sessions/bulk-delete` | HermesApi.bulkDeleteSessions (post) | defer | `bulkDeleteSessionsEndpointApiSessionsBulkDeletePost` | `BulkDeleteSessionsEndpointApiSessionsBulkDeletePostRequest` → `JsonElement` |
| `POST /api/sessions/prune` | HermesApi.pruneSessions (postUnit) | seam | `pruneSessionsEndpointApiSessionsPrunePost` | `PruneSessionsEndpointApiSessionsPrunePostRequest` → `JsonElement` |
| `PATCH /api/sessions/{session_id}` | HermesApi.renameSession (patchUnit) | seam | `renameSessionEndpointApiSessionsSessionIdPatch` | `RenameSessionEndpointApiSessionsSessionIdPatchRequest` → `JsonElement` |
| `GET /api/skills` | HermesApi.getSkills (get) | defer | `getSkillsApiSkillsGet` | `GetSkillsApiSkillsGetRequest` → `List<GetSkillsApiSkillsGetResponseItem>` |
| `GET /api/skills/content` | HermesApi.getSkillContent (get) | defer | `getSkillContentApiSkillsContentGet` | `GetSkillContentApiSkillsContentGetRequest` → `JsonElement` |
| `PUT /api/skills/content` | HermesApi.saveSkillContent (putUnit) | seam | `updateSkillContentApiSkillsContentPut` | `UpdateSkillContentApiSkillsContentPutRequest` → `JsonElement` |
| `POST /api/skills/hub/install` | HermesApi.installHubSkill (post) | defer | `installSkillHubApiSkillsHubInstallPost` | `InstallSkillHubApiSkillsHubInstallPostRequest` → `JsonElement` |
| `GET /api/skills/hub/preview` | HermesApi.previewHubSkill (get) | defer | `previewSkillHubApiSkillsHubPreviewGet` | `PreviewSkillHubApiSkillsHubPreviewGetRequest` → `JsonElement` |
| `GET /api/skills/hub/scan` | HermesApi.scanHubSkill (get) | defer | `scanSkillHubApiSkillsHubScanGet` | `ScanSkillHubApiSkillsHubScanGetRequest` → `JsonElement` |
| `GET /api/skills/hub/search` | HermesApi.searchSkillsHub (get) | defer | `searchSkillsHubApiSkillsHubSearchGet` | `SearchSkillsHubApiSkillsHubSearchGetRequest` → `SearchSkillsHubApiSkillsHubSearchGetResponse` |
| `GET /api/skills/hub/sources` | HermesApi.getHubSources (get) | seam | `listSkillsHubSourcesApiSkillsHubSourcesGet` | `ListSkillsHubSourcesApiSkillsHubSourcesGetRequest` → `ListSkillsHubSourcesApiSkillsHubSourcesGetResponse` |
| `POST /api/skills/hub/uninstall` | HermesApi.uninstallHubSkill (post) | defer | `uninstallSkillHubApiSkillsHubUninstallPost` | `UninstallSkillHubApiSkillsHubUninstallPostRequest` → `JsonElement` |
| `POST /api/skills/hub/update` | HermesApi.updateSkillsFromHub (post) | defer | `updateSkillsHubApiSkillsHubUpdatePost` | `UpdateSkillsHubApiSkillsHubUpdatePostRequest` → `JsonElement` |
| `PUT /api/skills/toggle` | HermesApi.toggleSkill (putUnit) | seam | `toggleSkillApiSkillsTogglePut` | `ToggleSkillApiSkillsTogglePutRequest` → `JsonElement` |
| `GET /api/status` | HermesApi.getStatus (get) | seam | `getStatusApiStatusGet` | `GetStatusApiStatusGetRequest` → `GetStatusApiStatusGetResponse` |
| `GET /api/system/stats` | HermesApi.getSystemStats (get) | defer | `getSystemStatsApiSystemStatsGet` | `GetSystemStatsApiSystemStatsGetRequest` → `GetSystemStatsApiSystemStatsGetResponse` |
| `GET /api/tools/toolsets` | HermesApi.getToolsets (get) | migrated | `getToolsetsApiToolsToolsetsGet` | `GetToolsetsApiToolsToolsetsGetRequest` → `List<GetToolsetsApiToolsToolsetsGetResponseItem>` |
| `PUT /api/tools/toolsets/{name}` | HermesApi.toggleToolset (putUnit) | seam | `toggleToolsetApiToolsToolsetsNamePut` | `ToggleToolsetApiToolsToolsetsNamePutRequest` → `JsonElement` |
| `GET /api/webhooks` | HermesApi.getWebhooks (get) | migrated | `listWebhooksApiWebhooksGet` | `ListWebhooksApiWebhooksGetRequest` → `ListWebhooksApiWebhooksGetResponse` |
| `POST /api/webhooks` | HermesApi.createWebhook (post) | defer | `createWebhookApiWebhooksPost` | `CreateWebhookApiWebhooksPostRequest` → `JsonElement` |
| `POST /api/webhooks/enable` | HermesApi.toggleWebhooks (postUnit) | seam | `enableWebhooksApiWebhooksEnablePost` | `EnableWebhooksApiWebhooksEnablePostRequest` → `JsonElement` |
| `DELETE /api/webhooks/{name}` | HermesApi.deleteWebhook (delete) | defer | `deleteWebhookApiWebhooksNameDelete` | `DeleteWebhookApiWebhooksNameDeleteRequest` → `JsonElement` |
| `PUT /api/webhooks/{name}/enabled` | HermesApi.setWebhookEnabled (putUnit) | seam | `setWebhookEnabledApiWebhooksNameEnabledPut` | `SetWebhookEnabledApiWebhooksNameEnabledPutRequest` → `JsonElement` |
| `POST /auth/password-login` | HermesApi.loginWithPassword (postRawJsonUnit) | seam | `authPasswordLoginAuthPasswordLoginPost` | `AuthPasswordLoginAuthPasswordLoginPostRequest` → `AuthPasswordLoginAuthPasswordLoginPostResponse` |

## Seam and defer register

| Route | Class | Reason | Removal condition |
|---|---|---|---|
| `GET /api/actions/{name}/status` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `PUT /api/config` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `GET /api/config/raw` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `PUT /api/config/raw` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/credentials/pool` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `DELETE /api/credentials/pool/{provider}/{index}` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `PUT /api/curator/paused` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/curator/run` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/dashboard/agent-plugins/install` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `DELETE /api/dashboard/agent-plugins/{name}` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/dashboard/agent-plugins/{name}/disable` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/dashboard/agent-plugins/{name}/enable` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/dashboard/agent-plugins/{name}/update` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `PUT /api/dashboard/plugin-providers` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `GET /api/dashboard/plugins/rescan` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/dashboard/plugins/{name}/visibility` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `DELETE /api/env` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `PUT /api/env` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/env/reveal` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/gateway/restart` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/gateway/start` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/gateway/stop` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/hermes/update` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `GET /api/hermes/update/receipt` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/mcp/catalog/install` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `GET /api/mcp/oauth/flows/{flow_id}` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/mcp/servers` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `DELETE /api/mcp/servers/{name}` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/mcp/servers/{name}/auth` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `PUT /api/mcp/servers/{name}/enabled` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/mcp/servers/{name}/test` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/memory/reset` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `PUT /api/messaging/platforms/{platform_id}` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/messaging/platforms/{platform_id}/test` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/messaging/telegram/onboarding/start` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `DELETE /api/messaging/telegram/onboarding/{pairing_id}` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `GET /api/messaging/telegram/onboarding/{pairing_id}` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/messaging/telegram/onboarding/{pairing_id}/apply` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `PUT /api/model/moa` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/model/set` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/ops/backup` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `GET /api/ops/backup/download` | seam | Binary response; must not be JSON-decoded. | Stay raw bytes. |
| `POST /api/ops/checkpoints/prune` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/ops/config-migrate` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/ops/debug-share` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/ops/doctor` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/ops/dump` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `DELETE /api/ops/hooks` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/ops/hooks` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/ops/import` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/ops/prompt-size` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/ops/security-audit` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/plugins/hermes-achievements/rescan` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/plugins/hermes-achievements/reset-state` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/plugins/kanban/boards/{slug}/switch` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/plugins/kanban/tasks` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `PATCH /api/plugins/kanban/tasks/{task_id}` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/profiles` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/profiles/active` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `PUT /api/profiles/{name}/description` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `PUT /api/profiles/{name}/model` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `PUT /api/profiles/{name}/soul` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `DELETE /api/providers/oauth/sessions/{session_id}` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `DELETE /api/providers/oauth/{provider_id}` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `GET /api/providers/oauth/{provider_id}/poll/{session_id}` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/providers/oauth/{provider_id}/start` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/providers/oauth/{provider_id}/submit` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/sessions/bulk-delete` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/sessions/prune` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `PATCH /api/sessions/{session_id}` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `GET /api/skills/content` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `PUT /api/skills/content` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/skills/hub/install` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `GET /api/skills/hub/preview` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `GET /api/skills/hub/scan` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/skills/hub/uninstall` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/skills/hub/update` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `PUT /api/skills/toggle` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `PUT /api/tools/toolsets/{name}` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /api/webhooks` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `POST /api/webhooks/enable` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `DELETE /api/webhooks/{name}` | defer | Generated response is `JsonElement` (no typed wire model in generated schema). | Revisit when the generated response schema emits a named model. |
| `PUT /api/webhooks/{name}/enabled` | seam | Empty-body/Unit acknowledgement or open-ended JSON request/response; generated response is `JsonElement`. | Keep explicit seam until the gateway returns a typed body or the endpoint gains a typed contract. |
| `POST /auth/password-login` | seam | Raw JSON login; 401/403 are caller-classified and error body is FastAPI detail, not a typed response. | Keep until login gets a typed command result that preserves 401 classification. |

| `GET /api/analytics/models` | defer | Generated cost fields are integer-typed (`Long`) while current payloads/fixtures carry decimal `0.0`; generated decode would reject them. Keep existing boundary until schema emits a double or a documented override lands. | Revisit when the generated response schema emits a named model. |
| `GET /api/analytics/usage` | defer | Generated `total_actual_cost` is integer-typed while payloads carry decimal; `top_skills` is open `JsonElement` in generated schema. Keep existing boundary until schema emits numeric fields and typed skill entries. | Revisit when the generated response schema emits a named model. |
| `GET /api/config` | seam | Generated descriptor always serializes `include_defaults=true`; existing client sends bare `GET /api/config`. Query contract differs; response is `Map<String, JsonElement>` with no duplicate serializer. Keep manual path until descriptor supports omitting defaults. | Keep explicit seam until the generated contract matches the client payload/query. |
| `GET /api/dashboard/plugins/hub` | defer | Generated response leaves plugin fields open (`JsonElement`) and omits domain fields; keep until schema emits a typed plugin model. | Revisit when the generated response schema emits a named model. |
| `GET /api/learning/graph` | defer | Generated nodes/edges/memory fields are open `JsonElement`; keep until schema emits typed graph models. | Revisit when the generated response schema emits a named model. |
| `GET /api/mcp/catalog` | defer | Generated response leaves catalog fields open (`JsonElement`); keep until schema emits a typed catalog model. | Revisit when the generated response schema emits a named model. |
| `GET /api/mcp/servers` | defer | Generated response leaves server config open (`JsonElement`) and omits fields; keep until schema emits a typed model. | Revisit when the generated response schema emits a named model. |
| `GET /api/messaging/platforms` | defer | Generated response omits `expires_at` and leaves home channel/error fields open; keep until schema catches up. | Revisit when the generated response schema emits a named model. |
| `GET /api/model/moa` | defer | Generated response omits assignment fields and leaves entries open; keep until schema emits a typed MoA model. | Revisit when the generated response schema emits a named model. |
| `GET /api/model/options` | defer | Generated response omits `capabilities` and other domain fields; keep until schema catches up. | Revisit when the generated response schema emits a named model. |
| `GET /api/ops/checkpoints` | defer | Generated list entries contain open `JsonElement` fields; keep until schema emits a typed checkpoint model. | Revisit when the generated response schema emits a named model. |
| `GET /api/ops/hooks` | defer | Generated list entries contain open `JsonElement` fields; keep until schema emits a typed hook model. | Revisit when the generated response schema emits a named model. |
| `GET /api/plugins/kanban/board` | defer | Generated response leaves tasks/tenants open (`JsonElement`) and omits board fields; keep until schema emits a typed board model. | Revisit when the generated response schema emits a named model. |
| `GET /api/plugins/kanban/boards` | seam | Generated descriptor always serializes `include_archived=false`; existing client sends bare `GET /api/plugins/kanban/boards`. Keep manual path until descriptor supports omitting the optional query. | Keep explicit seam until the generated contract matches the client payload/query. |
| `GET /api/profiles` | defer | Generated response omits `canonical_session`, `last_session`, and `worker_session`; keep the domain boundary as decided in Phase 1. | Revisit when the generated response schema emits a named model. |
| `GET /api/providers/oauth` | defer | Generated response omits the error field and leaves some provider fields open; keep until schema catches up. | Revisit when the generated response schema emits a named model. |
| `GET /api/skills` | defer | Generated response omits four domain fields; keep until schema catches up. | Revisit when the generated response schema emits a named model. |
| `GET /api/skills/hub/search` | defer | Generated response leaves skill entry fields open (`JsonElement`); keep until schema emits a typed search result model. | Revisit when the generated response schema emits a named model. |
| `GET /api/skills/hub/sources` | seam | Generated response envelope does not match the current array payload shape; keep manual boundary until the generated contract matches the live payload. | Keep explicit seam until the generated contract matches the client payload/query. |

| `GET /api/status` | seam | Generated `gateway_platforms` DTO models only `api_server`/`webhook`/`telegram`, so arbitrary platform keys (for example `discord`) are dropped, and malformed pressure blocks no longer degrade the same way. | Keep the domain status serializer until the generated schema models platform keys as an open map and matches pressure degradation. |
| `GET /api/system/stats` | defer | Generated `uptime_seconds` is integer-typed (`Long`) while current payloads and fixtures carry decimal values (for example `86400.0`). | Revisit when the generated schema emits a double or a documented override lands. |

## Model serialization census

Files outside `generated/` that still declare `@Serializable`:

- `ActionResponse.kt`
- `ActionStatusResponse.kt`
- `AnalyticsResponses.kt`
- `Attachment.kt`
- `BillingModels.kt`
- `CheckpointsResponse.kt`
- `Config.kt`
- `DebugShareResponse.kt`
- `DoctorResponse.kt`
- `EnvVarConfig.kt`
- `HookResponse.kt`
- `Kanban.kt`
- `LearningGraphModels.kt`
- `McpServer.kt`
- `MemoryResponse.kt`
- `MessagingPlatform.kt`
- `ModelAssignment.kt`
- `ModelOption.kt`
- `OAuthProvider.kt`
- `PluginInfo.kt`
- `Profile.kt`
- `SaveSkillContentRequest.kt`
- `SessionListResponse.kt`
- `SessionLiveStatus.kt`
- `Skill.kt`
- `SkillContentResponse.kt`
- `ToggleRequest.kt`
- `ToggleSkillRequest.kt`
- `Toolset.kt`
- `UpdateReceiptResponse.kt`
- `Webhook.kt`
- `data/remote/AuthPayloads.kt` (seam: raw login payload + ticket response)

## Phase 1 compatibility slice (2026-12-26)

Implemented on the first PR branch: `GET /api/health`, `GET /api/logs`, `GET /api/profiles/active`,
`GET /api/profiles/{name}/soul`, plus empty-body writes `POST /api/profiles/active` and
`PUT /api/profiles/{name}/soul`.

### Route-adoption decision

**ADOPT generated route descriptors for all six endpoints in the slice.** Tests cover generated
request and response encoding, path/query construction, required-field failure, unknown-key
behavior, empty-body success, gateway error mapping, fixture drift, and the existing cancellation
coverage. The two empty-body writes keep their public `GatewayResponse<Unit>` contract through a
small per-domain acknowledgement mapper over the generated descriptor; no manual `HttpRoute` is
declared, so the 442-route manifest stays unique and unchanged.

### Serializer disposition

- Removed `@Serializable` from `HealthResponse`, `LogResponse`, `ActiveProfileResponse`,
  `ProfileSoulResponse`, `SetActiveProfileRequest`, and `UpdateProfileSoulRequest`.
- Added pure mappers in `HealthDomain.kt`, `LogsDomain.kt`, and `ProfilesWireMapping.kt`;
  missing required `active` / `content` fields fail with `SerializationException`.
- `displayVersion` remains an ignored extra on the generated health DTO (same behavior as before).
- Logs mapper maps the generated `lines` field; the generated schema has no legacy `logs` key.

## Phase 2 compatibility wave (2026-12-26)

Migrated 15 clean read routes to generated request/response DTOs behind explicit mappers:
`GET /api/config/defaults`, `GET /api/config/schema`, `GET /api/credentials/pool`, `GET /api/curator`,
`GET /api/env`, `GET /api/hermes/update/check`, `GET /api/memory`, `GET /api/model/auxiliary`,
`GET /api/model/info`, `GET /api/plugins/hermes-achievements/achievements`,
`GET /api/plugins/hermes-achievements/recent-unlocks`, `GET /api/plugins/hermes-achievements/scan-status`,
`GET /api/portal`, `GET /api/tools/toolsets`, and `GET /api/webhooks`.

- `GET /api/status` moved back to `seam`: the generated `gateway_platforms` DTO drops arbitrary
  platform keys (existing tests send `discord`) and does not preserve malformed pressure degradation;
  the original domain serializer is restored.
- `GET /api/system/stats` moved to `defer`: the generated `uptime_seconds` field is `Long` while the
  existing payload/fixture uses a decimal; the original domain serializer is restored.

- Added per-domain transport classes (`ConfigDomain`, `SystemDomain`, `ModelsDomain`, `PluginsDomain`,
  `OperationsDomain`) and explicit wire-to-domain mappers in `RemainingWireMapping.kt` plus
  `WireMappingSupport.kt`.
- Removed `@Serializable` from migrated response models where no remaining route serializes them;
  `WebhookSubscription` keeps its serializer because `POST /api/webhooks` is still a deferred route.
- Kept `getConfig` and `getKanbanBoards` as registered seams because the generated descriptors always
  serialize default query flags (`include_defaults=true`, `include_archived=false`) that the current
  client does not send.
- Reclassified the remaining 21 reads: 17 to `defer` (open `JsonElement` fields, missing domain
  fields, integer-typed analytics/system-stat numbers versus decimal payloads) and 4 to `seam`
  (query contract, payload envelope, or arbitrary platform-key mismatch).
- Route adoption decision: adopt generated descriptors only where request path/query writing is proven
  identical to the existing client; otherwise keep the manual boundary and record the seam.
- Tests added in `RemainingWireMappingTest.kt`; existing `HermesApiTest` request-path tests and
  `HttpFixtureDriftTest` generated serializer specs stay green.

## Seam dispositions

- `GET /api/config` / `GET /api/plugins/kanban/boards` / `GET /api/skills/hub/sources`: seam — generated descriptors force default query flags or a different response envelope; keep the manual boundary until the contract matches.
- `getAnalytics` / `getModelsAnalytics`: defer — generated cost fields are integer-typed while live payloads carry decimals; `top_skills` is also open JSON.
- `AuthPayloads.kt`: seam — password-login request JSON is prebuilt raw JSON; WebSocket ticket response is a small raw decode. Keep until login/ticket get typed generated contracts.
- `ServerSupport.kt`: migrated — `HealthResponse` now maps from the generated health response via `HealthWireMapping.kt`; no `@Serializable` remains on the domain model.
- `ChatApi.kt`: not a wire seam — it is the UI-facing slice interface for sessions/model reads; methods delegate through the migrated session/model boundaries. No streaming methods are present.

## All routeIds

| Route | Class | Generated descriptor | Generated request → response |
|---|---|---|---|
| `GET /api/actions/{name}/status` | defer | `getActionStatusApiActionsNameStatusGet` | `GetActionStatusApiActionsNameStatusGetRequest` → `JsonElement` |
| `GET /api/analytics/models` | defer | `getModelsAnalyticsApiAnalyticsModelsGet` | `GetModelsAnalyticsApiAnalyticsModelsGetRequest` → `GetModelsAnalyticsApiAnalyticsModelsGetResponse` |
| `GET /api/analytics/usage` | defer | `getUsageAnalyticsApiAnalyticsUsageGet` | `GetUsageAnalyticsApiAnalyticsUsageGetRequest` → `GetUsageAnalyticsApiAnalyticsUsageGetResponse` |
| `GET /api/audio/elevenlabs/voices` | no-call-site | `getElevenlabsVoicesApiAudioElevenlabsVoicesGet` | `GetElevenlabsVoicesApiAudioElevenlabsVoicesGetRequest` → `GetElevenlabsVoicesApiAudioElevenlabsVoicesGetResponse` |
| `POST /api/audio/speak` | no-call-site | `speakTextApiAudioSpeakPost` | `SpeakTextApiAudioSpeakPostRequest` → `JsonElement` |
| `POST /api/audio/stt-lease` | no-call-site | `sttLeaseApiAudioSttLeasePost` | `SttLeaseApiAudioSttLeasePostRequest` → `JsonElement` |
| `POST /api/audio/transcribe` | no-call-site | `transcribeAudioUploadApiAudioTranscribePost` | `TranscribeAudioUploadApiAudioTranscribePostRequest` → `JsonElement` |
| `POST /api/audio/tts-lease` | no-call-site | `ttsLeaseApiAudioTtsLeasePost` | `TtsLeaseApiAudioTtsLeasePostRequest` → `JsonElement` |
| `GET /api/audio/voice-config` | no-call-site | `getClientVoiceConfigApiAudioVoiceConfigGet` | `GetClientVoiceConfigApiAudioVoiceConfigGetRequest` → `GetClientVoiceConfigApiAudioVoiceConfigGetResponse` |
| `GET /api/audio/voice-live/gemini/models` | no-call-site | `getGeminiLiveModelsApiAudioVoiceLiveGeminiModelsGet` | `GetGeminiLiveModelsApiAudioVoiceLiveGeminiModelsGetRequest` → `GetGeminiLiveModelsApiAudioVoiceLiveGeminiModelsGetResponse` |
| `POST /api/audio/voice-live/release` | no-call-site | `releaseVoiceLiveSessionApiAudioVoiceLiveReleasePost` | `ReleaseVoiceLiveSessionApiAudioVoiceLiveReleasePostRequest` → `JsonElement` |
| `POST /api/audio/voice-live/session` | no-call-site | `createVoiceLiveSessionApiAudioVoiceLiveSessionPost` | `CreateVoiceLiveSessionApiAudioVoiceLiveSessionPostRequest` → `JsonElement` |
| `GET /api/audio/voice-live/status` | no-call-site | `getVoiceLiveStatusApiAudioVoiceLiveStatusGet` | `GetVoiceLiveStatusApiAudioVoiceLiveStatusGetRequest` → `GetVoiceLiveStatusApiAudioVoiceLiveStatusGetResponse` |
| `GET /api/auth/me` | no-call-site | `authMeApiAuthMeGet` | `AuthMeApiAuthMeGetRequest` → `AuthMeApiAuthMeGetResponse` |
| `GET /api/auth/providers` | no-call-site | `authProvidersApiAuthProvidersGet` | `AuthProvidersApiAuthProvidersGetRequest` → `JsonElement` |
| `POST /api/auth/ws-ticket` | no-call-site | `authWsTicketApiAuthWsTicketPost` | `AuthWsTicketApiAuthWsTicketPostRequest` → `JsonElement` |
| `POST /api/chat/file-upload` | no-call-site | `uploadChatFileApiChatFileUploadPost` | `UploadChatFileApiChatFileUploadPostRequest` → `JsonElement` |
| `POST /api/chat/image-upload` | no-call-site | `uploadChatImageApiChatImageUploadPost` | `UploadChatImageApiChatImageUploadPostRequest` → `JsonElement` |
| `POST /api/chat/media-upload` | no-call-site | `uploadChatMediaApiChatMediaUploadPost` | `UploadChatMediaApiChatMediaUploadPostRequest` → `JsonElement` |
| `GET /api/chat/workspaces` | no-call-site | `getChatWorkspacesApiChatWorkspacesGet` | `GetChatWorkspacesApiChatWorkspacesGetRequest` → `GetChatWorkspacesApiChatWorkspacesGetResponse` |
| `GET /api/cloud/agents` | no-call-site | `listCloudAgentsApiCloudAgentsGet` | `ListCloudAgentsApiCloudAgentsGetRequest` → `JsonElement` |
| `POST /api/cloud/agents/{agent_id}/connect` | no-call-site | `connectCloudAgentApiCloudAgentsAgentIdConnectPost` | `ConnectCloudAgentApiCloudAgentsAgentIdConnectPostRequest` → `JsonElement` |
| `POST /api/cloud/agents/{agent_id}/start` | no-call-site | `startCloudAgentApiCloudAgentsAgentIdStartPost` | `StartCloudAgentApiCloudAgentsAgentIdStartPostRequest` → `JsonElement` |
| `POST /api/cloud/agents/{agent_id}/token` | no-call-site | `mintCloudAgentTokenApiCloudAgentsAgentIdTokenPost` | `MintCloudAgentTokenApiCloudAgentsAgentIdTokenPostRequest` → `JsonElement` |
| `GET /api/cloud/machines` | no-call-site | `cloudMachinesApiCloudMachinesGet` | `CloudMachinesApiCloudMachinesGetRequest` → `CloudMachinesApiCloudMachinesGetResponse` |
| `POST /api/cloud/machines/refresh` | no-call-site | `refreshCloudMachinesApiCloudMachinesRefreshPost` | `RefreshCloudMachinesApiCloudMachinesRefreshPostRequest` → `JsonElement` |
| `GET /api/config` | seam | `getConfigApiConfigGet` | `GetConfigApiConfigGetRequest` → `Map<String, JsonElement>` |
| `PUT /api/config` | seam | `updateConfigApiConfigPut` | `UpdateConfigApiConfigPutRequest` → `JsonElement` |
| `GET /api/config/defaults` | migrated | `getDefaultsApiConfigDefaultsGet` | `GetDefaultsApiConfigDefaultsGetRequest` → `Map<String, JsonElement>` |
| `GET /api/config/issues` | no-call-site | `getConfigIssuesApiConfigIssuesGet` | `GetConfigIssuesApiConfigIssuesGetRequest` → `GetConfigIssuesApiConfigIssuesGetResponse` |
| `GET /api/config/raw` | defer | `getConfigRawApiConfigRawGet` | `GetConfigRawApiConfigRawGetRequest` → `JsonElement` |
| `PUT /api/config/raw` | seam | `updateConfigRawApiConfigRawPut` | `UpdateConfigRawApiConfigRawPutRequest` → `JsonElement` |
| `GET /api/config/schema` | migrated | `getSchemaApiConfigSchemaGet` | `GetSchemaApiConfigSchemaGetRequest` → `GetSchemaApiConfigSchemaGetResponse` |
| `GET /api/credentials/pool` | migrated | `listCredentialPoolApiCredentialsPoolGet` | `ListCredentialPoolApiCredentialsPoolGetRequest` → `ListCredentialPoolApiCredentialsPoolGetResponse` |
| `POST /api/credentials/pool` | defer | `addCredentialPoolEntryApiCredentialsPoolPost` | `AddCredentialPoolEntryApiCredentialsPoolPostRequest` → `JsonElement` |
| `DELETE /api/credentials/pool/{provider}/{index}` | defer | `removeCredentialPoolEntryApiCredentialsPoolProviderIndexDelete` | `RemoveCredentialPoolEntryApiCredentialsPoolProviderIndexDeleteRequest` → `JsonElement` |
| `GET /api/cron/blueprints` | no-call-site | `listCronBlueprintsApiCronBlueprintsGet` | `ListCronBlueprintsApiCronBlueprintsGetRequest` → `ListCronBlueprintsApiCronBlueprintsGetResponse` |
| `POST /api/cron/blueprints/instantiate` | no-call-site | `instantiateBlueprintApiCronBlueprintsInstantiatePost` | `InstantiateBlueprintApiCronBlueprintsInstantiatePostRequest` → `JsonElement` |
| `GET /api/cron/delivery-targets` | no-call-site | `getCronDeliveryTargetsApiCronDeliveryTargetsGet` | `GetCronDeliveryTargetsApiCronDeliveryTargetsGetRequest` → `GetCronDeliveryTargetsApiCronDeliveryTargetsGetResponse` |
| `POST /api/cron/fire` | no-call-site | `cronFireWebhookApiCronFirePost` | `CronFireWebhookApiCronFirePostRequest` → `JsonElement` |
| `GET /api/cron/jobs` | migrated | manual | manual route |
| `POST /api/cron/jobs` | migrated | manual | manual route |
| `GET /api/cron/jobs/paused/{draft_id}` | no-call-site | `pausedCronTargetApiCronJobsPausedDraftIdGet` | `PausedCronTargetApiCronJobsPausedDraftIdGetRequest` → `JsonElement` |
| `POST /api/cron/jobs/paused/{draft_id}` | no-call-site | `createPausedCronJobApiCronJobsPausedDraftIdPost` | `CreatePausedCronJobApiCronJobsPausedDraftIdPostRequest` → `JsonElement` |
| `DELETE /api/cron/jobs/{job_id}` | migrated | manual | manual route |
| `GET /api/cron/jobs/{job_id}` | migrated | manual | manual route |
| `PUT /api/cron/jobs/{job_id}` | migrated | manual | manual route |
| `POST /api/cron/jobs/{job_id}/cancel` | no-call-site | `cancelCronJobApiCronJobsJobIdCancelPost` | `CancelCronJobApiCronJobsJobIdCancelPostRequest` → `JsonElement` |
| `POST /api/cron/jobs/{job_id}/pause` | migrated | manual | manual route |
| `POST /api/cron/jobs/{job_id}/resume` | migrated | manual | manual route |
| `GET /api/cron/jobs/{job_id}/runs` | no-call-site | `listCronJobRunsApiCronJobsJobIdRunsGet` | `ListCronJobRunsApiCronJobsJobIdRunsGetRequest` → `ListCronJobRunsApiCronJobsJobIdRunsGetResponse` |
| `POST /api/cron/jobs/{job_id}/trigger` | migrated | manual | manual route |
| `GET /api/curator` | migrated | `getCuratorStatusApiCuratorGet` | `GetCuratorStatusApiCuratorGetRequest` → `GetCuratorStatusApiCuratorGetResponse` |
| `PUT /api/curator/paused` | defer | `setCuratorPausedApiCuratorPausedPut` | `SetCuratorPausedApiCuratorPausedPutRequest` → `JsonElement` |
| `POST /api/curator/run` | defer | `runCuratorApiCuratorRunPost` | `RunCuratorApiCuratorRunPostRequest` → `JsonElement` |
| `POST /api/dashboard/agent-plugins/activate` | no-call-site | `postAgentPluginActivateApiDashboardAgentPluginsActivatePost` | `PostAgentPluginActivateApiDashboardAgentPluginsActivatePostRequest` → `JsonElement` |
| `POST /api/dashboard/agent-plugins/install` | seam | `postAgentPluginInstallApiDashboardAgentPluginsInstallPost` | `PostAgentPluginInstallApiDashboardAgentPluginsInstallPostRequest` → `JsonElement` |
| `POST /api/dashboard/agent-plugins/update-all` | no-call-site | `postAgentPluginsUpdateAllApiDashboardAgentPluginsUpdateAllPost` | `PostAgentPluginsUpdateAllApiDashboardAgentPluginsUpdateAllPostRequest` → `JsonElement` |
| `DELETE /api/dashboard/agent-plugins/{name}` | seam | `deleteAgentPluginApiDashboardAgentPluginsNameDelete` | `DeleteAgentPluginApiDashboardAgentPluginsNameDeleteRequest` → `JsonElement` |
| `POST /api/dashboard/agent-plugins/{name}/disable` | seam | `postAgentPluginDisableApiDashboardAgentPluginsNameDisablePost` | `PostAgentPluginDisableApiDashboardAgentPluginsNameDisablePostRequest` → `JsonElement` |
| `POST /api/dashboard/agent-plugins/{name}/enable` | seam | `postAgentPluginEnableApiDashboardAgentPluginsNameEnablePost` | `PostAgentPluginEnableApiDashboardAgentPluginsNameEnablePostRequest` → `JsonElement` |
| `POST /api/dashboard/agent-plugins/{name}/update` | seam | `postAgentPluginUpdateApiDashboardAgentPluginsNameUpdatePost` | `PostAgentPluginUpdateApiDashboardAgentPluginsNameUpdatePostRequest` → `JsonElement` |
| `GET /api/dashboard/font` | no-call-site | `getDashboardFontApiDashboardFontGet` | `GetDashboardFontApiDashboardFontGetRequest` → `GetDashboardFontApiDashboardFontGetResponse` |
| `PUT /api/dashboard/font` | no-call-site | `setDashboardFontApiDashboardFontPut` | `SetDashboardFontApiDashboardFontPutRequest` → `JsonElement` |
| `PUT /api/dashboard/plugin-providers` | seam | `putPluginProvidersApiDashboardPluginProvidersPut` | `PutPluginProvidersApiDashboardPluginProvidersPutRequest` → `JsonElement` |
| `GET /api/dashboard/plugins` | no-call-site | `getDashboardPluginsApiDashboardPluginsGet` | `GetDashboardPluginsApiDashboardPluginsGetRequest` → `List<GetDashboardPluginsApiDashboardPluginsGetResponseItem>` |
| `GET /api/dashboard/plugins/auto-update` | no-call-site | `getPluginsAutoUpdateApiDashboardPluginsAutoUpdateGet` | `GetPluginsAutoUpdateApiDashboardPluginsAutoUpdateGetRequest` → `GetPluginsAutoUpdateApiDashboardPluginsAutoUpdateGetResponse` |
| `PUT /api/dashboard/plugins/auto-update` | no-call-site | `putPluginsAutoUpdateApiDashboardPluginsAutoUpdatePut` | `PutPluginsAutoUpdateApiDashboardPluginsAutoUpdatePutRequest` → `JsonElement` |
| `GET /api/dashboard/plugins/catalog` | no-call-site | `getPluginsCatalogApiDashboardPluginsCatalogGet` | `GetPluginsCatalogApiDashboardPluginsCatalogGetRequest` → `JsonElement` |
| `GET /api/dashboard/plugins/hub` | defer | `getPluginsHubApiDashboardPluginsHubGet` | `GetPluginsHubApiDashboardPluginsHubGetRequest` → `GetPluginsHubApiDashboardPluginsHubGetResponse` |
| `GET /api/dashboard/plugins/rescan` | seam | `rescanDashboardPluginsApiDashboardPluginsRescanGet` | `RescanDashboardPluginsApiDashboardPluginsRescanGetRequest` → `RescanDashboardPluginsApiDashboardPluginsRescanGetResponse` |
| `POST /api/dashboard/plugins/{name}/visibility` | seam | `postPluginVisibilityApiDashboardPluginsNameVisibilityPost` | `PostPluginVisibilityApiDashboardPluginsNameVisibilityPostRequest` → `JsonElement` |
| `PUT /api/dashboard/theme` | no-call-site | `setDashboardThemeApiDashboardThemePut` | `SetDashboardThemeApiDashboardThemePutRequest` → `JsonElement` |
| `GET /api/dashboard/themes` | no-call-site | `getDashboardThemesApiDashboardThemesGet` | `GetDashboardThemesApiDashboardThemesGetRequest` → `GetDashboardThemesApiDashboardThemesGetResponse` |
| `PUT /api/delegation/backend` | no-call-site | `selectDelegationBackendApiDelegationBackendPut` | `SelectDelegationBackendApiDelegationBackendPutRequest` → `JsonElement` |
| `PUT /api/delegation/backends/model_map` | no-call-site | `saveModelRoutesApiDelegationBackendsModelMapPut` | `SaveModelRoutesApiDelegationBackendsModelMapPutRequest` → `JsonElement` |
| `PUT /api/delegation/backends/profile_routes` | no-call-site | `saveProfileRoutesApiDelegationBackendsProfileRoutesPut` | `SaveProfileRoutesApiDelegationBackendsProfileRoutesPutRequest` → `JsonElement` |
| `GET /api/delegation/routing` | no-call-site | `getDelegationRoutingApiDelegationRoutingGet` | `GetDelegationRoutingApiDelegationRoutingGetRequest` → `GetDelegationRoutingApiDelegationRoutingGetResponse` |
| `POST /api/desktop-plugins/adopt` | no-call-site | `adoptDesktopPluginHalfApiDesktopPluginsAdoptPost` | `AdoptDesktopPluginHalfApiDesktopPluginsAdoptPostRequest` → `JsonElement` |
| `GET /api/desktop-plugins/list` | no-call-site | `listDesktopPluginsApiDesktopPluginsListGet` | `ListDesktopPluginsApiDesktopPluginsListGetRequest` → `JsonElement` |
| `GET /api/desktop-plugins/read` | no-call-site | `readDesktopPluginFileApiDesktopPluginsReadGet` | `ReadDesktopPluginFileApiDesktopPluginsReadGetRequest` → `JsonElement` |
| `POST /api/desktop-plugins/reconcile` | no-call-site | `reconcileDesktopPluginsApiDesktopPluginsReconcilePost` | `ReconcileDesktopPluginsApiDesktopPluginsReconcilePostRequest` → `JsonElement` |
| `GET /api/desktop-plugins/root` | no-call-site | `desktopPluginsRootRouteApiDesktopPluginsRootGet` | `DesktopPluginsRootRouteApiDesktopPluginsRootGetRequest` → `JsonElement` |
| `GET /api/egress/status` | no-call-site | `getEgressStatusApiEgressStatusGet` | `GetEgressStatusApiEgressStatusGetRequest` → `GetEgressStatusApiEgressStatusGetResponse` |
| `DELETE /api/env` | seam | `removeEnvVarApiEnvDelete` | `RemoveEnvVarApiEnvDeleteRequest` → `JsonElement` |
| `GET /api/env` | migrated | `getEnvVarsApiEnvGet` | `GetEnvVarsApiEnvGetRequest` → `Map<String, GetEnvVarsApiEnvGetResponseValue>` |
| `PUT /api/env` | seam | `setEnvVarApiEnvPut` | `SetEnvVarApiEnvPutRequest` → `JsonElement` |
| `POST /api/env/reveal` | defer | `revealEnvVarApiEnvRevealPost` | `RevealEnvVarApiEnvRevealPostRequest` → `JsonElement` |
| `DELETE /api/files` | migrated | manual | manual route |
| `GET /api/files` | migrated | manual | manual route |
| `GET /api/files/download` | migrated | manual | manual route |
| `POST /api/files/mkdir` | migrated | manual | manual route |
| `GET /api/files/read` | migrated | manual | manual route |
| `GET /api/files/stream` | no-call-site | `streamManagedFileApiFilesStreamGet` | `StreamManagedFileApiFilesStreamGetRequest` → `JsonElement` |
| `POST /api/files/ticket` | no-call-site | `issueFileTicketApiFilesTicketPost` | `IssueFileTicketApiFilesTicketPostRequest` → `JsonElement` |
| `POST /api/files/upload` | migrated | manual | manual route |
| `POST /api/files/upload-stream` | migrated | manual | manual route |
| `GET /api/fs/default-cwd` | no-call-site | `fsDefaultCwdApiFsDefaultCwdGet` | `FsDefaultCwdApiFsDefaultCwdGetRequest` → `FsDefaultCwdApiFsDefaultCwdGetResponse` |
| `GET /api/fs/download` | no-call-site | `fsDownloadApiFsDownloadGet` | `FsDownloadApiFsDownloadGetRequest` → `JsonElement` |
| `POST /api/fs/export-report` | no-call-site | `exportReportApiFsExportReportPost` | `ExportReportApiFsExportReportPostRequest` → `JsonElement` |
| `GET /api/fs/export-report/preflight` | no-call-site | `exportReportPreflightApiFsExportReportPreflightGet` | `ExportReportPreflightApiFsExportReportPreflightGetRequest` → `ExportReportPreflightApiFsExportReportPreflightGetResponse` |
| `GET /api/fs/git-root` | no-call-site | `fsGitRootApiFsGitRootGet` | `FsGitRootApiFsGitRootGetRequest` → `FsGitRootApiFsGitRootGetResponse` |
| `GET /api/fs/list` | no-call-site | `fsListApiFsListGet` | `FsListApiFsListGetRequest` → `FsListApiFsListGetResponse` |
| `GET /api/fs/read-data-url` | no-call-site | `fsReadDataUrlApiFsReadDataUrlGet` | `FsReadDataUrlApiFsReadDataUrlGetRequest` → `FsReadDataUrlApiFsReadDataUrlGetResponse` |
| `GET /api/fs/read-text` | no-call-site | `fsReadTextApiFsReadTextGet` | `FsReadTextApiFsReadTextGetRequest` → `FsReadTextApiFsReadTextGetResponse` |
| `POST /api/fs/rename` | no-call-site | `fsRenameApiFsRenamePost` | `FsRenameApiFsRenamePostRequest` → `JsonElement` |
| `GET /api/fs/stat` | no-call-site | `fsStatApiFsStatGet` | `FsStatApiFsStatGetRequest` → `FsStatApiFsStatGetResponse` |
| `POST /api/fs/write-text` | no-call-site | `fsWriteTextApiFsWriteTextPost` | `FsWriteTextApiFsWriteTextPostRequest` → `JsonElement` |
| `GET /api/gateway-connections` | no-call-site | `listConnectionsApiGatewayConnectionsGet` | `ListConnectionsApiGatewayConnectionsGetRequest` → `JsonElement` |
| `POST /api/gateway-connections` | no-call-site | `saveConnectionApiGatewayConnectionsPost` | `SaveConnectionApiGatewayConnectionsPostRequest` → `JsonElement` |
| `POST /api/gateway-connections/last-used` | no-call-site | `setLastUsedApiGatewayConnectionsLastUsedPost` | `SetLastUsedApiGatewayConnectionsLastUsedPostRequest` → `JsonElement` |
| `POST /api/gateway-connections/launch-mode` | no-call-site | `setLaunchModeApiGatewayConnectionsLaunchModePost` | `SetLaunchModeApiGatewayConnectionsLaunchModePostRequest` → `JsonElement` |
| `DELETE /api/gateway-connections/{connection_id}` | no-call-site | `removeConnectionApiGatewayConnectionsConnectionIdDelete` | `RemoveConnectionApiGatewayConnectionsConnectionIdDeleteRequest` → `JsonElement` |
| `DELETE /api/gateway-connections/{connection_id}/oauth` | no-call-site | `oauthSignOutApiGatewayConnectionsConnectionIdOauthDelete` | `OauthSignOutApiGatewayConnectionsConnectionIdOauthDeleteRequest` → `JsonElement` |
| `GET /api/gateway-connections/{connection_id}/oauth` | no-call-site | `oauthStatusApiGatewayConnectionsConnectionIdOauthGet` | `OauthStatusApiGatewayConnectionsConnectionIdOauthGetRequest` → `JsonElement` |
| `POST /api/gateway-connections/{connection_id}/oauth/complete` | no-call-site | `oauthCompleteApiGatewayConnectionsConnectionIdOauthCompletePost` | `OauthCompleteApiGatewayConnectionsConnectionIdOauthCompletePostRequest` → `JsonElement` |
| `POST /api/gateway-connections/{connection_id}/oauth/start` | no-call-site | `oauthStartApiGatewayConnectionsConnectionIdOauthStartPost` | `OauthStartApiGatewayConnectionsConnectionIdOauthStartPostRequest` → `JsonElement` |
| `POST /api/gateway-connections/{connection_id}/primary` | no-call-site | `setPrimaryApiGatewayConnectionsConnectionIdPrimaryPost` | `SetPrimaryApiGatewayConnectionsConnectionIdPrimaryPostRequest` → `JsonElement` |
| `DELETE /api/gateway-connections/{connection_id}/ssh` | no-call-site | `sshDisconnectApiGatewayConnectionsConnectionIdSshDelete` | `SshDisconnectApiGatewayConnectionsConnectionIdSshDeleteRequest` → `JsonElement` |
| `GET /api/gateway-connections/{connection_id}/ssh` | no-call-site | `sshStatusApiGatewayConnectionsConnectionIdSshGet` | `SshStatusApiGatewayConnectionsConnectionIdSshGetRequest` → `JsonElement` |
| `POST /api/gateway-connections/{connection_id}/ssh` | no-call-site | `sshConnectApiGatewayConnectionsConnectionIdSshPost` | `SshConnectApiGatewayConnectionsConnectionIdSshPostRequest` → `JsonElement` |
| `POST /api/gateway-connections/{connection_id}/test` | no-call-site | `testConnectionApiGatewayConnectionsConnectionIdTestPost` | `TestConnectionApiGatewayConnectionsConnectionIdTestPostRequest` → `JsonElement` |
| `POST /api/gateway/drain` | no-call-site | `gatewayDrainApiGatewayDrainPost` | `GatewayDrainApiGatewayDrainPostRequest` → `JsonElement` |
| `POST /api/gateway/migrate` | no-call-site | `gatewayMigrateApiGatewayMigratePost` | `GatewayMigrateApiGatewayMigratePostRequest` → `JsonElement` |
| `POST /api/gateway/migrate/backends/apply` | no-call-site | `backendMigrationApplyApiGatewayMigrateBackendsApplyPost` | `BackendMigrationApplyApiGatewayMigrateBackendsApplyPostRequest` → `JsonElement` |
| `GET /api/gateway/migrate/backends/plan` | no-call-site | `backendMigrationPlanApiGatewayMigrateBackendsPlanGet` | `BackendMigrationPlanApiGatewayMigrateBackendsPlanGetRequest` → `BackendMigrationPlanApiGatewayMigrateBackendsPlanGetResponse` |
| `POST /api/gateway/migrate/backends/restore` | no-call-site | `backendMigrationRestoreApiGatewayMigrateBackendsRestorePost` | `BackendMigrationRestoreApiGatewayMigrateBackendsRestorePostRequest` → `JsonElement` |
| `GET /api/gateway/migrate/backends/status` | no-call-site | `backendMigrationStatusApiGatewayMigrateBackendsStatusGet` | `BackendMigrationStatusApiGatewayMigrateBackendsStatusGetRequest` → `BackendMigrationStatusApiGatewayMigrateBackendsStatusGetResponse` |
| `GET /api/gateway/migrate/plan` | no-call-site | `gatewayMigratePlanApiGatewayMigratePlanGet` | `GatewayMigratePlanApiGatewayMigratePlanGetRequest` → `GatewayMigratePlanApiGatewayMigratePlanGetResponse` |
| `POST /api/gateway/restart` | seam | `restartGatewayApiGatewayRestartPost` | `RestartGatewayApiGatewayRestartPostRequest` → `JsonElement` |
| `POST /api/gateway/start` | seam | `startGatewayApiGatewayStartPost` | `StartGatewayApiGatewayStartPostRequest` → `JsonElement` |
| `POST /api/gateway/stop` | seam | `stopGatewayApiGatewayStopPost` | `StopGatewayApiGatewayStopPostRequest` → `JsonElement` |
| `GET /api/git/base-branches` | no-call-site | `gitBaseBranchesRouteApiGitBaseBranchesGet` | `GitBaseBranchesRouteApiGitBaseBranchesGetRequest` → `GitBaseBranchesRouteApiGitBaseBranchesGetResponse` |
| `POST /api/git/branch/switch` | no-call-site | `gitBranchSwitchRouteApiGitBranchSwitchPost` | `GitBranchSwitchRouteApiGitBranchSwitchPostRequest` → `JsonElement` |
| `GET /api/git/branches` | no-call-site | `gitBranchesRouteApiGitBranchesGet` | `GitBranchesRouteApiGitBranchesGetRequest` → `GitBranchesRouteApiGitBranchesGetResponse` |
| `GET /api/git/file-diff` | no-call-site | `gitFileDiffRouteApiGitFileDiffGet` | `GitFileDiffRouteApiGitFileDiffGetRequest` → `GitFileDiffRouteApiGitFileDiffGetResponse` |
| `GET /api/git/gh-auth` | no-call-site | `ghAuthStatusRouteApiGitGhAuthGet` | `GhAuthStatusRouteApiGitGhAuthGetRequest` → `GhAuthStatusRouteApiGitGhAuthGetResponse` |
| `GET /api/git/github-pr` | no-call-site | `githubPrPreviewRouteApiGitGithubPrGet` | `GithubPrPreviewRouteApiGitGithubPrGetRequest` → `JsonElement` |
| `POST /api/git/review/commit` | no-call-site | `gitCommitRouteApiGitReviewCommitPost` | `GitCommitRouteApiGitReviewCommitPostRequest` → `JsonElement` |
| `GET /api/git/review/commit-context` | no-call-site | `gitCommitContextRouteApiGitReviewCommitContextGet` | `GitCommitContextRouteApiGitReviewCommitContextGetRequest` → `GitCommitContextRouteApiGitReviewCommitContextGetResponse` |
| `POST /api/git/review/create-pr` | no-call-site | `gitCreatePrRouteApiGitReviewCreatePrPost` | `GitCreatePrRouteApiGitReviewCreatePrPostRequest` → `JsonElement` |
| `GET /api/git/review/diff` | no-call-site | `gitReviewDiffRouteApiGitReviewDiffGet` | `GitReviewDiffRouteApiGitReviewDiffGetRequest` → `GitReviewDiffRouteApiGitReviewDiffGetResponse` |
| `GET /api/git/review/list` | no-call-site | `gitReviewListRouteApiGitReviewListGet` | `GitReviewListRouteApiGitReviewListGetRequest` → `GitReviewListRouteApiGitReviewListGetResponse` |
| `POST /api/git/review/pr-list` | no-call-site | `gitPrListRouteApiGitReviewPrListPost` | `GitPrListRouteApiGitReviewPrListPostRequest` → `JsonElement` |
| `POST /api/git/review/push` | no-call-site | `gitPushRouteApiGitReviewPushPost` | `GitPushRouteApiGitReviewPushPostRequest` → `JsonElement` |
| `GET /api/git/review/rev-parse` | no-call-site | `gitRevParseRouteApiGitReviewRevParseGet` | `GitRevParseRouteApiGitReviewRevParseGetRequest` → `GitRevParseRouteApiGitReviewRevParseGetResponse` |
| `POST /api/git/review/revert` | no-call-site | `gitRevertRouteApiGitReviewRevertPost` | `GitRevertRouteApiGitReviewRevertPostRequest` → `JsonElement` |
| `GET /api/git/review/ship-info` | no-call-site | `gitShipInfoRouteApiGitReviewShipInfoGet` | `GitShipInfoRouteApiGitReviewShipInfoGetRequest` → `GitShipInfoRouteApiGitReviewShipInfoGetResponse` |
| `POST /api/git/review/stage` | no-call-site | `gitStageRouteApiGitReviewStagePost` | `GitStageRouteApiGitReviewStagePostRequest` → `JsonElement` |
| `POST /api/git/review/unstage` | no-call-site | `gitUnstageRouteApiGitReviewUnstagePost` | `GitUnstageRouteApiGitReviewUnstagePostRequest` → `JsonElement` |
| `GET /api/git/status` | no-call-site | `gitStatusRouteApiGitStatusGet` | `GitStatusRouteApiGitStatusGetRequest` → `JsonElement` |
| `POST /api/git/worktree/add` | no-call-site | `gitWorktreeAddRouteApiGitWorktreeAddPost` | `GitWorktreeAddRouteApiGitWorktreeAddPostRequest` → `JsonElement` |
| `POST /api/git/worktree/remove` | no-call-site | `gitWorktreeRemoveRouteApiGitWorktreeRemovePost` | `GitWorktreeRemoveRouteApiGitWorktreeRemovePostRequest` → `JsonElement` |
| `GET /api/git/worktrees` | no-call-site | `gitWorktreesRouteApiGitWorktreesGet` | `GitWorktreesRouteApiGitWorktreesGetRequest` → `GitWorktreesRouteApiGitWorktreesGetResponse` |
| `GET /api/health` | migrated | `getHealthApiHealthGet` | `GetHealthApiHealthGetRequest` → `GetHealthApiHealthGetResponse` |
| `GET /api/health/idle` | no-call-site | `getHealthIdleApiHealthIdleGet` | `GetHealthIdleApiHealthIdleGetRequest` → `GetHealthIdleApiHealthIdleGetResponse` |
| `POST /api/health/retirement` | no-call-site | `postHealthRetirementApiHealthRetirementPost` | `PostHealthRetirementApiHealthRetirementPostRequest` → `JsonElement` |
| `POST /api/hermes/update` | defer | `updateHermesApiHermesUpdatePost` | `UpdateHermesApiHermesUpdatePostRequest` → `JsonElement` |
| `GET /api/hermes/update/active-work` | no-call-site | `getUpdateActiveWorkApiHermesUpdateActiveWorkGet` | `GetUpdateActiveWorkApiHermesUpdateActiveWorkGetRequest` → `GetUpdateActiveWorkApiHermesUpdateActiveWorkGetResponse` |
| `POST /api/hermes/update/cancel` | no-call-site | `cancelHermesUpdateApiHermesUpdateCancelPost` | `CancelHermesUpdateApiHermesUpdateCancelPostRequest` → `JsonElement` |
| `POST /api/hermes/update/channel` | no-call-site | `setHermesUpdateChannelApiHermesUpdateChannelPost` | `SetHermesUpdateChannelApiHermesUpdateChannelPostRequest` → `JsonElement` |
| `GET /api/hermes/update/check` | migrated | `checkHermesUpdateApiHermesUpdateCheckGet` | `CheckHermesUpdateApiHermesUpdateCheckGetRequest` → `CheckHermesUpdateApiHermesUpdateCheckGetResponse` |
| `GET /api/hermes/update/receipt` | defer | `getUpdateReceiptApiHermesUpdateReceiptGet` | `GetUpdateReceiptApiHermesUpdateReceiptGetRequest` → `JsonElement` |
| `GET /api/host/identity` | no-call-site | `getHostIdentityApiHostIdentityGet` | `GetHostIdentityApiHostIdentityGetRequest` → `GetHostIdentityApiHostIdentityGetResponse` |
| `GET /api/learning/graph` | defer | `getLearningGraphApiLearningGraphGet` | `GetLearningGraphApiLearningGraphGetRequest` → `GetLearningGraphApiLearningGraphGetResponse` |
| `DELETE /api/learning/node` | no-call-site | `deleteLearningNodeApiLearningNodeDelete` | `DeleteLearningNodeApiLearningNodeDeleteRequest` → `JsonElement` |
| `GET /api/learning/node` | no-call-site | `getLearningNodeApiLearningNodeGet` | `GetLearningNodeApiLearningNodeGetRequest` → `JsonElement` |
| `PUT /api/learning/node` | no-call-site | `updateLearningNodeApiLearningNodePut` | `UpdateLearningNodeApiLearningNodePutRequest` → `JsonElement` |
| `GET /api/linear/issue` | no-call-site | `linearIssuePreviewRouteApiLinearIssueGet` | `LinearIssuePreviewRouteApiLinearIssueGetRequest` → `JsonElement` |
| `POST /api/local-models/activate` | no-call-site | `localModelsActivateApiLocalModelsActivatePost` | `LocalModelsActivateApiLocalModelsActivatePostRequest` → `JsonElement` |
| `GET /api/local-models/catalog` | no-call-site | `localModelsCatalogApiLocalModelsCatalogGet` | `LocalModelsCatalogApiLocalModelsCatalogGetRequest` → `LocalModelsCatalogApiLocalModelsCatalogGetResponse` |
| `POST /api/local-models/download` | no-call-site | `localModelsDownloadApiLocalModelsDownloadPost` | `LocalModelsDownloadApiLocalModelsDownloadPostRequest` → `JsonElement` |
| `POST /api/local-models/download-browsed` | no-call-site | `localModelsDownloadBrowsedApiLocalModelsDownloadBrowsedPost` | `LocalModelsDownloadBrowsedApiLocalModelsDownloadBrowsedPostRequest` → `JsonElement` |
| `POST /api/local-models/download/pause` | no-call-site | `localModelsDownloadPauseApiLocalModelsDownloadPausePost` | `LocalModelsDownloadPauseApiLocalModelsDownloadPausePostRequest` → `JsonElement` |
| `POST /api/local-models/download/resume` | no-call-site | `localModelsDownloadResumeApiLocalModelsDownloadResumePost` | `LocalModelsDownloadResumeApiLocalModelsDownloadResumePostRequest` → `JsonElement` |
| `POST /api/local-models/eject` | no-call-site | `localModelsEjectApiLocalModelsEjectPost` | `LocalModelsEjectApiLocalModelsEjectPostRequest` → `JsonElement` |
| `GET /api/local-models/hardware` | no-call-site | `localModelsHardwareApiLocalModelsHardwareGet` | `LocalModelsHardwareApiLocalModelsHardwareGetRequest` → `LocalModelsHardwareApiLocalModelsHardwareGetResponse` |
| `GET /api/local-models/jobs` | no-call-site | `localModelsJobsApiLocalModelsJobsGet` | `LocalModelsJobsApiLocalModelsJobsGetRequest` → `LocalModelsJobsApiLocalModelsJobsGetResponse` |
| `GET /api/local-models/jobs/{job_id}` | no-call-site | `localModelsJobApiLocalModelsJobsJobIdGet` | `LocalModelsJobApiLocalModelsJobsJobIdGetRequest` → `JsonElement` |
| `DELETE /api/local-models/models/{model_id}` | no-call-site | `localModelsDeleteApiLocalModelsModelsModelIdDelete` | `LocalModelsDeleteApiLocalModelsModelsModelIdDeleteRequest` → `JsonElement` |
| `POST /api/local-models/quickstart` | no-call-site | `localModelsQuickstartApiLocalModelsQuickstartPost` | `LocalModelsQuickstartApiLocalModelsQuickstartPostRequest` → `JsonElement` |
| `POST /api/local-models/runtime/install` | no-call-site | `localModelsRuntimeInstallApiLocalModelsRuntimeInstallPost` | `LocalModelsRuntimeInstallApiLocalModelsRuntimeInstallPostRequest` → `JsonElement` |
| `GET /api/local-models/search` | no-call-site | `localModelsSearchApiLocalModelsSearchGet` | `LocalModelsSearchApiLocalModelsSearchGetRequest` → `JsonElement` |
| `GET /api/local-models/search/files` | no-call-site | `localModelsSearchFilesApiLocalModelsSearchFilesGet` | `LocalModelsSearchFilesApiLocalModelsSearchFilesGetRequest` → `JsonElement` |
| `POST /api/local-models/server` | no-call-site | `localModelsServerApiLocalModelsServerPost` | `LocalModelsServerApiLocalModelsServerPostRequest` → `JsonElement` |
| `POST /api/local-models/sideload` | no-call-site | `localModelsSideloadApiLocalModelsSideloadPost` | `LocalModelsSideloadApiLocalModelsSideloadPostRequest` → `JsonElement` |
| `GET /api/local-models/status` | no-call-site | `localModelsStatusApiLocalModelsStatusGet` | `LocalModelsStatusApiLocalModelsStatusGetRequest` → `LocalModelsStatusApiLocalModelsStatusGetResponse` |
| `GET /api/logs` | migrated | `getLogsApiLogsGet` | `GetLogsApiLogsGetRequest` → `GetLogsApiLogsGetResponse` |
| `GET /api/mcp/catalog` | defer | `listRemovedCatalogApiMcpCatalogGet` | `ListRemovedCatalogApiMcpCatalogGetRequest` → `ListRemovedCatalogApiMcpCatalogGetResponse` |
| `POST /api/mcp/catalog/install` | defer | `installRemovedCatalogEntryApiMcpCatalogInstallPost` | `InstallRemovedCatalogEntryApiMcpCatalogInstallPostRequest` → `JsonElement` |
| `GET /api/mcp/oauth/callback/{server_name}` | no-call-site | `mcpOauthCallbackApiMcpOauthCallbackServerNameGet` | `McpOauthCallbackApiMcpOauthCallbackServerNameGetRequest` → `JsonElement` |
| `DELETE /api/mcp/oauth/flows/{flow_id}` | no-call-site | `cancelMcpOauthFlowApiMcpOauthFlowsFlowIdDelete` | `CancelMcpOauthFlowApiMcpOauthFlowsFlowIdDeleteRequest` → `JsonElement` |
| `GET /api/mcp/oauth/flows/{flow_id}` | defer | `mcpOauthFlowStatusApiMcpOauthFlowsFlowIdGet` | `McpOauthFlowStatusApiMcpOauthFlowsFlowIdGetRequest` → `JsonElement` |
| `GET /api/mcp/servers` | defer | `listMcpServersApiMcpServersGet` | `ListMcpServersApiMcpServersGetRequest` → `ListMcpServersApiMcpServersGetResponse` |
| `POST /api/mcp/servers` | defer | `addMcpServerApiMcpServersPost` | `AddMcpServerApiMcpServersPostRequest` → `JsonElement` |
| `PUT /api/mcp/servers` | no-call-site | `replaceMcpServersApiMcpServersPut` | `ReplaceMcpServersApiMcpServersPutRequest` → `JsonElement` |
| `DELETE /api/mcp/servers/{name}` | seam | `removeMcpServerApiMcpServersNameDelete` | `RemoveMcpServerApiMcpServersNameDeleteRequest` → `JsonElement` |
| `POST /api/mcp/servers/{name}/auth` | defer | `authMcpServerApiMcpServersNameAuthPost` | `AuthMcpServerApiMcpServersNameAuthPostRequest` → `JsonElement` |
| `PUT /api/mcp/servers/{name}/enabled` | seam | `setMcpServerEnabledApiMcpServersNameEnabledPut` | `SetMcpServerEnabledApiMcpServersNameEnabledPutRequest` → `JsonElement` |
| `POST /api/mcp/servers/{name}/test` | defer | `testMcpServerApiMcpServersNameTestPost` | `TestMcpServerApiMcpServersNameTestPostRequest` → `JsonElement` |
| `PUT /api/mcp/servers/{name}/tools` | no-call-site | `setMcpServerToolsApiMcpServersNameToolsPut` | `SetMcpServerToolsApiMcpServersNameToolsPutRequest` → `JsonElement` |
| `GET /api/media` | no-call-site | `getMediaApiMediaGet` | `GetMediaApiMediaGetRequest` → `JsonElement` |
| `GET /api/media/proxy` | no-call-site | `proxyRemoteMediaApiMediaProxyGet` | `ProxyRemoteMediaApiMediaProxyGetRequest` → `JsonElement` |
| `GET /api/memory` | migrated | `getMemoryStatusApiMemoryGet` | `GetMemoryStatusApiMemoryGetRequest` → `GetMemoryStatusApiMemoryGetResponse` |
| `PUT /api/memory/provider` | no-call-site | `setMemoryProviderApiMemoryProviderPut` | `SetMemoryProviderApiMemoryProviderPutRequest` → `JsonElement` |
| `GET /api/memory/providers/{name}/config` | no-call-site | `getMemoryProviderConfigApiMemoryProvidersNameConfigGet` | `GetMemoryProviderConfigApiMemoryProvidersNameConfigGetRequest` → `JsonElement` |
| `PUT /api/memory/providers/{name}/config` | no-call-site | `updateMemoryProviderConfigApiMemoryProvidersNameConfigPut` | `UpdateMemoryProviderConfigApiMemoryProvidersNameConfigPutRequest` → `JsonElement` |
| `POST /api/memory/providers/{name}/setup` | no-call-site | `setupMemoryProviderApiMemoryProvidersNameSetupPost` | `SetupMemoryProviderApiMemoryProvidersNameSetupPostRequest` → `JsonElement` |
| `POST /api/memory/providers/{provider}/oauth/start` | no-call-site | `startMemoryOauthApiMemoryProvidersProviderOauthStartPost` | `StartMemoryOauthApiMemoryProvidersProviderOauthStartPostRequest` → `JsonElement` |
| `GET /api/memory/providers/{provider}/oauth/status` | no-call-site | `memoryOauthStatusApiMemoryProvidersProviderOauthStatusGet` | `MemoryOauthStatusApiMemoryProvidersProviderOauthStatusGetRequest` → `JsonElement` |
| `POST /api/memory/reset` | defer | `resetMemoryApiMemoryResetPost` | `ResetMemoryApiMemoryResetPostRequest` → `JsonElement` |
| `POST /api/messaging/catalog/{name}/install` | no-call-site | `installMessagingCatalogPlatformApiMessagingCatalogNameInstallPost` | `InstallMessagingCatalogPlatformApiMessagingCatalogNameInstallPostRequest` → `JsonElement` |
| `GET /api/messaging/platforms` | defer | `getMessagingPlatformsApiMessagingPlatformsGet` | `GetMessagingPlatformsApiMessagingPlatformsGetRequest` → `GetMessagingPlatformsApiMessagingPlatformsGetResponse` |
| `GET /api/messaging/platforms/signature` | no-call-site | `getMessagingPlatformsSignatureApiMessagingPlatformsSignatureGet` | `GetMessagingPlatformsSignatureApiMessagingPlatformsSignatureGetRequest` → `GetMessagingPlatformsSignatureApiMessagingPlatformsSignatureGetResponse` |
| `PUT /api/messaging/platforms/{platform_id}` | seam | `updateMessagingPlatformApiMessagingPlatformsPlatformIdPut` | `UpdateMessagingPlatformApiMessagingPlatformsPlatformIdPutRequest` → `JsonElement` |
| `POST /api/messaging/platforms/{platform_id}/test` | defer | `testMessagingPlatformApiMessagingPlatformsPlatformIdTestPost` | `TestMessagingPlatformApiMessagingPlatformsPlatformIdTestPostRequest` → `JsonElement` |
| `GET /api/messaging/relay` | no-call-site | `getRelayLinksApiMessagingRelayGet` | `GetRelayLinksApiMessagingRelayGetRequest` → `GetRelayLinksApiMessagingRelayGetResponse` |
| `GET /api/messaging/relay/link/{code}` | no-call-site | `getRelayLinkStateApiMessagingRelayLinkCodeGet` | `GetRelayLinkStateApiMessagingRelayLinkCodeGetRequest` → `JsonElement` |
| `DELETE /api/messaging/relay/{platform}/accounts/{platform_user_id}` | no-call-site | `unlinkRelayAccountApiMessagingRelayPlatformAccountsPlatformUserIdDelete` | `UnlinkRelayAccountApiMessagingRelayPlatformAccountsPlatformUserIdDeleteRequest` → `JsonElement` |
| `POST /api/messaging/relay/{platform}/link` | no-call-site | `requestRelayLinkApiMessagingRelayPlatformLinkPost` | `RequestRelayLinkApiMessagingRelayPlatformLinkPostRequest` → `JsonElement` |
| `POST /api/messaging/telegram/onboarding/start` | defer | `startTelegramOnboardingApiMessagingTelegramOnboardingStartPost` | `StartTelegramOnboardingApiMessagingTelegramOnboardingStartPostRequest` → `JsonElement` |
| `DELETE /api/messaging/telegram/onboarding/{pairing_id}` | seam | `cancelTelegramOnboardingApiMessagingTelegramOnboardingPairingIdDelete` | `CancelTelegramOnboardingApiMessagingTelegramOnboardingPairingIdDeleteRequest` → `JsonElement` |
| `GET /api/messaging/telegram/onboarding/{pairing_id}` | defer | `getTelegramOnboardingStatusApiMessagingTelegramOnboardingPairingIdGet` | `GetTelegramOnboardingStatusApiMessagingTelegramOnboardingPairingIdGetRequest` → `JsonElement` |
| `POST /api/messaging/telegram/onboarding/{pairing_id}/apply` | defer | `applyTelegramOnboardingApiMessagingTelegramOnboardingPairingIdApplyPost` | `ApplyTelegramOnboardingApiMessagingTelegramOnboardingPairingIdApplyPostRequest` → `JsonElement` |
| `POST /api/messaging/whatsapp/onboarding/start` | no-call-site | `startWhatsappOnboardingApiMessagingWhatsappOnboardingStartPost` | `StartWhatsappOnboardingApiMessagingWhatsappOnboardingStartPostRequest` → `JsonElement` |
| `DELETE /api/messaging/whatsapp/onboarding/{pairing_id}` | no-call-site | `cancelWhatsappOnboardingApiMessagingWhatsappOnboardingPairingIdDelete` | `CancelWhatsappOnboardingApiMessagingWhatsappOnboardingPairingIdDeleteRequest` → `JsonElement` |
| `GET /api/messaging/whatsapp/onboarding/{pairing_id}` | no-call-site | `getWhatsappOnboardingStatusApiMessagingWhatsappOnboardingPairingIdGet` | `GetWhatsappOnboardingStatusApiMessagingWhatsappOnboardingPairingIdGetRequest` → `JsonElement` |
| `POST /api/messaging/whatsapp/onboarding/{pairing_id}/apply` | no-call-site | `applyWhatsappOnboardingApiMessagingWhatsappOnboardingPairingIdApplyPost` | `ApplyWhatsappOnboardingApiMessagingWhatsappOnboardingPairingIdApplyPostRequest` → `JsonElement` |
| `GET /api/model/auxiliary` | migrated | `getAuxiliaryModelsApiModelAuxiliaryGet` | `GetAuxiliaryModelsApiModelAuxiliaryGetRequest` → `GetAuxiliaryModelsApiModelAuxiliaryGetResponse` |
| `GET /api/model/info` | migrated | `getModelInfoApiModelInfoGet` | `GetModelInfoApiModelInfoGetRequest` → `GetModelInfoApiModelInfoGetResponse` |
| `GET /api/model/moa` | defer | `getMoaModelsApiModelMoaGet` | `GetMoaModelsApiModelMoaGetRequest` → `GetMoaModelsApiModelMoaGetResponse` |
| `PUT /api/model/moa` | defer | `setMoaModelsApiModelMoaPut` | `SetMoaModelsApiModelMoaPutRequest` → `JsonElement` |
| `GET /api/model/options` | defer | `getModelOptionsApiModelOptionsGet` | `GetModelOptionsApiModelOptionsGetRequest` → `GetModelOptionsApiModelOptionsGetResponse` |
| `GET /api/model/recommended-default` | no-call-site | `getRecommendedDefaultModelApiModelRecommendedDefaultGet` | `GetRecommendedDefaultModelApiModelRecommendedDefaultGetRequest` → `GetRecommendedDefaultModelApiModelRecommendedDefaultGetResponse` |
| `POST /api/model/set` | defer | `setModelAssignmentApiModelSetPost` | `SetModelAssignmentApiModelSetPostRequest` → `JsonElement` |
| `POST /api/ops/backup` | defer | `runBackupApiOpsBackupPost` | `RunBackupApiOpsBackupPostRequest` → `JsonElement` |
| `GET /api/ops/backup/chunk` | no-call-site | `readDashboardBackupChunkApiOpsBackupChunkGet` | `ReadDashboardBackupChunkApiOpsBackupChunkGetRequest` → `JsonElement` |
| `GET /api/ops/backup/download` | seam | `downloadDashboardBackupApiOpsBackupDownloadGet` | `DownloadDashboardBackupApiOpsBackupDownloadGetRequest` → `JsonElement` |
| `GET /api/ops/checkpoints` | defer | `listCheckpointsApiOpsCheckpointsGet` | `ListCheckpointsApiOpsCheckpointsGetRequest` → `ListCheckpointsApiOpsCheckpointsGetResponse` |
| `POST /api/ops/checkpoints/prune` | defer | `pruneCheckpointsApiOpsCheckpointsPrunePost` | `PruneCheckpointsApiOpsCheckpointsPrunePostRequest` → `JsonElement` |
| `POST /api/ops/config-migrate` | defer | `runConfigMigrateApiOpsConfigMigratePost` | `RunConfigMigrateApiOpsConfigMigratePostRequest` → `JsonElement` |
| `POST /api/ops/debug-share` | defer | `runDebugShareEndpointApiOpsDebugSharePost` | `RunDebugShareEndpointApiOpsDebugSharePostRequest` → `JsonElement` |
| `POST /api/ops/doctor` | defer | `runDoctorApiOpsDoctorPost` | `RunDoctorApiOpsDoctorPostRequest` → `JsonElement` |
| `POST /api/ops/dump` | defer | `runDumpApiOpsDumpPost` | `RunDumpApiOpsDumpPostRequest` → `JsonElement` |
| `DELETE /api/ops/hooks` | defer | `deleteHookApiOpsHooksDelete` | `DeleteHookApiOpsHooksDeleteRequest` → `JsonElement` |
| `GET /api/ops/hooks` | defer | `listHooksApiOpsHooksGet` | `ListHooksApiOpsHooksGetRequest` → `ListHooksApiOpsHooksGetResponse` |
| `POST /api/ops/hooks` | defer | `createHookApiOpsHooksPost` | `CreateHookApiOpsHooksPostRequest` → `JsonElement` |
| `POST /api/ops/import` | defer | `runImportApiOpsImportPost` | `RunImportApiOpsImportPostRequest` → `JsonElement` |
| `POST /api/ops/import-upload` | no-call-site | `runImportUploadApiOpsImportUploadPost` | `RunImportUploadApiOpsImportUploadPostRequest` → `JsonElement` |
| `POST /api/ops/prompt-size` | defer | `runPromptSizeApiOpsPromptSizePost` | `RunPromptSizeApiOpsPromptSizePostRequest` → `JsonElement` |
| `POST /api/ops/security-audit` | defer | `runSecurityAuditApiOpsSecurityAuditPost` | `RunSecurityAuditApiOpsSecurityAuditPostRequest` → `JsonElement` |
| `POST /api/ops/transfer/chunk` | no-call-site | `appendTransferChunkApiOpsTransferChunkPost` | `AppendTransferChunkApiOpsTransferChunkPostRequest` → `JsonElement` |
| `POST /api/ops/transfer/pack` | no-call-site | `packTransferProfilesApiOpsTransferPackPost` | `PackTransferProfilesApiOpsTransferPackPostRequest` → `JsonElement` |
| `POST /api/ops/transfer/pack/discard` | no-call-site | `discardTransferPackApiOpsTransferPackDiscardPost` | `DiscardTransferPackApiOpsTransferPackDiscardPostRequest` → `JsonElement` |
| `GET /api/ops/transfer/profiles` | no-call-site | `listReceivableNamesApiOpsTransferProfilesGet` | `ListReceivableNamesApiOpsTransferProfilesGetRequest` → `ListReceivableNamesApiOpsTransferProfilesGetResponse` |
| `POST /api/ops/transfer/profiles` | no-call-site | `receiveTransferProfilesApiOpsTransferProfilesPost` | `ReceiveTransferProfilesApiOpsTransferProfilesPostRequest` → `JsonElement` |
| `GET /api/ops/transfer/profiles/status` | no-call-site | `transferProfilesStatusApiOpsTransferProfilesStatusGet` | `TransferProfilesStatusApiOpsTransferProfilesStatusGetRequest` → `JsonElement` |
| `POST /api/ops/transfer/profiles/undo` | no-call-site | `undoTransferProfilesApiOpsTransferProfilesUndoPost` | `UndoTransferProfilesApiOpsTransferProfilesUndoPostRequest` → `JsonElement` |
| `POST /api/ops/transfer/restore` | no-call-site | `restoreTransferApiOpsTransferRestorePost` | `RestoreTransferApiOpsTransferRestorePostRequest` → `JsonElement` |
| `GET /api/pairing` | no-call-site | `listPairingApiPairingGet` | `ListPairingApiPairingGetRequest` → `ListPairingApiPairingGetResponse` |
| `POST /api/pairing/approve` | no-call-site | `approvePairingApiPairingApprovePost` | `ApprovePairingApiPairingApprovePostRequest` → `JsonElement` |
| `POST /api/pairing/clear-pending` | no-call-site | `clearPendingPairingApiPairingClearPendingPost` | `ClearPendingPairingApiPairingClearPendingPostRequest` → `JsonElement` |
| `POST /api/pairing/revoke` | no-call-site | `revokePairingApiPairingRevokePost` | `RevokePairingApiPairingRevokePostRequest` → `JsonElement` |
| `GET /api/plugins/hermes-achievements/achievements` | migrated | `achievementsApiPluginsHermesAchievementsAchievementsGet` | `AchievementsApiPluginsHermesAchievementsAchievementsGetRequest` → `AchievementsApiPluginsHermesAchievementsAchievementsGetResponse` |
| `GET /api/plugins/hermes-achievements/recent-unlocks` | migrated | `recentUnlocksApiPluginsHermesAchievementsRecentUnlocksGet` | `RecentUnlocksApiPluginsHermesAchievementsRecentUnlocksGetRequest` → `List<RecentUnlocksApiPluginsHermesAchievementsRecentUnlocksGetResponseItem>` |
| `POST /api/plugins/hermes-achievements/rescan` | defer | `rescanApiPluginsHermesAchievementsRescanPost` | `RescanApiPluginsHermesAchievementsRescanPostRequest` → `JsonElement` |
| `POST /api/plugins/hermes-achievements/reset-state` | seam | `resetStateApiPluginsHermesAchievementsResetStatePost` | `ResetStateApiPluginsHermesAchievementsResetStatePostRequest` → `JsonElement` |
| `GET /api/plugins/hermes-achievements/scan-status` | migrated | `scanStatusApiPluginsHermesAchievementsScanStatusGet` | `ScanStatusApiPluginsHermesAchievementsScanStatusGetRequest` → `ScanStatusApiPluginsHermesAchievementsScanStatusGetResponse` |
| `GET /api/plugins/hermes-achievements/sessions/{session_id}/badges` | no-call-site | `sessionBadgesApiPluginsHermesAchievementsSessionsSessionIdBadgesGet` | `SessionBadgesApiPluginsHermesAchievementsSessionsSessionIdBadgesGetRequest` → `SessionBadgesApiPluginsHermesAchievementsSessionsSessionIdBadgesGetResponse` |
| `GET /api/plugins/kanban/assignees` | no-call-site | `getAssigneesApiPluginsKanbanAssigneesGet` | `GetAssigneesApiPluginsKanbanAssigneesGetRequest` → `GetAssigneesApiPluginsKanbanAssigneesGetResponse` |
| `DELETE /api/plugins/kanban/attachments/{attachment_id}` | no-call-site | `removeAttachmentApiPluginsKanbanAttachmentsAttachmentIdDelete` | `RemoveAttachmentApiPluginsKanbanAttachmentsAttachmentIdDeleteRequest` → `JsonElement` |
| `GET /api/plugins/kanban/attachments/{attachment_id}` | no-call-site | `downloadAttachmentApiPluginsKanbanAttachmentsAttachmentIdGet` | `DownloadAttachmentApiPluginsKanbanAttachmentsAttachmentIdGetRequest` → `JsonElement` |
| `GET /api/plugins/kanban/board` | defer | `getBoardEndpointApiPluginsKanbanBoardGet` | `GetBoardEndpointApiPluginsKanbanBoardGetRequest` → `GetBoardEndpointApiPluginsKanbanBoardGetResponse` |
| `GET /api/plugins/kanban/boards` | seam | `listBoardsApiPluginsKanbanBoardsGet` | `ListBoardsApiPluginsKanbanBoardsGetRequest` → `ListBoardsApiPluginsKanbanBoardsGetResponse` |
| `POST /api/plugins/kanban/boards` | no-call-site | `createBoardEndpointApiPluginsKanbanBoardsPost` | `CreateBoardEndpointApiPluginsKanbanBoardsPostRequest` → `JsonElement` |
| `POST /api/plugins/kanban/boards/import` | no-call-site | `importBoardEndpointApiPluginsKanbanBoardsImportPost` | `ImportBoardEndpointApiPluginsKanbanBoardsImportPostRequest` → `JsonElement` |
| `DELETE /api/plugins/kanban/boards/{slug}` | no-call-site | `deleteBoardApiPluginsKanbanBoardsSlugDelete` | `DeleteBoardApiPluginsKanbanBoardsSlugDeleteRequest` → `JsonElement` |
| `PATCH /api/plugins/kanban/boards/{slug}` | no-call-site | `renameBoardApiPluginsKanbanBoardsSlugPatch` | `RenameBoardApiPluginsKanbanBoardsSlugPatchRequest` → `JsonElement` |
| `POST /api/plugins/kanban/boards/{slug}/export` | no-call-site | `exportBoardEndpointApiPluginsKanbanBoardsSlugExportPost` | `ExportBoardEndpointApiPluginsKanbanBoardsSlugExportPostRequest` → `JsonElement` |
| `POST /api/plugins/kanban/boards/{slug}/switch` | seam | `switchBoardApiPluginsKanbanBoardsSlugSwitchPost` | `SwitchBoardApiPluginsKanbanBoardsSlugSwitchPostRequest` → `JsonElement` |
| `GET /api/plugins/kanban/config` | no-call-site | `getConfigApiPluginsKanbanConfigGet` | `GetConfigApiPluginsKanbanConfigGetRequest` → `GetConfigApiPluginsKanbanConfigGetResponse` |
| `GET /api/plugins/kanban/diagnostics` | no-call-site | `listDiagnosticsApiPluginsKanbanDiagnosticsGet` | `ListDiagnosticsApiPluginsKanbanDiagnosticsGetRequest` → `ListDiagnosticsApiPluginsKanbanDiagnosticsGetResponse` |
| `POST /api/plugins/kanban/dispatch` | no-call-site | `dispatchApiPluginsKanbanDispatchPost` | `DispatchApiPluginsKanbanDispatchPostRequest` → `JsonElement` |
| `POST /api/plugins/kanban/estimate` | no-call-site | `estimateTextEndpointApiPluginsKanbanEstimatePost` | `EstimateTextEndpointApiPluginsKanbanEstimatePostRequest` → `JsonElement` |
| `GET /api/plugins/kanban/home-channels` | no-call-site | `getHomeChannelsApiPluginsKanbanHomeChannelsGet` | `GetHomeChannelsApiPluginsKanbanHomeChannelsGetRequest` → `GetHomeChannelsApiPluginsKanbanHomeChannelsGetResponse` |
| `DELETE /api/plugins/kanban/links` | no-call-site | `deleteLinkApiPluginsKanbanLinksDelete` | `DeleteLinkApiPluginsKanbanLinksDeleteRequest` → `JsonElement` |
| `POST /api/plugins/kanban/links` | no-call-site | `addLinkApiPluginsKanbanLinksPost` | `AddLinkApiPluginsKanbanLinksPostRequest` → `JsonElement` |
| `GET /api/plugins/kanban/model-options` | no-call-site | `modelOptionsApiPluginsKanbanModelOptionsGet` | `ModelOptionsApiPluginsKanbanModelOptionsGetRequest` → `ModelOptionsApiPluginsKanbanModelOptionsGetResponse` |
| `GET /api/plugins/kanban/orchestration` | no-call-site | `getOrchestrationSettingsApiPluginsKanbanOrchestrationGet` | `GetOrchestrationSettingsApiPluginsKanbanOrchestrationGetRequest` → `GetOrchestrationSettingsApiPluginsKanbanOrchestrationGetResponse` |
| `PUT /api/plugins/kanban/orchestration` | no-call-site | `setOrchestrationSettingsApiPluginsKanbanOrchestrationPut` | `SetOrchestrationSettingsApiPluginsKanbanOrchestrationPutRequest` → `JsonElement` |
| `GET /api/plugins/kanban/profiles` | no-call-site | `listProfileRosterApiPluginsKanbanProfilesGet` | `ListProfileRosterApiPluginsKanbanProfilesGetRequest` → `ListProfileRosterApiPluginsKanbanProfilesGetResponse` |
| `PATCH /api/plugins/kanban/profiles/{profile_name}` | no-call-site | `updateProfileDescriptionApiPluginsKanbanProfilesProfileNamePatch` | `UpdateProfileDescriptionApiPluginsKanbanProfilesProfileNamePatchRequest` → `JsonElement` |
| `POST /api/plugins/kanban/profiles/{profile_name}/describe-auto` | no-call-site | `autoDescribeProfileApiPluginsKanbanProfilesProfileNameDescribeAutoPost` | `AutoDescribeProfileApiPluginsKanbanProfilesProfileNameDescribeAutoPostRequest` → `JsonElement` |
| `GET /api/plugins/kanban/projects` | no-call-site | `listKanbanProjectsApiPluginsKanbanProjectsGet` | `ListKanbanProjectsApiPluginsKanbanProjectsGetRequest` → `ListKanbanProjectsApiPluginsKanbanProjectsGetResponse` |
| `GET /api/plugins/kanban/runs/{run_id}` | no-call-site | `getRunEndpointApiPluginsKanbanRunsRunIdGet` | `GetRunEndpointApiPluginsKanbanRunsRunIdGetRequest` → `JsonElement` |
| `GET /api/plugins/kanban/runs/{run_id}/inspect` | no-call-site | `inspectRunEndpointApiPluginsKanbanRunsRunIdInspectGet` | `InspectRunEndpointApiPluginsKanbanRunsRunIdInspectGetRequest` → `JsonElement` |
| `POST /api/plugins/kanban/runs/{run_id}/terminate` | no-call-site | `terminateRunEndpointApiPluginsKanbanRunsRunIdTerminatePost` | `TerminateRunEndpointApiPluginsKanbanRunsRunIdTerminatePostRequest` → `JsonElement` |
| `GET /api/plugins/kanban/stats` | no-call-site | `getStatsApiPluginsKanbanStatsGet` | `GetStatsApiPluginsKanbanStatsGetRequest` → `GetStatsApiPluginsKanbanStatsGetResponse` |
| `POST /api/plugins/kanban/tasks` | defer | `createTaskApiPluginsKanbanTasksPost` | `CreateTaskApiPluginsKanbanTasksPostRequest` → `JsonElement` |
| `POST /api/plugins/kanban/tasks/bulk` | no-call-site | `bulkUpdateApiPluginsKanbanTasksBulkPost` | `BulkUpdateApiPluginsKanbanTasksBulkPostRequest` → `JsonElement` |
| `DELETE /api/plugins/kanban/tasks/{task_id}` | no-call-site | `deleteTaskApiPluginsKanbanTasksTaskIdDelete` | `DeleteTaskApiPluginsKanbanTasksTaskIdDeleteRequest` → `JsonElement` |
| `GET /api/plugins/kanban/tasks/{task_id}` | no-call-site | `getTaskApiPluginsKanbanTasksTaskIdGet` | `GetTaskApiPluginsKanbanTasksTaskIdGetRequest` → `JsonElement` |
| `PATCH /api/plugins/kanban/tasks/{task_id}` | seam | `updateTaskApiPluginsKanbanTasksTaskIdPatch` | `UpdateTaskApiPluginsKanbanTasksTaskIdPatchRequest` → `JsonElement` |
| `GET /api/plugins/kanban/tasks/{task_id}/attachments` | no-call-site | `listTaskAttachmentsApiPluginsKanbanTasksTaskIdAttachmentsGet` | `ListTaskAttachmentsApiPluginsKanbanTasksTaskIdAttachmentsGetRequest` → `JsonElement` |
| `POST /api/plugins/kanban/tasks/{task_id}/attachments` | no-call-site | `uploadTaskAttachmentApiPluginsKanbanTasksTaskIdAttachmentsPost` | `UploadTaskAttachmentApiPluginsKanbanTasksTaskIdAttachmentsPostRequest` → `JsonElement` |
| `POST /api/plugins/kanban/tasks/{task_id}/comments` | no-call-site | `addCommentApiPluginsKanbanTasksTaskIdCommentsPost` | `AddCommentApiPluginsKanbanTasksTaskIdCommentsPostRequest` → `JsonElement` |
| `POST /api/plugins/kanban/tasks/{task_id}/decompose` | no-call-site | `decomposeTaskEndpointApiPluginsKanbanTasksTaskIdDecomposePost` | `DecomposeTaskEndpointApiPluginsKanbanTasksTaskIdDecomposePostRequest` → `JsonElement` |
| `POST /api/plugins/kanban/tasks/{task_id}/estimate` | no-call-site | `estimateTaskEndpointApiPluginsKanbanTasksTaskIdEstimatePost` | `EstimateTaskEndpointApiPluginsKanbanTasksTaskIdEstimatePostRequest` → `JsonElement` |
| `DELETE /api/plugins/kanban/tasks/{task_id}/home-subscribe/{platform}` | no-call-site | `unsubscribeHomeApiPluginsKanbanTasksTaskIdHomeSubscribePlatformDelete` | `UnsubscribeHomeApiPluginsKanbanTasksTaskIdHomeSubscribePlatformDeleteRequest` → `JsonElement` |
| `POST /api/plugins/kanban/tasks/{task_id}/home-subscribe/{platform}` | no-call-site | `subscribeHomeApiPluginsKanbanTasksTaskIdHomeSubscribePlatformPost` | `SubscribeHomeApiPluginsKanbanTasksTaskIdHomeSubscribePlatformPostRequest` → `JsonElement` |
| `GET /api/plugins/kanban/tasks/{task_id}/log` | no-call-site | `getTaskLogApiPluginsKanbanTasksTaskIdLogGet` | `GetTaskLogApiPluginsKanbanTasksTaskIdLogGetRequest` → `JsonElement` |
| `POST /api/plugins/kanban/tasks/{task_id}/reassign` | no-call-site | `reassignTaskEndpointApiPluginsKanbanTasksTaskIdReassignPost` | `ReassignTaskEndpointApiPluginsKanbanTasksTaskIdReassignPostRequest` → `JsonElement` |
| `POST /api/plugins/kanban/tasks/{task_id}/reclaim` | no-call-site | `reclaimTaskEndpointApiPluginsKanbanTasksTaskIdReclaimPost` | `ReclaimTaskEndpointApiPluginsKanbanTasksTaskIdReclaimPostRequest` → `JsonElement` |
| `POST /api/plugins/kanban/tasks/{task_id}/specify` | no-call-site | `specifyTaskEndpointApiPluginsKanbanTasksTaskIdSpecifyPost` | `SpecifyTaskEndpointApiPluginsKanbanTasksTaskIdSpecifyPostRequest` → `JsonElement` |
| `GET /api/plugins/kanban/workers/active` | no-call-site | `listActiveWorkersApiPluginsKanbanWorkersActiveGet` | `ListActiveWorkersApiPluginsKanbanWorkersActiveGetRequest` → `ListActiveWorkersApiPluginsKanbanWorkersActiveGetResponse` |
| `GET /api/plugins/kanban/workflow` | no-call-site | `getWorkflowApiPluginsKanbanWorkflowGet` | `GetWorkflowApiPluginsKanbanWorkflowGetRequest` → `GetWorkflowApiPluginsKanbanWorkflowGetResponse` |
| `GET /api/portal` | migrated | `getPortalStatusApiPortalGet` | `GetPortalStatusApiPortalGetRequest` → `GetPortalStatusApiPortalGetResponse` |
| `GET /api/profiles` | defer | `listProfilesEndpointApiProfilesGet` | `ListProfilesEndpointApiProfilesGetRequest` → `ListProfilesEndpointApiProfilesGetResponse` |
| `POST /api/profiles` | seam | `createProfileEndpointApiProfilesPost` | `CreateProfileEndpointApiProfilesPostRequest` → `JsonElement` |
| `GET /api/profiles/active` | migrated | `getActiveProfileEndpointApiProfilesActiveGet` | `GetActiveProfileEndpointApiProfilesActiveGetRequest` → `GetActiveProfileEndpointApiProfilesActiveGetResponse` |
| `POST /api/profiles/active` | seam | `setActiveProfileEndpointApiProfilesActivePost` | `SetActiveProfileEndpointApiProfilesActivePostRequest` → `JsonElement` |
| `POST /api/profiles/import` | no-call-site | `importProfileEndpointApiProfilesImportPost` | `ImportProfileEndpointApiProfilesImportPostRequest` → `JsonElement` |
| `GET /api/profiles/projects/tree` | no-call-site | `getProfilesProjectsTreeApiProfilesProjectsTreeGet` | `GetProfilesProjectsTreeApiProfilesProjectsTreeGetRequest` → `GetProfilesProjectsTreeApiProfilesProjectsTreeGetResponse` |
| `GET /api/profiles/sessions` | no-call-site | `getProfilesSessionsApiProfilesSessionsGet` | `GetProfilesSessionsApiProfilesSessionsGetRequest` → `GetProfilesSessionsApiProfilesSessionsGetResponse` |
| `POST /api/profiles/sessions/pull-requests` | no-call-site | `postProfilesSessionsPullRequestsApiProfilesSessionsPullRequestsPost` | `PostProfilesSessionsPullRequestsApiProfilesSessionsPullRequestsPostRequest` → `JsonElement` |
| `GET /api/profiles/sessions/sidebar` | no-call-site | `getProfilesSessionsSidebarApiProfilesSessionsSidebarGet` | `GetProfilesSessionsSidebarApiProfilesSessionsSidebarGetRequest` → `GetProfilesSessionsSidebarApiProfilesSessionsSidebarGetResponse` |
| `DELETE /api/profiles/{name}` | no-call-site | `deleteProfileEndpointApiProfilesNameDelete` | `DeleteProfileEndpointApiProfilesNameDeleteRequest` → `JsonElement` |
| `PATCH /api/profiles/{name}` | no-call-site | `renameProfileEndpointApiProfilesNamePatch` | `RenameProfileEndpointApiProfilesNamePatchRequest` → `JsonElement` |
| `POST /api/profiles/{name}/describe-auto` | no-call-site | `describeProfileAutoEndpointApiProfilesNameDescribeAutoPost` | `DescribeProfileAutoEndpointApiProfilesNameDescribeAutoPostRequest` → `JsonElement` |
| `PUT /api/profiles/{name}/description` | seam | `updateProfileDescriptionEndpointApiProfilesNameDescriptionPut` | `UpdateProfileDescriptionEndpointApiProfilesNameDescriptionPutRequest` → `JsonElement` |
| `GET /api/profiles/{name}/desktop-overlay` | no-call-site | `getProfileDesktopOverlayApiProfilesNameDesktopOverlayGet` | `GetProfileDesktopOverlayApiProfilesNameDesktopOverlayGetRequest` → `GetProfileDesktopOverlayApiProfilesNameDesktopOverlayGetResponse` |
| `POST /api/profiles/{name}/export` | no-call-site | `exportProfileEndpointApiProfilesNameExportPost` | `ExportProfileEndpointApiProfilesNameExportPostRequest` → `JsonElement` |
| `POST /api/profiles/{name}/export/download` | no-call-site | `downloadProfileExportEndpointApiProfilesNameExportDownloadPost` | `DownloadProfileExportEndpointApiProfilesNameExportDownloadPostRequest` → `JsonElement` |
| `PUT /api/profiles/{name}/model` | seam | `updateProfileModelEndpointApiProfilesNameModelPut` | `UpdateProfileModelEndpointApiProfilesNameModelPutRequest` → `JsonElement` |
| `POST /api/profiles/{name}/open-terminal` | no-call-site | `openProfileTerminalEndpointApiProfilesNameOpenTerminalPost` | `OpenProfileTerminalEndpointApiProfilesNameOpenTerminalPostRequest` → `JsonElement` |
| `GET /api/profiles/{name}/setup-command` | no-call-site | `getProfileSetupCommandApiProfilesNameSetupCommandGet` | `GetProfileSetupCommandApiProfilesNameSetupCommandGetRequest` → `GetProfileSetupCommandApiProfilesNameSetupCommandGetResponse` |
| `GET /api/profiles/{name}/soul` | migrated | `getProfileSoulApiProfilesNameSoulGet` | `GetProfileSoulApiProfilesNameSoulGetRequest` → `GetProfileSoulApiProfilesNameSoulGetResponse` |
| `PUT /api/profiles/{name}/soul` | seam | `updateProfileSoulApiProfilesNameSoulPut` | `UpdateProfileSoulApiProfilesNameSoulPutRequest` → `JsonElement` |
| `GET /api/providers/custom-endpoints` | no-call-site | `listCustomEndpointsApiProvidersCustomEndpointsGet` | `ListCustomEndpointsApiProvidersCustomEndpointsGetRequest` → `ListCustomEndpointsApiProvidersCustomEndpointsGetResponse` |
| `POST /api/providers/custom-endpoints` | no-call-site | `upsertCustomEndpointApiProvidersCustomEndpointsPost` | `UpsertCustomEndpointApiProvidersCustomEndpointsPostRequest` → `JsonElement` |
| `POST /api/providers/custom-endpoints/validate` | no-call-site | `validateCustomEndpointApiProvidersCustomEndpointsValidatePost` | `ValidateCustomEndpointApiProvidersCustomEndpointsValidatePostRequest` → `JsonElement` |
| `DELETE /api/providers/custom-endpoints/{endpoint_id}` | no-call-site | `deleteCustomEndpointApiProvidersCustomEndpointsEndpointIdDelete` | `DeleteCustomEndpointApiProvidersCustomEndpointsEndpointIdDeleteRequest` → `JsonElement` |
| `POST /api/providers/custom-endpoints/{endpoint_id}/activate` | no-call-site | `activateCustomEndpointApiProvidersCustomEndpointsEndpointIdActivatePost` | `ActivateCustomEndpointApiProvidersCustomEndpointsEndpointIdActivatePostRequest` → `JsonElement` |
| `GET /api/providers/oauth` | defer | `listOauthProvidersApiProvidersOauthGet` | `ListOauthProvidersApiProvidersOauthGetRequest` → `ListOauthProvidersApiProvidersOauthGetResponse` |
| `GET /api/providers/oauth/nous/handoff` | no-call-site | `nousHandoffStatusApiProvidersOauthNousHandoffGet` | `NousHandoffStatusApiProvidersOauthNousHandoffGetRequest` → `NousHandoffStatusApiProvidersOauthNousHandoffGetResponse` |
| `DELETE /api/providers/oauth/sessions/{session_id}` | seam | `cancelOauthSessionApiProvidersOauthSessionsSessionIdDelete` | `CancelOauthSessionApiProvidersOauthSessionsSessionIdDeleteRequest` → `JsonElement` |
| `DELETE /api/providers/oauth/{provider_id}` | seam | `disconnectOauthProviderApiProvidersOauthProviderIdDelete` | `DisconnectOauthProviderApiProvidersOauthProviderIdDeleteRequest` → `JsonElement` |
| `GET /api/providers/oauth/{provider_id}/accounts` | no-call-site | `listCliLoginAccountsApiProvidersOauthProviderIdAccountsGet` | `ListCliLoginAccountsApiProvidersOauthProviderIdAccountsGetRequest` → `JsonElement` |
| `DELETE /api/providers/oauth/{provider_id}/accounts/{entry_id}` | no-call-site | `removeCliLoginAccountApiProvidersOauthProviderIdAccountsEntryIdDelete` | `RemoveCliLoginAccountApiProvidersOauthProviderIdAccountsEntryIdDeleteRequest` → `JsonElement` |
| `GET /api/providers/oauth/{provider_id}/poll/{session_id}` | defer | `pollOauthSessionApiProvidersOauthProviderIdPollSessionIdGet` | `PollOauthSessionApiProvidersOauthProviderIdPollSessionIdGetRequest` → `JsonElement` |
| `POST /api/providers/oauth/{provider_id}/start` | defer | `startOauthLoginApiProvidersOauthProviderIdStartPost` | `StartOauthLoginApiProvidersOauthProviderIdStartPostRequest` → `JsonElement` |
| `POST /api/providers/oauth/{provider_id}/submit` | defer | `submitOauthCodeApiProvidersOauthProviderIdSubmitPost` | `SubmitOauthCodeApiProvidersOauthProviderIdSubmitPostRequest` → `JsonElement` |
| `POST /api/providers/validate` | no-call-site | `validateProviderCredentialApiProvidersValidatePost` | `ValidateProviderCredentialApiProvidersValidatePostRequest` → `JsonElement` |
| `DELETE /api/relay/{connection_id}/{path}` | no-call-site | `relayHttpApiRelayConnectionIdPathGet` | `RelayHttpApiRelayConnectionIdPathGetRequest` → `JsonElement` |
| `GET /api/relay/{connection_id}/{path}` | no-call-site | `relayHttpApiRelayConnectionIdPathGet2` | `RelayHttpApiRelayConnectionIdPathGet2Request` → `JsonElement` |
| `PATCH /api/relay/{connection_id}/{path}` | no-call-site | `relayHttpApiRelayConnectionIdPathGet3` | `RelayHttpApiRelayConnectionIdPathGet3Request` → `JsonElement` |
| `POST /api/relay/{connection_id}/{path}` | no-call-site | `relayHttpApiRelayConnectionIdPathGet4` | `RelayHttpApiRelayConnectionIdPathGet4Request` → `JsonElement` |
| `PUT /api/relay/{connection_id}/{path}` | no-call-site | `relayHttpApiRelayConnectionIdPathGet5` | `RelayHttpApiRelayConnectionIdPathGet5Request` → `JsonElement` |
| `GET /api/sessions` | migrated | manual | manual route |
| `POST /api/sessions/bulk-delete` | defer | `bulkDeleteSessionsEndpointApiSessionsBulkDeletePost` | `BulkDeleteSessionsEndpointApiSessionsBulkDeletePostRequest` → `JsonElement` |
| `DELETE /api/sessions/empty` | no-call-site | `deleteEmptySessionsEndpointApiSessionsEmptyDelete` | `DeleteEmptySessionsEndpointApiSessionsEmptyDeleteRequest` → `JsonElement` |
| `GET /api/sessions/empty/count` | no-call-site | `countEmptySessionsEndpointApiSessionsEmptyCountGet` | `CountEmptySessionsEndpointApiSessionsEmptyCountGetRequest` → `CountEmptySessionsEndpointApiSessionsEmptyCountGetResponse` |
| `POST /api/sessions/import` | no-call-site | `importSessionsEndpointApiSessionsImportPost` | `ImportSessionsEndpointApiSessionsImportPostRequest` → `JsonElement` |
| `POST /api/sessions/owner-backfill` | no-call-site | `backfillSessionOwnerProfilesApiSessionsOwnerBackfillPost` | `BackfillSessionOwnerProfilesApiSessionsOwnerBackfillPostRequest` → `JsonElement` |
| `POST /api/sessions/prune` | seam | `pruneSessionsEndpointApiSessionsPrunePost` | `PruneSessionsEndpointApiSessionsPrunePostRequest` → `JsonElement` |
| `GET /api/sessions/search` | migrated | manual | manual route |
| `GET /api/sessions/stats` | migrated | manual | manual route |
| `DELETE /api/sessions/{session_id}` | migrated | manual | manual route |
| `GET /api/sessions/{session_id}` | migrated | manual | manual route |
| `PATCH /api/sessions/{session_id}` | seam | `renameSessionEndpointApiSessionsSessionIdPatch` | `RenameSessionEndpointApiSessionsSessionIdPatchRequest` → `JsonElement` |
| `GET /api/sessions/{session_id}/export` | no-call-site | `exportSessionEndpointApiSessionsSessionIdExportGet` | `ExportSessionEndpointApiSessionsSessionIdExportGetRequest` → `ExportSessionEndpointApiSessionsSessionIdExportGetResponse` |
| `GET /api/sessions/{session_id}/latest-descendant` | migrated | manual | manual route |
| `GET /api/sessions/{session_id}/messages` | migrated | manual | manual route |
| `GET /api/sessions/{session_id}/messages/around` | no-call-site | `getSessionMessagesAroundApiSessionsSessionIdMessagesAroundGet` | `GetSessionMessagesAroundApiSessionsSessionIdMessagesAroundGetRequest` → `GetSessionMessagesAroundApiSessionsSessionIdMessagesAroundGetResponse` |
| `GET /api/sessions/{session_id}/messages/{message_id}` | no-call-site | `getSessionMessageApiSessionsSessionIdMessagesMessageIdGet` | `GetSessionMessageApiSessionsSessionIdMessagesMessageIdGetRequest` → `GetSessionMessageApiSessionsSessionIdMessagesMessageIdGetResponse` |
| `GET /api/sessions/{session_id}/mutation-snapshot` | migrated | manual | manual route |
| `GET /api/sessions/{session_id}/timeline` | no-call-site | `getSessionTimelineApiSessionsSessionIdTimelineGet` | `GetSessionTimelineApiSessionsSessionIdTimelineGetRequest` → `GetSessionTimelineApiSessionsSessionIdTimelineGetResponse` |
| `GET /api/shared-metrics/consent` | no-call-site | `getSharedMetricsConsentApiSharedMetricsConsentGet` | `GetSharedMetricsConsentApiSharedMetricsConsentGetRequest` → `GetSharedMetricsConsentApiSharedMetricsConsentGetResponse` |
| `PUT /api/shared-metrics/consent` | no-call-site | `putSharedMetricsConsentApiSharedMetricsConsentPut` | `PutSharedMetricsConsentApiSharedMetricsConsentPutRequest` → `JsonElement` |
| `GET /api/skills` | defer | `getSkillsApiSkillsGet` | `GetSkillsApiSkillsGetRequest` → `List<GetSkillsApiSkillsGetResponseItem>` |
| `POST /api/skills` | no-call-site | `createSkillApiSkillsPost` | `CreateSkillApiSkillsPostRequest` → `JsonElement` |
| `GET /api/skills/content` | defer | `getSkillContentApiSkillsContentGet` | `GetSkillContentApiSkillsContentGetRequest` → `JsonElement` |
| `PUT /api/skills/content` | seam | `updateSkillContentApiSkillsContentPut` | `UpdateSkillContentApiSkillsContentPutRequest` → `JsonElement` |
| `POST /api/skills/hub/install` | defer | `installSkillHubApiSkillsHubInstallPost` | `InstallSkillHubApiSkillsHubInstallPostRequest` → `JsonElement` |
| `GET /api/skills/hub/official` | no-call-site | `listOfficialSkillsApiSkillsHubOfficialGet` | `ListOfficialSkillsApiSkillsHubOfficialGetRequest` → `ListOfficialSkillsApiSkillsHubOfficialGetResponse` |
| `GET /api/skills/hub/preview` | defer | `previewSkillHubApiSkillsHubPreviewGet` | `PreviewSkillHubApiSkillsHubPreviewGetRequest` → `JsonElement` |
| `GET /api/skills/hub/scan` | defer | `scanSkillHubApiSkillsHubScanGet` | `ScanSkillHubApiSkillsHubScanGetRequest` → `JsonElement` |
| `GET /api/skills/hub/search` | defer | `searchSkillsHubApiSkillsHubSearchGet` | `SearchSkillsHubApiSkillsHubSearchGetRequest` → `SearchSkillsHubApiSkillsHubSearchGetResponse` |
| `GET /api/skills/hub/sources` | seam | `listSkillsHubSourcesApiSkillsHubSourcesGet` | `ListSkillsHubSourcesApiSkillsHubSourcesGetRequest` → `ListSkillsHubSourcesApiSkillsHubSourcesGetResponse` |
| `POST /api/skills/hub/uninstall` | defer | `uninstallSkillHubApiSkillsHubUninstallPost` | `UninstallSkillHubApiSkillsHubUninstallPostRequest` → `JsonElement` |
| `POST /api/skills/hub/update` | defer | `updateSkillsHubApiSkillsHubUpdatePost` | `UpdateSkillsHubApiSkillsHubUpdatePostRequest` → `JsonElement` |
| `GET /api/skills/hub/updates` | no-call-site | `listSkillHubUpdatesApiSkillsHubUpdatesGet` | `ListSkillHubUpdatesApiSkillsHubUpdatesGetRequest` → `ListSkillHubUpdatesApiSkillsHubUpdatesGetResponse` |
| `PUT /api/skills/lock` | no-call-site | `lockSkillApiSkillsLockPut` | `LockSkillApiSkillsLockPutRequest` → `JsonElement` |
| `PUT /api/skills/toggle` | seam | `toggleSkillApiSkillsTogglePut` | `ToggleSkillApiSkillsTogglePutRequest` → `JsonElement` |
| `GET /api/ssh/ownership` | no-call-site | `getSshOwnershipApiSshOwnershipGet` | `GetSshOwnershipApiSshOwnershipGetRequest` → `JsonElement` |
| `GET /api/status` | seam | `getStatusApiStatusGet` | `GetStatusApiStatusGetRequest` → `GetStatusApiStatusGetResponse` |
| `GET /api/system/stats` | defer | `getSystemStatsApiSystemStatsGet` | `GetSystemStatsApiSystemStatsGetRequest` → `GetSystemStatsApiSystemStatsGetResponse` |
| `POST /api/tools/computer-use/permissions/grant` | no-call-site | `grantComputerUsePermissionsApiToolsComputerUsePermissionsGrantPost` | `GrantComputerUsePermissionsApiToolsComputerUsePermissionsGrantPostRequest` → `JsonElement` |
| `GET /api/tools/computer-use/status` | no-call-site | `getComputerUseStatusApiToolsComputerUseStatusGet` | `GetComputerUseStatusApiToolsComputerUseStatusGetRequest` → `GetComputerUseStatusApiToolsComputerUseStatusGetResponse` |
| `PUT /api/tools/terminal/backend` | no-call-site | `selectTerminalBackendApiToolsTerminalBackendPut` | `SelectTerminalBackendApiToolsTerminalBackendPutRequest` → `JsonElement` |
| `GET /api/tools/terminal/backends` | no-call-site | `getTerminalBackendsApiToolsTerminalBackendsGet` | `GetTerminalBackendsApiToolsTerminalBackendsGetRequest` → `GetTerminalBackendsApiToolsTerminalBackendsGetResponse` |
| `GET /api/tools/toolsets` | migrated | `getToolsetsApiToolsToolsetsGet` | `GetToolsetsApiToolsToolsetsGetRequest` → `List<GetToolsetsApiToolsToolsetsGetResponseItem>` |
| `PUT /api/tools/toolsets/{name}` | seam | `toggleToolsetApiToolsToolsetsNamePut` | `ToggleToolsetApiToolsToolsetsNamePutRequest` → `JsonElement` |
| `GET /api/tools/toolsets/{name}/config` | no-call-site | `getToolsetConfigApiToolsToolsetsNameConfigGet` | `GetToolsetConfigApiToolsToolsetsNameConfigGetRequest` → `JsonElement` |
| `PUT /api/tools/toolsets/{name}/env` | no-call-site | `saveToolsetEnvApiToolsToolsetsNameEnvPut` | `SaveToolsetEnvApiToolsToolsetsNameEnvPutRequest` → `JsonElement` |
| `PUT /api/tools/toolsets/{name}/model` | no-call-site | `selectToolsetModelApiToolsToolsetsNameModelPut` | `SelectToolsetModelApiToolsToolsetsNameModelPutRequest` → `JsonElement` |
| `GET /api/tools/toolsets/{name}/models` | no-call-site | `getToolsetModelsApiToolsToolsetsNameModelsGet` | `GetToolsetModelsApiToolsToolsetsNameModelsGetRequest` → `JsonElement` |
| `POST /api/tools/toolsets/{name}/post-setup` | no-call-site | `runToolsetPostSetupApiToolsToolsetsNamePostSetupPost` | `RunToolsetPostSetupApiToolsToolsetsNamePostSetupPostRequest` → `JsonElement` |
| `PUT /api/tools/toolsets/{name}/provider` | no-call-site | `selectToolsetProviderApiToolsToolsetsNameProviderPut` | `SelectToolsetProviderApiToolsToolsetsNameProviderPutRequest` → `JsonElement` |
| `GET /api/ui-preferences` | no-call-site | `getUiPreferencesApiUiPreferencesGet` | `GetUiPreferencesApiUiPreferencesGetRequest` → `JsonElement` |
| `PATCH /api/ui-preferences` | no-call-site | `patchUiPreferencesApiUiPreferencesPatch` | `PatchUiPreferencesApiUiPreferencesPatchRequest` → `JsonElement` |
| `POST /api/webapp-access/restart` | no-call-site | `restartWebappAccessApiWebappAccessRestartPost` | `RestartWebappAccessApiWebappAccessRestartPostRequest` → `JsonElement` |
| `POST /api/webapp-access/start` | no-call-site | `startWebappAccessApiWebappAccessStartPost` | `StartWebappAccessApiWebappAccessStartPostRequest` → `JsonElement` |
| `GET /api/webapp-access/status` | no-call-site | `webappAccessStatusApiWebappAccessStatusGet` | `WebappAccessStatusApiWebappAccessStatusGetRequest` → `JsonElement` |
| `POST /api/webapp-access/stop` | no-call-site | `stopWebappAccessApiWebappAccessStopPost` | `StopWebappAccessApiWebappAccessStopPostRequest` → `JsonElement` |
| `POST /api/webapp/experiments/evaluate` | no-call-site | `evaluateExperimentsApiWebappExperimentsEvaluatePost` | `EvaluateExperimentsApiWebappExperimentsEvaluatePostRequest` → `JsonElement` |
| `POST /api/webapp/socket-ticket` | no-call-site | `issueSocketTicketApiWebappSocketTicketPost` | `IssueSocketTicketApiWebappSocketTicketPostRequest` → `JsonElement` |
| `POST /api/webapp/window-ticket` | no-call-site | `issueWindowTicketApiWebappWindowTicketPost` | `IssueWindowTicketApiWebappWindowTicketPostRequest` → `JsonElement` |
| `GET /api/webhooks` | migrated | `listWebhooksApiWebhooksGet` | `ListWebhooksApiWebhooksGetRequest` → `ListWebhooksApiWebhooksGetResponse` |
| `POST /api/webhooks` | defer | `createWebhookApiWebhooksPost` | `CreateWebhookApiWebhooksPostRequest` → `JsonElement` |
| `POST /api/webhooks/enable` | seam | `enableWebhooksApiWebhooksEnablePost` | `EnableWebhooksApiWebhooksEnablePostRequest` → `JsonElement` |
| `DELETE /api/webhooks/{name}` | defer | `deleteWebhookApiWebhooksNameDelete` | `DeleteWebhookApiWebhooksNameDeleteRequest` → `JsonElement` |
| `PUT /api/webhooks/{name}/enabled` | seam | `setWebhookEnabledApiWebhooksNameEnabledPut` | `SetWebhookEnabledApiWebhooksNameEnabledPutRequest` → `JsonElement` |
| `GET /assets/webapp-guest.html` | no-call-site | `guestDocumentAssetsWebappGuestHtmlGet` | `GuestDocumentAssetsWebappGuestHtmlGetRequest` → `JsonElement` |
| `GET /assets/webapp-preview.html` | no-call-site | `previewDocumentAssetsWebappPreviewHtmlGet` | `PreviewDocumentAssetsWebappPreviewHtmlGetRequest` → `JsonElement` |
| `GET /assets/webapp-preview.js` | no-call-site | `previewLoaderAssetsWebappPreviewJsGet` | `PreviewLoaderAssetsWebappPreviewJsGetRequest` → `JsonElement` |
| `GET /assets/{filename}.css` | no-call-site | `serveCssAssetsFilenameCssGet` | `ServeCssAssetsFilenameCssGetRequest` → `JsonElement` |
| `GET /auth/callback` | no-call-site | `authCallbackAuthCallbackGet` | `AuthCallbackAuthCallbackGetRequest` → `JsonElement` |
| `GET /auth/login` | no-call-site | `authLoginAuthLoginGet` | `AuthLoginAuthLoginGetRequest` → `JsonElement` |
| `POST /auth/logout` | no-call-site | `authLogoutAuthLogoutPost` | `AuthLogoutAuthLogoutPostRequest` → `JsonElement` |
| `GET /auth/native/authorize` | no-call-site | `authNativeAuthorizeAuthNativeAuthorizeGet` | `AuthNativeAuthorizeAuthNativeAuthorizeGetRequest` → `JsonElement` |
| `POST /auth/native/refresh` | no-call-site | `authNativeRefreshAuthNativeRefreshPost` | `AuthNativeRefreshAuthNativeRefreshPostRequest` → `JsonElement` |
| `POST /auth/native/token` | no-call-site | `authNativeTokenAuthNativeTokenPost` | `AuthNativeTokenAuthNativeTokenPostRequest` → `JsonElement` |
| `POST /auth/password-login` | seam | `authPasswordLoginAuthPasswordLoginPost` | `AuthPasswordLoginAuthPasswordLoginPostRequest` → `AuthPasswordLoginAuthPasswordLoginPostResponse` |
| `GET /dashboard-plugins/@{profile}/{plugin_name}/{file_path}` | no-call-site | `serveProfilePluginAssetDashboardPluginsProfilePluginNameFilePathGet` | `ServeProfilePluginAssetDashboardPluginsProfilePluginNameFilePathGetRequest` → `JsonElement` |
| `GET /dashboard-plugins/{plugin_name}/{file_path}` | no-call-site | `servePluginAssetDashboardPluginsPluginNameFilePathGet` | `ServePluginAssetDashboardPluginsPluginNameFilePathGetRequest` → `JsonElement` |
| `GET /login` | no-call-site | `loginPageLoginGet` | `LoginPageLoginGetRequest` → `JsonElement` |
| `GET /webapp/gateway-connections/oauth/callback` | no-call-site | `oauthCallbackWebappGatewayConnectionsOauthCallbackGet` | `OauthCallbackWebappGatewayConnectionsOauthCallbackGetRequest` → `JsonElement` |
| `GET /webapp/launch` | no-call-site | `launchPageWebappLaunchGet` | `LaunchPageWebappLaunchGetRequest` → `JsonElement` |
| `GET /webapp/window` | no-call-site | `childWindowPageWebappWindowGet` | `ChildWindowPageWebappWindowGetRequest` → `JsonElement` |
| `POST /webapp/window-session` | no-call-site | `redeemWindowTicketWebappWindowSessionPost` | `RedeemWindowTicketWebappWindowSessionPostRequest` → `JsonElement` |
| `GET /{full_path}` | no-call-site | `serveSpaFullPathGet` | `ServeSpaFullPathGetRequest` → `JsonElement` |
