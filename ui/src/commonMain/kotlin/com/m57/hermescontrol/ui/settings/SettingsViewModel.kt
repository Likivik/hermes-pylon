// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.data.config.ChatItemVisibility
import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.data.config.ComposerSendMode
import com.m57.hermescontrol.data.config.GatewayInstance
import com.m57.hermescontrol.data.config.resolveBaseUrl
import com.m57.hermescontrol.data.local.AuthDefaults
import com.m57.hermescontrol.data.local.AuthSessionState
import com.m57.hermescontrol.data.local.AuthStore
import com.m57.hermescontrol.data.local.authStore
import com.m57.hermescontrol.data.local.missingRequiredToken
import com.m57.hermescontrol.data.remote.CleartextPolicy
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.ServerEndpoint
import com.m57.hermescontrol.data.remote.parseForBuild
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.DefaultSettings
import com.m57.hermescontrol.data.remote.source.Settings
import com.m57.hermescontrol.data.theme.ThemePreference
import com.m57.hermescontrol.data.theme.ThemePreset
import com.m57.hermescontrol.data.ws.HermesWsClient
import com.m57.hermescontrol.theme.UiFont
import com.m57.hermescontrol.ui.authlogin.SignOutReason
import com.m57.hermescontrol.ui.authlogin.handleSignOut
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.m57.hermescontrol.util.ioDispatcher as ioDispatcher

data class SettingsUiState(
    val baseUrl: String = ServerEndpoint.DEFAULT_BASE_URL,
    val transportWarning: String? = null,
    val host: String = "127.0.0.1",
    val port: String = "9119",
    val token: String = "",
    val autoReconnect: Boolean = true,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val useDynamicColors: Boolean = false,
    val themePreset: ThemePreset = ThemePreset.DEFAULT,
    val uiFont: UiFont = UiFont.ROBOTO,
    val isTesting: Boolean = false,
    val testResult: String? = null,
    val chatPrefs: ChatPrefs = ChatPrefs(),
    val profiles: List<GatewayInstance> = emptyList(),
    val selectedGatewayId: String? = null,
    val renameProfileName: String = "",
    val appLanguage: String = "system",
    // Profile add/edit dialog
    val showProfileDialog: Boolean = false,
    val editingProfileId: String? = null,
    val dialogProfileName: String = "",
    val dialogProfileBaseUrl: String = ServerEndpoint.DEFAULT_BASE_URL,
    val dialogProfileTransportWarning: String? = null,
    val dialogProfileError: String? = null,
    val dialogProfileToken: String = "",
    // Delete confirmation
    val showDeleteConfirm: Boolean = false,
    val profileToDeleteId: String? = null,
    val profileToDeleteName: String = "",
    val navigateToLogin: Boolean = false,
)

class SettingsViewModel(
    private val ioDispatcher: CoroutineDispatcher = AppEnvironment.current.io,
    private val disconnectWebSocket: () -> Unit = {
        HermesWsClient.disconnect(clearPendingMessages = true)
    },
    private val connectWebSocket: () -> Unit = {
        HermesWsClient.connect()
    },
    private val source: Settings = DefaultSettings(GatewayConnection.hermesApi),
    /** Reconnects after an endpoint change. Production rebuilds the shared connection; tests record the call. */
    private val rebuildConnection: () -> Unit = { GatewayConnection.rebuild() },
    /** Where prefs live. Production is the singleton; tests pass an in-memory store. */
    private val store: AuthStore = authStore,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(ioDispatcher) {
            loadSettings()
        }
    }

    private suspend fun loadSettings() {
        val selectedId = store.getSelectedProfileId()
        val endpoint = store.endpoint()
        val host = endpoint.baseUrl.host
        val port = endpoint.baseUrl.port.toString()
        val token = store.getToken() ?: ""
        val autoReconnect = store.isAutoReconnect()
        val themePreference = store.getThemePreference()
        val useDynamicColors = store.isUseDynamicColors()
        val themePreset = store.getThemePreset()
        val uiFont = store.getUiFont()
        val chatPrefs = currentChatPrefs()
        val profiles = store.getGatewayInstances()
        val appLanguage = store.getAppLanguage()
        val renameProfileName =
            profiles.firstOrNull { p -> p.id == selectedId }?.name ?: ""
        _uiState.update {
            it.copy(
                baseUrl = endpoint.baseUrl.toString(),
                transportWarning = endpoint.securityWarning,
                host = host,
                port = port,
                token = token,
                autoReconnect = autoReconnect,
                themePreference = themePreference,
                useDynamicColors = useDynamicColors,
                themePreset = themePreset,
                uiFont = uiFont,
                chatPrefs = chatPrefs,
                profiles = profiles,
                selectedGatewayId = selectedId,
                renameProfileName = renameProfileName,
                appLanguage = appLanguage,
            )
        }
    }

    fun selectGateway(profileId: String?) {
        val profileChanged = profileId != store.getSelectedProfileId()
        if (profileChanged) {
            disconnectWebSocket()
        }
        store.setSelectedProfileId(profileId)
        viewModelScope.launch(ioDispatcher) { loadSettings() }
        rebuildConnection()
        if (profileChanged) {
            connectWebSocket()
        }
    }

    fun deleteProfile(profileId: String) {
        val wasSelected = store.getSelectedProfileId() == profileId
        if (wasSelected) {
            disconnectWebSocket()
        }
        val updatedProfiles = store.getGatewayInstances().filter { it.id != profileId }
        store.saveGatewayInstances(updatedProfiles)
        store.setProfileToken(profileId, null)
        // Never leave selection null (issue #478): if the deleted profile was selected,
        // fall back to the default profile instead of clearing selection.
        if (wasSelected) {
            if (updatedProfiles.none { it.id == AuthDefaults.PROFILE_ID }) {
                store.ensureDefaultProfile()
            }
            store.setSelectedProfileId(AuthDefaults.PROFILE_ID)
        }
        viewModelScope.launch(ioDispatcher) { loadSettings() }
        rebuildConnection()
        if (wasSelected) {
            connectWebSocket()
        }
    }

    // ── Profile add/edit dialog ──────────────────────────────────────────

    fun openAddProfile() {
        _uiState.update {
            it.copy(
                showProfileDialog = true,
                editingProfileId = null,
                dialogProfileName = "",
                dialogProfileBaseUrl = ServerEndpoint.DEFAULT_BASE_URL,
                dialogProfileTransportWarning = null,
                dialogProfileError = null,
                dialogProfileToken = "",
            )
        }
    }

    fun openEditProfile(profileId: String) {
        val profile = store.getGatewayInstances().firstOrNull { it.id == profileId } ?: return
        val token = store.getProfileToken(profileId) ?: ""
        _uiState.update {
            it.copy(
                showProfileDialog = true,
                editingProfileId = profileId,
                dialogProfileName = profile.name,
                dialogProfileBaseUrl = profile.resolveBaseUrl(store.getBaseUrl()),
                dialogProfileTransportWarning =
                    ServerEndpoint.parse(
                        profile.resolveBaseUrl(store.getBaseUrl()),
                        CleartextPolicy.ALLOW_WITH_WARNING,
                    ).securityWarning,
                dialogProfileError = null,
                dialogProfileToken = token,
            )
        }
    }

    fun closeProfileDialog() {
        _uiState.update {
            it.copy(showProfileDialog = false, editingProfileId = null)
        }
    }

    fun onDialogProfileNameChange(value: String) {
        _uiState.update { it.copy(dialogProfileName = value) }
    }

    fun onDialogProfileBaseUrlChange(value: String) {
        val normalized = value.trim()
        val warning =
            // inventory: handled — a URL that does not parse has no warning to show
            runCatching {
                ServerEndpoint.parseForBuild(normalized).securityWarning
            }.getOrNull()
        _uiState.update {
            it.copy(
                dialogProfileBaseUrl = normalized,
                dialogProfileTransportWarning = warning,
                dialogProfileError = null,
            )
        }
    }

    fun onDialogProfileTokenChange(value: String) {
        _uiState.update { it.copy(dialogProfileToken = value.trim()) }
    }

    fun saveProfileFromDialog() {
        val state = _uiState.value
        val name = state.dialogProfileName.trim()
        val endpoint =
            try {
                ServerEndpoint.parseForBuild(state.dialogProfileBaseUrl)
            } catch (e: IllegalArgumentException) {
                _uiState.update { it.copy(dialogProfileError = e.message) }
                return
            }
        val token = state.dialogProfileToken

        if (name.isBlank()) return

        val profiles = store.getGatewayInstances().toMutableList()
        val editingId = state.editingProfileId
        var reconnectWebSocket = false

        if (editingId != null) {
            // Update existing profile
            val index = profiles.indexOfFirst { it.id == editingId }
            if (index == -1) return
            val oldToken = store.getProfileToken(editingId)
            val oldBaseUrl = profiles[index].resolveBaseUrl(store.getBaseUrl())
            val newBaseUrl = endpoint.baseUrl.toString()
            // Null and empty both mean "no token"; every other token change
            // requires rebuilding the active connection before credentials
            // are mutated.
            val tokenChanged = token.orEmpty() != oldToken.orEmpty()
            // Tear down the active socket only when connection-relevant
            // fields change; a cosmetic rename must preserve queued prompts.
            val connectionChanged = tokenChanged || newBaseUrl != oldBaseUrl
            if (editingId == store.getSelectedProfileId() && connectionChanged) {
                disconnectWebSocket()
                reconnectWebSocket = true
            }
            profiles[index] =
                profiles[index].copy(
                    name = name,
                    host = "",
                    port = 0,
                    baseUrl = endpoint.baseUrl.toString(),
                )
            if (tokenChanged) {
                store.saveGatewayInstancesAndToken(profiles, editingId, token)
            } else {
                store.saveGatewayInstances(profiles)
            }
        } else {
            // Add new profile
            val newProfile =
                GatewayInstance(
                    name = name,
                    baseUrl = endpoint.baseUrl.toString(),
                )
            profiles.add(newProfile)
            store.saveGatewayInstances(profiles)
            store.setProfileToken(newProfile.id, "")
            disconnectWebSocket()
            store.setSelectedProfileId(newProfile.id)
            _uiState.update { it.copy(navigateToLogin = true) }
        }

        closeProfileDialog()
        viewModelScope.launch(ioDispatcher) { loadSettings() }
        rebuildConnection()
        if (reconnectWebSocket) {
            connectWebSocket()
        }
    }

    // ── Delete confirmation ──────────────────────────────────────────────

    fun requestDeleteProfile(profileId: String) {
        val profile = store.getGatewayInstances().firstOrNull { it.id == profileId }
        _uiState.update {
            it.copy(
                showDeleteConfirm = true,
                profileToDeleteId = profileId,
                profileToDeleteName = profile?.name ?: "",
            )
        }
    }

    fun confirmDeleteProfile() {
        val profileId = _uiState.value.profileToDeleteId ?: return
        deleteProfile(profileId)
        _uiState.update {
            it.copy(showDeleteConfirm = false, profileToDeleteId = null, profileToDeleteName = "")
        }
    }

    fun cancelDeleteProfile() {
        _uiState.update {
            it.copy(showDeleteConfirm = false, profileToDeleteId = null, profileToDeleteName = "")
        }
    }

    fun onBaseUrlChange(value: String) {
        val normalized = value.trim()
        val endpoint =
            // inventory: handled — a URL that does not parse has no warning to show
            runCatching {
                ServerEndpoint.parse(
                    normalized,
                    CleartextPolicy.ALLOW_WITH_WARNING,
                )
            }.getOrNull()
        _uiState.update {
            it.copy(
                baseUrl = normalized,
                transportWarning = endpoint?.securityWarning,
                host = endpoint?.baseUrl?.host ?: it.host,
                port = endpoint?.baseUrl?.port?.toString() ?: it.port,
            )
        }
    }

    fun onHostChange(value: String) {
        val current =
            ServerEndpoint.parse(
                _uiState.value.baseUrl,
                CleartextPolicy.ALLOW_WITH_WARNING,
            )
        val host = value.trim().removePrefix("[").removeSuffix("]")
        onBaseUrlChange(current.baseUrl.newBuilder().host(host).build().toString())
    }

    fun onPortChange(value: String) {
        val port = value.filter { c -> c.isDigit() }.toIntOrNull()
        if (port == null || port !in 1..65535) {
            _uiState.update { it.copy(port = value) }
            return
        }
        val current =
            ServerEndpoint.parse(
                _uiState.value.baseUrl,
                CleartextPolicy.ALLOW_WITH_WARNING,
            )
        onBaseUrlChange(current.baseUrl.newBuilder().port(port).build().toString())
    }

    fun onTokenChange(value: String) {
        _uiState.update { it.copy(token = value.trim()) }
    }

    fun onAutoReconnectChange(enabled: Boolean) {
        _uiState.update { it.copy(autoReconnect = enabled) }
        store.setAutoReconnect(enabled)
    }

    fun onThemeChange(theme: ThemePreference) {
        _uiState.update { it.copy(themePreference = theme) }
        store.setThemePreference(theme)
    }

    fun onChatFontScaleChange(scale: Float) {
        val normalized = store.normalizeChatFontScale(scale)
        store.updateChatPrefs { it.copy(fontScale = normalized) }
        _uiState.update { it.copy(chatPrefs = it.chatPrefs.copy(fontScale = normalized)) }
    }

    fun onResetChatPrefs() {
        store.updateChatPrefs { ChatPrefs() }
        _uiState.update { it.copy(chatPrefs = ChatPrefs()) }
    }

    /** Every chat setting as one value; normalisation lives in [ChatPrefs]. */
    private fun currentChatPrefs(): ChatPrefs = store.getChatPrefs()

    fun onUseDynamicColorsChange(enabled: Boolean) {
        _uiState.update { it.copy(useDynamicColors = enabled) }
        store.setUseDynamicColors(enabled)
    }

    fun onUiFontChange(font: UiFont) {
        store.setUiFont(font)
        _uiState.update { it.copy(uiFont = font) }
    }

    fun onThemePresetChange(preset: ThemePreset) {
        _uiState.update { it.copy(themePreset = preset) }
        store.setThemePreset(preset)
    }

    fun onAppLanguageChange(code: String) {
        _uiState.update { it.copy(appLanguage = code) }
        store.setAppLanguage(code)
    }

    fun onSendKeyModeChange(mode: ComposerSendMode) {
        store.updateChatPrefs { it.copy(sendMode = mode) }
        _uiState.update { it.copy(chatPrefs = it.chatPrefs.copy(sendMode = mode)) }
    }

    fun onTypingEffectEnabledChange(enabled: Boolean) {
        store.updateChatPrefs { it.copy(typingEffectEnabled = enabled) }
        _uiState.update { it.copy(chatPrefs = it.chatPrefs.copy(typingEffectEnabled = enabled)) }
    }

    fun onReasoningVisibilityChange(visibility: ChatItemVisibility) {
        store.updateChatPrefs { it.copy(reasoningVisibility = visibility) }
        _uiState.update { it.copy(chatPrefs = it.chatPrefs.copy(reasoningVisibility = visibility)) }
    }

    fun onToolVisibilityChange(visibility: ChatItemVisibility) {
        store.updateChatPrefs { it.copy(toolVisibility = visibility) }
        _uiState.update { it.copy(chatPrefs = it.chatPrefs.copy(toolVisibility = visibility)) }
    }

    fun onTypingEffectDelayMsChange(delayMs: Int) {
        val normalized = ChatPrefs(typingDelayMs = delayMs).normalized().typingDelayMs
        store.setTypingEffectDelayMs(normalized)
        _uiState.update { it.copy(chatPrefs = it.chatPrefs.copy(typingDelayMs = normalized)) }
    }

    /** Clear all auth credentials — logs out and returns to the sign-in page. */
    fun logout() {
        // Tear down the authenticated socket before discarding credentials;
        // a live socket must never outlive the identity it was opened with.
        disconnectWebSocket()
        // Web: hand the browser to logout.html and stop there. Clearing the store
        // first would recompose the app to its own sign-in screen for the frames
        // the navigation takes to start — that flash is the canvas login the user
        // used to see. The page ends the session and reloads into a clean state,
        // so there is nothing left here to clear.
        if (handleSignOut(SignOutReason.USER_INITIATED)) return
        store.setToken(null)
        store.setSessionCookie(null)
        store.setWsAuthParam("token")
        AuthSessionState.requireSignIn()
        // Don't rebuild GatewayConnection here — let the navigation complete first
    }

    fun save() {
        val state = _uiState.value
        val endpoint =
            try {
                ServerEndpoint.parseForBuild(state.baseUrl)
            } catch (e: IllegalArgumentException) {
                _uiState.update { it.copy(testResult = e.message) }
                return
            }

        store.setBaseUrl(endpoint.baseUrl.toString())
        store.setToken(state.token)
        store.setAutoReconnect(state.autoReconnect)
        // B6 (Jun 18 2026, kanban t_86e9be9b): persist theme choice so it
        // survives a cold start (was previously dropped on save()).
        store.setThemePreference(state.themePreference)
        store.setUseDynamicColors(state.useDynamicColors)
        store.setThemePreset(state.themePreset)
        store.updateChatPrefs { state.chatPrefs }
        rebuildConnection()

        viewModelScope.launch(ioDispatcher) {
            loadSettings()
            _uiState.update { it.copy(testResult = null) }
        }
    }

    fun testConnection() {
        val state = _uiState.value
        // A cookie session has no token by design: the browser holds the session
        // and every request carries it. Demanding one here reported "Token is
        // required" on a connection that was working perfectly well.
        if (missingRequiredToken(state.token, store.isGatedMode())) {
            _uiState.update { it.copy(testResult = "❌ Token is required") }
            return
        }

        // Save first so GatewayConnection uses updated settings
        save()

        _uiState.update { it.copy(isTesting = true, testResult = null) }

        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "load status") { source.getStatus() }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(isTesting = false, testResult = "✅ Connected successfully")
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isTesting = false,
                            testResult = "❌ ${result.error.message}",
                        )
                    }
                }
            }
        }
    }
}
