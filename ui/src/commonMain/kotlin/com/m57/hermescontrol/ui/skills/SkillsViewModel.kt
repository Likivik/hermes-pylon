package com.m57.hermescontrol.ui.skills

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.m57.hermescontrol.data.model.HubSkill
import com.m57.hermescontrol.data.model.SaveSkillContentRequest
import com.m57.hermescontrol.data.model.Skill
import com.m57.hermescontrol.data.model.SkillHubInstallRequest
import com.m57.hermescontrol.data.model.SkillHubUninstallRequest
import com.m57.hermescontrol.data.model.ToggleSkillRequest
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.DefaultSkills
import com.m57.hermescontrol.data.remote.source.Skills
import com.m57.hermescontrol.data.ws.rpc.WsContracts
import com.m57.hermescontrol.data.ws.rpc.generated.SkillsReloadParams
import com.m57.hermescontrol.data.ws.rpc.generated.SkillsReloadResult
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.skills_status_all
import com.m57.hermescontrol.generated.resources.skills_status_disabled
import com.m57.hermescontrol.generated.resources.skills_status_enabled
import com.m57.hermescontrol.ui.chat.DefaultChatTransport
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import com.m57.hermescontrol.ui.common.safeLaunchLoad
import com.m57.hermescontrol.util.HermesLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import com.m57.hermescontrol.util.ioDispatcher as ioDispatcher

enum class SkillsViewMode {
    INSTALLED,
    HUB,
}

enum class SkillFilter(
    val labelRes: StringResource,
) {
    ALL_STATUSES(Res.string.skills_status_all),
    ENABLED(Res.string.skills_status_enabled),
    DISABLED(Res.string.skills_status_disabled),
}

enum class CategoryFilter {
    ALL,
}

data class SkillsUiState(
    val isLoading: Boolean = false,
    val skills: List<Skill> = emptyList(),
    val errorMessage: UiFailure? = null,
    val toastMessage: String? = null,
    val isLoadingContent: Boolean = false,
    val editingSkillName: String? = null,
    val skillContent: String? = null,
    val isSavingContent: Boolean = false,
    val saveContentSuccess: Boolean = false,
    // View mode
    val viewMode: SkillsViewMode = SkillsViewMode.INSTALLED,
    // Hub search
    val hubQuery: String = "",
    val hubResults: List<HubSkill> = emptyList(),
    val isHubSearching: Boolean = false,
    val hubSearchError: UiFailure? = null,
    // Hub detail preview (full description/content via preview endpoint)
    val hubPreviewIdentifier: String? = null,
    val hubPreviewContent: String? = null,
    val isHubPreviewing: Boolean = false,
    val hubPreviewError: String? = null,
    // Hub install
    val isInstalling: Boolean = false,
    val installingSkillName: String? = null,
    val isUninstalling: Boolean = false,
    val uninstallingSkillName: String? = null,
    // Preview
    val previewSkillName: String? = null,
    val previewSkillContent: String? = null,
    val isLoadingPreview: Boolean = false,
    // Source filter for installed tab
    val sourceFilter: String? = null,
    /** True while a `skills.reload` RPC is in flight (single-flight). */
    val isReloading: Boolean = false,
)

/**
 * Explicit factory for compose `viewModel()`.
 *
 * The default factory resolves constructors reflectively (Android `ViewModelProvider.AndroidViewModelFactory`),
 * and the common fallback throws `UnsupportedOperationException: Factory.create(String, CreationExtras) is not
 * implemented` on wasm/desktop — which kills the Skills screen the moment it is opened there.
 */
val SkillsViewModelFactory: ViewModelProvider.Factory =
    viewModelFactory {
        initializer { SkillsViewModel() }
    }

class SkillsViewModel(
    private val ioDispatcher: CoroutineDispatcher = com.m57.hermescontrol.concurrent.ioDispatcher,
    private val source: Skills = DefaultSkills(GatewayConnection.hermesApi),
    /** Sends the typed `skills.reload` RPC. Tests replace it with a fake result or failure. */
    private val reloadSkillsRpc: suspend () -> SkillsReloadResult = {
        val raw =
            DefaultChatTransport.edge
                .request(WsContracts.skillsReload, SkillsReloadParams()).await()
        WsContracts.skillsReload.decodeResult(raw)
            ?: error("The gateway returned no skills.reload result.")
    },
) : ViewModel(),
    ToastHost {
    private val _uiState = MutableStateFlow(SkillsUiState())
    val uiState: StateFlow<SkillsUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var reloadJob: Job? = null

    /**
     * Toolbar Reload: one `skills.reload` RPC, then exactly one HTTP list refresh.
     *
     * Concurrent taps are single-flight; a refusal leaves the loaded list untouched.
     */
    fun reloadSkills() {
        if (reloadJob?.isActive == true || _uiState.value.isReloading) return
        _uiState.update { it.copy(isReloading = true) }
        reloadJob =
            viewModelScope.launch {
                try {
                    val result = withContext(ioDispatcher) { reloadSkillsRpc() }
                    val added = result.result.added.orEmpty().size
                    val removed = result.result.removed.orEmpty().size
                    _uiState.update {
                        it.copy(
                            isReloading = false,
                            toastMessage = "Reloaded: $added added, $removed removed",
                        )
                    }
                    loadSkills()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    HermesLog.w("Skills", "reload failed: ${e.message}")
                    _uiState.update {
                        it.copy(
                            isReloading = false,
                            toastMessage =
                                "Reload failed: ${e.message?.takeIf { msg -> msg.isNotBlank() } ?: "unknown error"}",
                        )
                    }
                }
            }
    }

    fun loadSkills() {
        loadJob =
            safeLaunchLoad(
                currentJob = loadJob,
                ioDispatcher = ioDispatcher,
                apiCall = { safeApiCall(operation = "load skills") { source.getSkills() } },
                onStart = { _uiState.update { it.copy(isLoading = true, errorMessage = null) } },
                onSuccess = { data ->
                    _uiState.update { it.copy(isLoading = false, skills = data.orEmpty()) }
                },
                onError = { result ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = UiFailure.fromNetwork(result, "Failed to load skills"),
                        )
                    }
                },
            )
    }

    fun setViewMode(mode: SkillsViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
        if (mode == SkillsViewMode.INSTALLED && _uiState.value.skills.isEmpty()) {
            loadSkills()
        }
    }

    fun setSourceFilter(source: String?) {
        _uiState.update { it.copy(sourceFilter = source) }
    }

    fun setHubQuery(query: String) {
        _uiState.update { it.copy(hubQuery = query) }
    }

    // ── Hub search ──────────────────────────────────────────────────────────

    fun searchHub(query: String) {
        _uiState.update { it.copy(hubQuery = query, hubSearchError = null) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(hubResults = emptyList(), isHubSearching = false) }
            return
        }
        searchJob =
            safeLaunchLoad(
                currentJob = searchJob,
                ioDispatcher = ioDispatcher,
                apiCall = {
                    safeApiCall(operation = "search hub skills") { source.searchSkillsHub(q = query) }
                },
                onStart = { _uiState.update { it.copy(isHubSearching = true) } },
                onSuccess = { data ->
                    _uiState.update { it.copy(isHubSearching = false, hubResults = data.results.orEmpty()) }
                },
                onError = { result ->
                    _uiState.update {
                        it.copy(
                            isHubSearching = false,
                            hubSearchError = UiFailure.fromNetwork(result, "Search failed"),
                        )
                    }
                },
            )
    }

    fun clearHubSearch() {
        _uiState.update {
            it.copy(
                hubQuery = "",
                hubResults = emptyList(),
                hubSearchError = null,
            )
        }
    }

    // ── Hub detail preview ──────────────────────────────────────────────────

    /**
     * Fetches the full skill content via the preview endpoint so the detail
     * dialog can show the complete description (search results only carry a
     * truncated snippet).
     */
    fun previewHubSkill(identifier: String) {
        if (identifier.isBlank()) return
        _uiState.update {
            it.copy(
                hubPreviewIdentifier = identifier,
                isHubPreviewing = true,
                hubPreviewError = null,
                hubPreviewContent = null,
            )
        }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "preview hub skill") { source.previewHubSkill(identifier = identifier) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isHubPreviewing = false,
                            hubPreviewContent = result.data.content,
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isHubPreviewing = false,
                            hubPreviewError = result.error.message,
                        )
                    }
                }
            }
        }
    }

    // ── Hub install ─────────────────────────────────────────────────────────

    fun installSkill(identifier: String) {
        _uiState.update {
            it.copy(
                isInstalling = true,
                installingSkillName = identifier,
            )
        }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(
                        operation = "install hub skill",
                    ) { source.installHubSkill(SkillHubInstallRequest(identifier = identifier)) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isInstalling = false,
                            installingSkillName = null,
                            toastMessage = "Installed: $identifier",
                        )
                    }
                    // Refresh installed skills
                    loadSkills()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isInstalling = false,
                            installingSkillName = null,
                            toastMessage = "Failed to install $identifier: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun uninstallSkill(name: String) {
        _uiState.update {
            it.copy(
                isUninstalling = true,
                uninstallingSkillName = name,
            )
        }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(
                        operation = "uninstall hub skill",
                    ) { source.uninstallHubSkill(SkillHubUninstallRequest(name = name)) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isUninstalling = false,
                            uninstallingSkillName = null,
                            toastMessage = "Uninstalled: $name",
                        )
                    }
                    loadSkills()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isUninstalling = false,
                            uninstallingSkillName = null,
                            toastMessage = "Failed to uninstall $name: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun clearPreview() {
        _uiState.update {
            it.copy(
                previewSkillName = null,
                previewSkillContent = null,
                isLoadingPreview = false,
            )
        }
    }

    // ── Existing functionality ──────────────────────────────────────────────

    fun toggleSkill(skill: Skill) {
        val originalEnabled = skill.enabled
        val targetEnabled = !originalEnabled

        _uiState.update { state ->
            state.copy(
                skills =
                    state.skills.map {
                        if (it.name == skill.name) it.copy(enabled = targetEnabled) else it
                    },
            )
        }

        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(
                        operation = "toggle skill",
                    ) { source.toggleSkill(ToggleSkillRequest(skill.name, targetEnabled)) }
                }
            if (result is NetworkResult.Failure) {
                revertSkillToggle(
                    skill.name,
                    originalEnabled,
                    "Failed to toggle skill: ${result.error.message}",
                )
            }
        }
    }

    private fun revertSkillToggle(
        name: String,
        originalEnabled: Boolean,
        errorMsg: String,
    ) {
        _uiState.update { state ->
            state.copy(
                skills =
                    state.skills.map {
                        if (it.name == name) it.copy(enabled = originalEnabled) else it
                    },
                toastMessage = errorMsg,
            )
        }
    }

    fun loadSkillContent(skillName: String) {
        _uiState.update {
            it.copy(
                isLoadingContent = true,
                editingSkillName = skillName,
                skillContent = null,
                saveContentSuccess = false,
            )
        }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "load skill content") { source.getSkillContent(skillName) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoadingContent = false,
                            skillContent = result.data.content.orEmpty(),
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isLoadingContent = false,
                            editingSkillName = null,
                            toastMessage = "Failed to load skill content: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun saveSkillContent(
        skillName: String,
        content: String,
    ) {
        _uiState.update { it.copy(isSavingContent = true, saveContentSuccess = false) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "save skill content") {
                        source.saveSkillContent(
                            SaveSkillContentRequest(
                                name = skillName,
                                content = content,
                            ),
                        )
                    }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSavingContent = false,
                            saveContentSuccess = true,
                            skillContent = content,
                            toastMessage = "Skill saved successfully",
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isSavingContent = false,
                            toastMessage = "Failed to save skill content: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun updateSkillsFromHub() {
        viewModelScope.launch {
            _uiState.update { it.copy(toastMessage = "Updating skills from hub…") }
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "update skills") { source.updateSkillsFromHub() }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(toastMessage = "Skills updated") }
                    loadSkills()
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Update failed: ${result.error.message}") }
                }
            }
        }
    }

    fun clearEditor() {
        _uiState.update {
            it.copy(
                editingSkillName = null,
                skillContent = null,
                isLoadingContent = false,
                isSavingContent = false,
                saveContentSuccess = false,
            )
        }
    }

    fun clearSaveSuccess() {
        _uiState.update { it.copy(saveContentSuccess = false) }
    }

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
