package com.m57.hermescontrol.ui.profiles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.data.model.CreateProfileRequest
import com.m57.hermescontrol.data.model.HubSkill
import com.m57.hermescontrol.data.model.ModelProvider
import com.m57.hermescontrol.data.model.ProfileInfo
import com.m57.hermescontrol.data.model.SetActiveProfileRequest
import com.m57.hermescontrol.data.model.Skill
import com.m57.hermescontrol.data.model.UpdateProfileDescriptionRequest
import com.m57.hermescontrol.data.model.UpdateProfileModelRequest
import com.m57.hermescontrol.data.model.UpdateProfileSoulRequest
import com.m57.hermescontrol.data.model.parseProfileAsset
import com.m57.hermescontrol.data.remote.ApiProvider
import com.m57.hermescontrol.data.remote.DefaultApiProvider
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.DefaultProfiles
import com.m57.hermescontrol.data.remote.source.Profiles
import com.m57.hermescontrol.data.ws.HermesWsClient
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import com.m57.hermescontrol.util.HermesLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.m57.hermescontrol.util.ioDispatcher as ioDispatcher

data class ProfilesUiState(
    val isLoading: Boolean = false,
    val profiles: List<ProfileInfo> = emptyList(),
    val activeProfileName: String? = null,
    /** What the gateway process actually serves (`current`); may lag the selection. */
    val activatedProfileName: String? = null,
    /** Set while the selection has not been activated by the gateway. */
    val pendingProfileName: String? = null,
    val selectedSoulContent: String? = null,
    val isLoadingSoul: Boolean = false,
    val error: UiFailure? = null,
    val toastMessage: String? = null,
    // Profile Builder states
    val modelProviders: List<ModelProvider> = emptyList(),
    val isLoadingBuilderData: Boolean = false,
    val availableSkills: List<Skill> = emptyList(),
    val hubSearchResults: List<HubSkill> = emptyList(),
    val isSearchingHub: Boolean = false,
    /** `profiles.get_asset` answers by profile name: a data URL, or null when there is no photo. */
    val avatars: Map<String, String?> = emptyMap(),
    /** Bot Mode's roster-display flag: hidden profiles sit behind the eye button. */
    val showHidden: Boolean = false,
) {
    /**
     * What the list actually shows. A hidden profile disappears unless the eye is on, with one
     * exception: the active profile always stays — it is serving traffic right now, and a config
     * screen that hides what is running is lying. Hermes' own roster hides it; this does not.
     */
    val visibleProfiles: List<ProfileInfo>
        get() =
            profiles.filter { showHidden || !it.isHidden || it.name == activeProfileName }

    val hasHiddenProfiles: Boolean
        get() = profiles.any { it.isHidden }
}

class ProfilesViewModel(
    private val ioDispatcher: CoroutineDispatcher = AppEnvironment.current.io,
    private val api: ApiProvider = DefaultApiProvider,
    private val source: Profiles = DefaultProfiles(api.api()),
    /** Sends one RPC over the shared socket; tests hand in a deferred. */
    private val rpc: (String, Map<String, Any>) -> CompletableDeferred<Any?> = { method, params ->
        HermesWsClient.request(method, params)
    },
) :
    ViewModel(),
        ToastHost {
    private val _uiState = MutableStateFlow(ProfilesUiState())
    val uiState: StateFlow<ProfilesUiState> = _uiState.asStateFlow()

    fun loadProfiles() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            try {
                coroutineScope {
                    val profilesDeferred = async(ioDispatcher) { safeApiCall("load profiles") { source.getProfiles() } }
                    val activeDeferred =
                        async(ioDispatcher) { safeApiCall("load active profile") { source.getActiveProfile() } }

                    val profilesResult = profilesDeferred.await()
                    val activeResult = activeDeferred.await()

                    if (profilesResult is NetworkResult.Success && activeResult is NetworkResult.Success) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                profiles = profilesResult.data.profiles.orEmpty(),
                                activeProfileName = activeResult.data.active,
                                activatedProfileName = activeResult.data.current,
                            )
                        }
                        // First sight of the gateway: adopt the serving profile as the
                        // selection, so requests are scoped before the user picks anything.
                        if (GatewayConnection.selectedProfileId == null) {
                            GatewayConnection.setSelectedProfile(
                                activeResult.data.current ?: activeResult.data.active,
                            )
                        }
                        loadAvatars(profilesResult.data.profiles.orEmpty().map { it.name })
                    } else {
                        val failure =
                            (profilesResult as? NetworkResult.Failure)
                                ?: (activeResult as? NetworkResult.Failure)
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                error =
                                    failure?.let {
                                        UiFailure.fromNetwork(it, "Failed to load profiles/active")
                                    },
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error =
                            UiFailure.unexpected(
                                component = "ui",
                                operation = "load profiles",
                                error = e,
                                message = "Failed to load profiles",
                            ),
                    )
                }
            }
        }
    }

    /** Flip the eye that reveals hidden profiles. A view preference: nothing is persisted. */
    fun toggleShowHidden() = _uiState.update { it.copy(showHidden = !it.showHidden) }

    /**
     * One `profiles.get_asset` call per profile that has not been asked yet, then cached for the
     * view model's life. A failure or `found:false` is cached as null — an absent photo is an
     * answer, not a reason to ask again on every recomposition.
     */
    private fun loadAvatars(names: List<String>) {
        val pending = names.filter { it !in _uiState.value.avatars }
        if (pending.isEmpty()) return
        viewModelScope.launch(ioDispatcher) {
            val fetched =
                pending.associateWith { name ->
                    runCatching {
                        parseProfileAsset(
                            rpc("profiles.get_asset", mapOf("name" to name, "asset" to "avatar")).await(),
                        )
                    }.onFailure {
                        HermesLog.d("ProfilesViewModel", "avatar for $name unavailable: ${it::class.simpleName}")
                    }.getOrNull()
                }
            _uiState.update { it.copy(avatars = it.avatars + fetched) }
        }
    }

    /**
     * Select a profile and scope the app to it.
     *
     * Success means the *app* now reads that profile's data — the client is rebuilt with
     * `profile=<name>`, so every request follows. It does **not** mean the gateway process
     * switched: `POST /api/profiles/active` only writes a preference, and `current` does not
     * follow it (measured; see #208). When the two differ the UI says so instead of claiming
     * a switch that did not happen.
     */
    fun selectActiveProfile(name: String) {
        val previous = _uiState.value.activeProfileName
        ProfileScope.repository.select(name)
        _uiState.update { it.copy(activeProfileName = name, pendingProfileName = name) }

        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("set active profile") { source.setActiveProfile(SetActiveProfileRequest(name)) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    val pair =
                        withContext(ioDispatcher) {
                            safeApiCall("load active profile") { source.getActiveProfile() }
                        }
                    val activated = (pair as? NetworkResult.Success)?.data?.current
                    val outcome = profileSwitchOutcome(name, activated)
                    _uiState.update {
                        it.copy(
                            activatedProfileName = activated,
                            pendingProfileName = (outcome as? ProfileSwitch.Pending)?.selected,
                            toastMessage =
                                when (outcome) {
                                    is ProfileSwitch.Activated -> "Switched to profile $name"
                                    is ProfileSwitch.Pending ->
                                        "Browsing $name — the gateway still serves ${outcome.serving ?: "another profile"}"
                                },
                        )
                    }
                    loadProfiles()
                }

                is NetworkResult.Failure -> {
                    // The request never landed: put the app back where the user was.
                    GatewayConnection.setSelectedProfile(previous)
                    _uiState.update {
                        it.copy(
                            activeProfileName = previous,
                            pendingProfileName = null,
                            toastMessage = "Failed to switch profile: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun loadSoul(profileName: String) {
        _uiState.update { it.copy(isLoadingSoul = true, selectedSoulContent = null) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("load profile soul") { source.getProfileSoul(profileName) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoadingSoul = false,
                            selectedSoulContent = result.data.content,
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isLoadingSoul = false,
                            toastMessage = "Failed to load soul: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun saveSoul(
        profileName: String,
        content: String,
    ) {
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("save profile soul") {
                        source.updateProfileSoul(
                            profileName,
                            UpdateProfileSoulRequest(content),
                        )
                    }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            selectedSoulContent = null,
                            toastMessage = "Soul updated successfully",
                        )
                    }
                    loadProfiles()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = "Failed to save soul: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun updateModel(
        profileName: String,
        provider: String,
        model: String,
    ) {
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("update profile model") {
                        source.updateProfileModel(
                            profileName,
                            UpdateProfileModelRequest(provider, model),
                        )
                    }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(toastMessage = "Model settings updated") }
                    loadProfiles()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = "Failed to update model settings: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun closeSoulDialog() {
        _uiState.update { it.copy(selectedSoulContent = null) }
    }

    fun cloneProfile(
        sourceProfileName: String,
        newProfileName: String,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("clone profile") {
                        source.createProfile(
                            CreateProfileRequest(
                                name = newProfileName,
                                clone_from = sourceProfileName,
                            ),
                        )
                    }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = "Profile '$sourceProfileName' cloned successfully to '$newProfileName'",
                        )
                    }
                    loadProfiles()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            toastMessage = "Failed to clone profile '$sourceProfileName': ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun updateProfileDescription(
        profileName: String,
        description: String,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("update profile description") {
                        source.updateProfileDescription(
                            profileName,
                            UpdateProfileDescriptionRequest(description),
                        )
                    }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = "Profile '$profileName' description updated",
                        )
                    }
                    loadProfiles()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            toastMessage = "Failed to update description for '$profileName': ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun loadBuilderData() {
        _uiState.update { it.copy(isLoadingBuilderData = true, error = null) }
        viewModelScope.launch {
            try {
                coroutineScope {
                    val modelsDeferred =
                        async(ioDispatcher) { safeApiCall("load model options") { source.getModelOptions() } }
                    val skillsDeferred = async(ioDispatcher) { safeApiCall("load skills") { source.getSkills() } }

                    val modelsResult = modelsDeferred.await()
                    val skillsResult = skillsDeferred.await()

                    if (modelsResult is NetworkResult.Success && skillsResult is NetworkResult.Success) {
                        _uiState.update {
                            it.copy(
                                isLoadingBuilderData = false,
                                modelProviders = modelsResult.data.providers,
                                availableSkills = skillsResult.data,
                            )
                        }
                    } else {
                        val failure =
                            (modelsResult as? NetworkResult.Failure)
                                ?: (skillsResult as? NetworkResult.Failure)
                        _uiState.update {
                            it.copy(
                                isLoadingBuilderData = false,
                                error =
                                    failure?.let {
                                        UiFailure.fromNetwork(it, "Failed to load builder data")
                                    },
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _uiState.update {
                    it.copy(
                        isLoadingBuilderData = false,
                        error =
                            UiFailure.unexpected(
                                component = "ui",
                                operation = "load builder data",
                                error = e,
                                message = "Failed to load builder data",
                            ),
                    )
                }
            }
        }
    }

    fun searchHub(query: String) {
        if (query.isBlank()) return
        _uiState.update { it.copy(isSearchingHub = true) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("search skills hub") { source.searchSkillsHub(query) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSearchingHub = false,
                            hubSearchResults = result.data.results.orEmpty(),
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isSearchingHub = false,
                            toastMessage = "Failed to search skills hub: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun createProfile(
        request: CreateProfileRequest,
        onSuccess: () -> Unit,
    ) {
        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall("create profile") { source.createProfile(request) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = "Profile ${request.name} created successfully",
                        )
                    }
                    loadProfiles()
                    onSuccess()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            toastMessage = "Failed to create profile: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }
}
