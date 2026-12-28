package com.m57.hermescontrol.ui.plugins

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.data.model.AgentPluginInstallBody
import com.m57.hermescontrol.data.model.AgentPluginScanFinding
import com.m57.hermescontrol.data.model.PluginAutoUpdateState
import com.m57.hermescontrol.data.model.PluginCatalogEntry
import com.m57.hermescontrol.data.model.PluginInfo
import com.m57.hermescontrol.data.model.PluginProvidersPutRequest
import com.m57.hermescontrol.data.model.PluginUpdateResult
import com.m57.hermescontrol.data.model.ProviderOption
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.DefaultPlugins
import com.m57.hermescontrol.data.remote.source.Plugins
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.m57.hermescontrol.util.ioDispatcher as ioDispatcher

data class PluginInstallReviewUi(
    val body: AgentPluginInstallBody,
    val catalogEntry: PluginCatalogEntry? = null,
    val scanFindings: List<AgentPluginScanFinding> = emptyList(),
    val scanVerdict: String? = null,
    val blocking: Boolean = false,
)

data class PluginUpdateConsentUi(
    val name: String,
    val sha: String? = null,
    val deltaLines: List<String> = emptyList(),
)

data class PluginUpdateScanUi(
    val name: String,
    val verdict: String? = null,
    val findings: List<AgentPluginScanFinding> = emptyList(),
    val acceptCapabilities: Boolean = false,
)

data class PluginsUiState(
    val isLoading: Boolean = false,
    val plugins: List<PluginInfo> = emptyList(),
    val orphanPlugins: List<PluginInfo> = emptyList(),
    val error: UiFailure? = null,
    val toastMessage: String? = null,
    // Install state
    val installUrl: String = "",
    val installForce: Boolean = false,
    val installEnable: Boolean = true,
    val installBusy: Boolean = false,
    val installReview: PluginInstallReviewUi? = null,
    // Catalog, auto-update and bulk update state
    val catalog: List<PluginCatalogEntry> = emptyList(),
    val catalogBusy: Boolean = false,
    val autoUpdate: PluginAutoUpdateState? = null,
    val autoUpdateBusy: Boolean = false,
    val updateAllBusy: Boolean = false,
    val updateConsent: PluginUpdateConsentUi? = null,
    val updateScan: PluginUpdateScanUi? = null,
    // Provider selection state
    val memoryProvider: String = "",
    val memoryOptions: List<ProviderOption> = emptyList(),
    val contextEngine: String = "compressor",
    val contextOptions: List<ProviderOption> = emptyList(),
    val providerBusy: Boolean = false,
    // Plugin row operation state
    val rowBusy: String? = null,
    // Confirm remove dialog
    val removeConfirmPlugin: String? = null,
    // Rescan
    val rescanBusy: Boolean = false,
) {
    /** Built-in memory provider sentinel — empty string means "use config defaults" */
    val isMemoryBuiltin: Boolean
        get() = memoryProvider.isEmpty()

    companion object {
        const val MEMORY_PROVIDER_BUILTIN = ""
    }
}

class PluginsViewModel(
    private val ioDispatcher: CoroutineDispatcher = AppEnvironment.current.io,
    private val source: Plugins = DefaultPlugins(GatewayConnection.hermesApi),
) :
    ViewModel(),
        ToastHost {
    private val _uiState = MutableStateFlow(PluginsUiState())
    val uiState: StateFlow<PluginsUiState> = _uiState.asStateFlow()

    fun loadPlugins() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("load plugins") { source.getPlugins() }
                }
            when (result) {
                is NetworkResult.Success -> {
                    val data = result.data
                    val plugins = data.plugins.orEmpty()
                    val providers = data.providers
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            plugins = plugins,
                            orphanPlugins =
                                data.orphanDashboardPlugins.orEmpty().map {
                                    PluginInfo(
                                        name = it.name ?: "unknown",
                                        description = it.description ?: it.label,
                                        version = null,
                                        source = null,
                                        runtimeStatus = null,
                                    )
                                },
                            memoryProvider = providers?.memoryProvider ?: "",
                            memoryOptions = providers?.memoryOptions.orEmpty(),
                            contextEngine = providers?.contextEngine ?: "compressor",
                            contextOptions = providers?.contextOptions.orEmpty(),
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    val failure = UiFailure.fromNetwork(result, "Failed to load plugins")
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = failure,
                        )
                    }
                }
            }
        }
    }

    fun updateInstallUrl(url: String) {
        _uiState.update { it.copy(installUrl = url) }
    }

    fun updateInstallForce(force: Boolean) {
        _uiState.update { it.copy(installForce = force) }
    }

    fun updateInstallEnable(enable: Boolean) {
        _uiState.update { it.copy(installEnable = enable) }
    }

    fun installPluginFromUrl() {
        val url = _uiState.value.installUrl.trim()
        if (url.isEmpty()) {
            _uiState.update { it.copy(toastMessage = "Please enter a plugin identifier") }
            return
        }
        startInstall(
            AgentPluginInstallBody(
                identifier = url,
                force = _uiState.value.installForce,
                enable = _uiState.value.installEnable,
            ),
            catalogEntry = null,
        )
    }

    fun requestCatalogInstall(entry: PluginCatalogEntry) {
        val state = _uiState.value
        _uiState.update {
            it.copy(
                installReview =
                    PluginInstallReviewUi(
                        body =
                            AgentPluginInstallBody(
                                identifier = entry.name,
                                catalogName = entry.name,
                                force = state.installForce,
                                enable = state.installEnable,
                            ),
                        catalogEntry = entry,
                    ),
            )
        }
    }

    fun confirmInstallReview() {
        val review = _uiState.value.installReview ?: return
        if (review.blocking) return
        startInstall(review.body, review.catalogEntry)
    }

    fun cancelInstallReview() {
        _uiState.update { it.copy(installReview = null) }
    }

    private fun startInstall(
        body: AgentPluginInstallBody,
        catalogEntry: PluginCatalogEntry?,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(installBusy = true) }
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("install plugin") { source.installPluginResult(body) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    val data = result.data
                    when {
                        data.scanBlocked -> {
                            val verdict = data.scanVerdict
                            val caution = verdict == "caution" && !body.force
                            _uiState.update {
                                it.copy(
                                    installBusy = false,
                                    installReview =
                                        PluginInstallReviewUi(
                                            body = body.copy(force = caution || body.force),
                                            catalogEntry = catalogEntry,
                                            scanFindings = data.scanFindings,
                                            scanVerdict = verdict,
                                            blocking = !caution,
                                        ),
                                    toastMessage = if (caution) null else "Security scan blocked plugin install",
                                )
                            }
                        }

                        data.sourceMoved -> {
                            _uiState.update {
                                it.copy(
                                    installBusy = false,
                                    installReview = null,
                                    toastMessage = "Plugin source changed; review the install again",
                                )
                            }
                        }

                        !data.ok -> {
                            _uiState.update {
                                it.copy(
                                    installBusy = false,
                                    toastMessage = "Failed to install plugin: ${data.error ?: "unknown error"}",
                                )
                            }
                        }

                        else -> {
                            _uiState.update {
                                it.copy(
                                    installUrl = "",
                                    installBusy = false,
                                    installReview = null,
                                    toastMessage = "Plugin installed successfully",
                                )
                            }
                            loadPlugins()
                            loadPluginCatalog()
                        }
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            installBusy = false,
                            toastMessage = "Failed to install plugin: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun updateMemoryProvider(provider: String) {
        _uiState.update { it.copy(memoryProvider = provider) }
    }

    fun updateContextEngine(engine: String) {
        _uiState.update { it.copy(contextEngine = engine) }
    }

    fun savePluginProviders() {
        viewModelScope.launch {
            _uiState.update { it.copy(providerBusy = true) }
            val state = _uiState.value
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("save plugin providers") {
                        source.savePluginProviders(
                            PluginProvidersPutRequest(
                                memoryProvider = if (state.isMemoryBuiltin) "" else state.memoryProvider,
                                contextEngine = state.contextEngine,
                            ),
                        )
                    }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(providerBusy = false, toastMessage = "Plugin providers saved") }
                    loadPlugins()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            providerBusy = false,
                            toastMessage = "Failed to save providers: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun rescanPlugins() {
        viewModelScope.launch {
            _uiState.update { it.copy(rescanBusy = true) }
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("rescan plugins") { source.rescanPlugins() }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(rescanBusy = false, toastMessage = "Plugins rescanned") }
                    loadPlugins()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            rescanBusy = false,
                            toastMessage = "Failed to rescan: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun togglePlugin(plugin: PluginInfo) {
        val originalEnabled = plugin.enabled
        val targetEnabled = !originalEnabled

        // Optimistically update
        _uiState.update { state ->
            state.copy(
                plugins =
                    state.plugins.map {
                        if (it.name == plugin.name) {
                            it.copy(runtimeStatus = if (targetEnabled) "enabled" else "disabled")
                        } else {
                            it
                        }
                    },
            )
        }

        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    if (targetEnabled) {
                        safeApiCall("enable plugin") { source.enablePlugin(plugin.name) }
                    } else {
                        safeApiCall("disable plugin") { source.disablePlugin(plugin.name) }
                    }
                }
            if (result is NetworkResult.Failure) {
                revertPluginToggle(plugin.name, originalEnabled, "Failed to toggle plugin: ${result.error.message}")
            }
        }
    }

    fun activatePlugin(plugin: PluginInfo) {
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("enable plugin") { source.enablePlugin(plugin.name) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(toastMessage = "Plugin enabled successfully") }
                    loadPlugins()
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Failed to enable plugin: ${result.error.message}") }
                }
            }
        }
    }

    /** Show confirmation dialog for removing a plugin */
    fun requestRemovePlugin(name: String) {
        _uiState.update { it.copy(removeConfirmPlugin = name) }
    }

    /** Cancel the remove confirmation dialog */
    fun cancelRemovePlugin() {
        _uiState.update { it.copy(removeConfirmPlugin = null) }
    }

    fun confirmRemovePlugin() {
        val name = _uiState.value.removeConfirmPlugin ?: return
        _uiState.update { it.copy(removeConfirmPlugin = null) }
        viewModelScope.launch {
            setRowBusy(name)
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("uninstall plugin") { source.uninstallPlugin(name) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(toastMessage = "Plugin uninstalled successfully") }
                    clearRowBusy(name)
                    loadPlugins()
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Failed to uninstall plugin: ${result.error.message}") }
                    clearRowBusy(name)
                }
            }
        }
    }

    fun updatePlugin(name: String) {
        startUpdate(name, acceptCapabilities = false, force = false)
    }

    private fun startUpdate(
        name: String,
        acceptCapabilities: Boolean,
        force: Boolean,
    ) {
        viewModelScope.launch {
            setRowBusy(name)
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("update plugin") { source.updatePluginResult(name, acceptCapabilities, force) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    val data: PluginUpdateResult? = result.data
                    when {
                        data?.consentRequired == true && !acceptCapabilities -> {
                            clearRowBusy(name)
                            _uiState.update {
                                it.copy(
                                    updateConsent =
                                        PluginUpdateConsentUi(
                                            name = name,
                                            sha = data.sha,
                                            deltaLines = data.deltaLines,
                                        ),
                                )
                            }
                        }

                        data?.scanBlocked == true -> {
                            val verdict = data.scanVerdict
                            val caution = verdict == "caution" && !force
                            clearRowBusy(name)
                            _uiState.update {
                                it.copy(
                                    updateScan =
                                        PluginUpdateScanUi(
                                            name = name,
                                            verdict = verdict,
                                            findings = data.scanFindings,
                                            acceptCapabilities = acceptCapabilities,
                                        ),
                                    toastMessage = if (caution) null else "Security scan blocked plugin update",
                                )
                            }
                        }

                        data?.ok == false -> {
                            _uiState.update {
                                it.copy(toastMessage = "Failed to update plugin: ${data.error ?: "unknown error"}")
                            }
                            clearRowBusy(name)
                        }

                        else -> {
                            _uiState.update { it.copy(toastMessage = "Plugin updated successfully") }
                            clearRowBusy(name)
                            loadPlugins()
                            loadPluginCatalog()
                        }
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Failed to update plugin: ${result.error.message}") }
                    clearRowBusy(name)
                }
            }
        }
    }

    fun confirmUpdateConsent() {
        val consent = _uiState.value.updateConsent ?: return
        _uiState.update { it.copy(updateConsent = null) }
        startUpdate(consent.name, acceptCapabilities = true, force = false)
    }

    fun cancelUpdateConsent() {
        _uiState.update { it.copy(updateConsent = null) }
    }

    fun confirmUpdateScan() {
        val scan = _uiState.value.updateScan ?: return
        _uiState.update { it.copy(updateScan = null) }
        if (scan.verdict != "caution") return
        startUpdate(scan.name, acceptCapabilities = scan.acceptCapabilities, force = true)
    }

    fun cancelUpdateScan() {
        _uiState.update { it.copy(updateScan = null) }
    }

    fun loadPluginCatalog() {
        viewModelScope.launch {
            _uiState.update { it.copy(catalogBusy = true) }
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("load plugin catalog") { source.getPluginCatalog() }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            catalogBusy = false,
                            catalog = result.data.entries,
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            catalogBusy = false,
                            toastMessage = "Failed to load plugin catalog: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun loadPluginAutoUpdate() {
        viewModelScope.launch {
            _uiState.update { it.copy(autoUpdateBusy = true) }
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("load plugin auto-update") { source.getPluginAutoUpdate() }
                }
            when (result) {
                is NetworkResult.Success ->
                    _uiState.update { it.copy(autoUpdateBusy = false, autoUpdate = result.data) }

                is NetworkResult.Failure ->
                    _uiState.update {
                        it.copy(
                            autoUpdateBusy = false,
                            toastMessage = "Failed to load plugin auto-update: ${result.error.message}",
                        )
                    }
            }
        }
    }

    fun setPluginAutoUpdate(enabled: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(autoUpdateBusy = true) }
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("set plugin auto-update") { source.setPluginAutoUpdate(enabled) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            autoUpdateBusy = false,
                            autoUpdate = result.data,
                            toastMessage = if (enabled) "Plugin auto-update enabled" else "Plugin auto-update disabled",
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            autoUpdateBusy = false,
                            toastMessage = "Failed to change plugin auto-update: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun updateAllPlugins() {
        viewModelScope.launch {
            _uiState.update { it.copy(updateAllBusy = true) }
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("update all plugins") { source.updateAllPlugins() }
                }
            when (result) {
                is NetworkResult.Success -> {
                    val updated = result.data.results.count { it.status == "updated" }
                    val skipped = result.data.skipped.size
                    _uiState.update {
                        it.copy(
                            updateAllBusy = false,
                            toastMessage = "Plugin updates: $updated updated, $skipped skipped",
                        )
                    }
                    loadPlugins()
                    loadPluginCatalog()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            updateAllBusy = false,
                            toastMessage = "Failed to update plugins: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun togglePluginVisibility(plugin: PluginInfo) {
        viewModelScope.launch {
            setRowBusy(plugin.name)
            val targetHidden = !plugin.userHidden
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("set plugin visibility") {
                        source.setPluginVisibility(
                            plugin.name,
                            mapOf("hidden" to targetHidden),
                        )
                    }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(toastMessage = "Plugin visibility updated") }
                    clearRowBusy(plugin.name)
                    loadPlugins()
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Failed to update visibility: ${result.error.message}") }
                    clearRowBusy(plugin.name)
                }
            }
        }
    }

    private fun revertPluginToggle(
        name: String,
        originalEnabled: Boolean,
        errorMsg: String,
    ) {
        _uiState.update { state ->
            state.copy(
                plugins =
                    state.plugins.map {
                        if (it.name == name) {
                            it.copy(runtimeStatus = if (originalEnabled) "enabled" else "disabled")
                        } else {
                            it
                        }
                    },
                toastMessage = errorMsg,
            )
        }
    }

    private fun setRowBusy(name: String) {
        _uiState.update { it.copy(rowBusy = name) }
    }

    private fun clearRowBusy(name: String) {
        _uiState.update { if (it.rowBusy == name) it.copy(rowBusy = null) else it }
    }

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
