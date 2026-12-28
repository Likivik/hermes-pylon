package com.m57.hermescontrol.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AgentPluginScanFinding(
    val severity: String = "",
    val category: String = "",
    val file: String = "",
    val line: Long = 0,
    val description: String = "",
)

@Serializable
data class PluginInstallResult(
    val ok: Boolean = false,
    @SerialName("plugin_name") val pluginName: String? = null,
    val warnings: List<String> = emptyList(),
    @SerialName("missing_env") val missingEnv: List<String> = emptyList(),
    val enabled: Boolean? = null,
    val error: String? = null,
    @SerialName("scan_blocked") val scanBlocked: Boolean = false,
    @SerialName("scan_verdict") val scanVerdict: String? = null,
    @SerialName("scan_findings") val scanFindings: List<AgentPluginScanFinding> = emptyList(),
    @SerialName("source_moved") val sourceMoved: Boolean = false,
    @SerialName("kept_disabled") val keptDisabled: Boolean = false,
)

@Serializable
data class PluginUpdateResult(
    val ok: Boolean = false,
    val name: String? = null,
    val output: String? = null,
    val unchanged: Boolean = false,
    val error: String? = null,
    @SerialName("consent_required") val consentRequired: Boolean = false,
    val sha: String? = null,
    @SerialName("delta_lines") val deltaLines: List<String> = emptyList(),
    @SerialName("scan_blocked") val scanBlocked: Boolean = false,
    @SerialName("scan_verdict") val scanVerdict: String? = null,
    @SerialName("scan_findings") val scanFindings: List<AgentPluginScanFinding> = emptyList(),
)

@Serializable
data class PluginUpdateAllResult(
    val results: List<PluginUpdateAllItem> = emptyList(),
    val skipped: List<PluginUpdateAllSkipped> = emptyList(),
    val current: Long = 0,
)

@Serializable
data class PluginUpdateAllItem(
    val name: String = "",
    val status: String = "",
    val detail: String = "",
)

@Serializable
data class PluginUpdateAllSkipped(
    val name: String = "",
    val reason: String = "",
)

@Serializable
data class PluginAutoUpdateState(
    @SerialName("auto_apply") val autoApply: Boolean = false,
    @SerialName("check_hours") val checkHours: Double = 0.0,
)

@Serializable
data class PluginCatalogResponse(
    val entries: List<PluginCatalogEntry> = emptyList(),
    val removed: List<PluginCatalogRemovedEntry> = emptyList(),
    @SerialName("generated_at") val generatedAt: String? = null,
)

@Serializable
data class PluginCatalogEntry(
    val name: String = "",
    val description: String = "",
    val repo: String = "",
    val sha: String = "",
    @SerialName("sha_short") val shaShort: String = "",
    val tier: String = "",
    val maintainer: String = "",
    @SerialName("requires_hermes") val requiresHermes: String = "",
    val platforms: List<String> = emptyList(),
    val capabilities: PluginCatalogCapabilities = PluginCatalogCapabilities(),
    @SerialName("docs_url") val docsUrl: String = "",
    @SerialName("capability_summary") val capabilitySummary: String = "",
    val installed: Boolean = false,
    @SerialName("installed_sha") val installedSha: String? = null,
    @SerialName("update_available") val updateAvailable: Boolean = false,
    @SerialName("runtime_status") val runtimeStatus: String? = null,
)

@Serializable
data class PluginCatalogCapabilities(
    @SerialName("provides_tools") val providesTools: List<String> = emptyList(),
    @SerialName("provides_hooks") val providesHooks: List<String> = emptyList(),
    @SerialName("provides_middleware") val providesMiddleware: List<String> = emptyList(),
    @SerialName("requires_env") val requiresEnv: List<String> = emptyList(),
)

@Serializable
data class PluginCatalogRemovedEntry(
    val name: String = "",
    val repo: String = "",
    val reason: String = "",
    val date: String = "",
)
