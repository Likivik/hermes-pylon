package com.m57.hermescontrol.ui.channels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.data.gateway.GatewayOutcome
import com.m57.hermescontrol.data.gateway.GatewayVerb
import com.m57.hermescontrol.data.model.MessagingPlatform
import com.m57.hermescontrol.data.model.MessagingPlatformUpdate
import com.m57.hermescontrol.data.model.TelegramOnboardingApplyRequest
import com.m57.hermescontrol.data.model.TelegramOnboardingStartRequest
import com.m57.hermescontrol.data.model.TelegramOnboardingStartResponse
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.Channels
import com.m57.hermescontrol.data.remote.source.DefaultChannels
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import com.m57.hermescontrol.ui.common.safeLaunchLoad
import com.m57.hermescontrol.ui.gateway.GatewayActionController
import com.m57.hermescontrol.ui.gateway.message
import com.m57.hermescontrol.util.nowMillis
import com.m57.hermescontrol.util.parseIsoUtcSeconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.m57.hermescontrol.util.ioDispatcher as ioDispatcher

enum class OnboardingPhase {
    IDLE,
    STARTING,
    WAITING,
    READY,
    APPLYING,
}

data class ChannelsUiState(
    val isLoading: Boolean = false,
    val platforms: List<MessagingPlatform> = emptyList(),
    val errorMessage: UiFailure? = null,
    val toastMessage: String? = null,
    val restartNeeded: Boolean = false,
    val isRestarting: Boolean = false,
    val togglingId: String? = null,
    val testingId: String? = null,
    val removingId: String? = null,
    val gatewayStartCommand: String = "hermes gateway start",
    // Telegram onboarding
    val onboardingPhase: OnboardingPhase = OnboardingPhase.IDLE,
    val onboardingSetup: TelegramOnboardingStartResponse? = null,
    val onboardingQrDataUrl: String? = null,
    val onboardingBotUsername: String? = null,
    val onboardingAllowedIds: List<String> = emptyList(),
    val onboardingDetectedOwnerId: String? = null,
    val onboardingNewAllowedId: String = "",
    val onboardingError: String? = null,
    val onboardingExpiresIn: String = "",
    // Admin section
    val envPath: String = "~/.hermes/.env",
)

class ChannelsViewModel(
    private val ioDispatcher: CoroutineDispatcher = AppEnvironment.current.io,
    private val source: Channels = DefaultChannels(GatewayConnection.hermesApi),
) :
    ViewModel(),
        ToastHost {
    private val _uiState = MutableStateFlow(ChannelsUiState())
    val uiState: StateFlow<ChannelsUiState> = _uiState.asStateFlow()

    private val gatewayActions = GatewayActionController(viewModelScope)

    private var launchJob: Job? = null

    fun loadPlatforms() {
        safeLaunchLoad(
            ioDispatcher = ioDispatcher,
            apiCall = { safeApiCall("load messaging platforms") { source.getMessagingPlatforms() } },
            onStart = {
                _uiState.update {
                    it.copy(isLoading = true, errorMessage = null)
                }
            },
            onSuccess = { data ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        platforms = data.platforms.orEmpty(),
                        gatewayStartCommand = data.gatewayStartCommand,
                        envPath = data.envPath,
                    )
                }
            },
            onError = { result ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = UiFailure.fromNetwork(result, "Failed to load platforms"),
                    )
                }
            },
        )
    }

    /** Toggle a platform's enabled state without a full reload. */
    fun togglePlatform(
        platformId: String,
        enabled: Boolean,
    ) {
        _uiState.update { it.copy(togglingId = platformId) }
        safeLaunchLoad(
            ioDispatcher = ioDispatcher,
            apiCall = {
                safeApiCall("toggle platform") {
                    source.configurePlatform(
                        platformId,
                        MessagingPlatformUpdate(enabled = enabled),
                    )
                }
            },
            onStart = {},
            onSuccess = {
                _uiState.update { state ->
                    state.copy(
                        platforms =
                            state.platforms.map { p ->
                                if (p.id == platformId) {
                                    p.copy(
                                        enabled = enabled,
                                        state = if (enabled) "pending_restart" else "disabled",
                                    )
                                } else {
                                    p
                                }
                            },
                        restartNeeded = true,
                        togglingId = null,
                    )
                }
            },
            onError = { error ->
                _uiState.update {
                    it.copy(
                        togglingId = null,
                        toastMessage = UiFailure.fromNetwork(error, "Toggle failed").message,
                    )
                }
            },
        )
    }

    /** Remove an entire platform. */
    fun removePlatform(platformId: String) {
        _uiState.update { it.copy(removingId = platformId) }
        safeLaunchLoad(
            ioDispatcher = ioDispatcher,
            apiCall = {
                safeApiCall("remove platform") {
                    source.removeMessagingPlatform(platformId)
                }
            },
            onStart = {},
            onSuccess = {
                _uiState.update { state ->
                    state.copy(
                        platforms = state.platforms.filter { it.id != platformId },
                        removingId = null,
                        toastMessage = "Platform removed",
                    )
                }
            },
            onError = { error ->
                _uiState.update {
                    it.copy(
                        removingId = null,
                        toastMessage = UiFailure.fromNetwork(error, "Failed to remove platform").message,
                    )
                }
            },
        )
    }

    /** Configure a platform's env vars and/or settings. Reloads on success. */
    fun configurePlatform(
        platformId: String,
        update: MessagingPlatformUpdate,
    ) {
        safeLaunchLoad(
            ioDispatcher = ioDispatcher,
            apiCall = {
                safeApiCall("configure platform") {
                    source.configurePlatform(platformId, update)
                }
            },
            onStart = {
                _uiState.update {
                    it.copy(isLoading = true, errorMessage = null)
                }
            },
            onSuccess = {
                val message = "$platformId configured successfully — restart the gateway for changes to take effect"
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        restartNeeded = true,
                        toastMessage = message,
                    )
                }
                loadPlatforms()
            },
            onError = { result ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        toastMessage = UiFailure.fromNetwork(result, "Failed to configure platform").message,
                    )
                }
            },
        )
    }

    /** Convenience: configure a platform's env vars via a Map<String,String>. */
    fun configurePlatform(
        platformId: String,
        config: Map<String, String>,
    ) {
        configurePlatform(platformId, MessagingPlatformUpdate(env = config))
    }

    /** Test connectivity for a platform. */
    fun testPlatform(platformId: String) {
        _uiState.update { it.copy(testingId = platformId) }
        safeLaunchLoad(
            ioDispatcher = ioDispatcher,
            apiCall = { safeApiCall("test platform") { source.testMessagingPlatform(platformId) } },
            onStart = {},
            onSuccess = { result ->
                val msg = result.message
                _uiState.update {
                    it.copy(testingId = null, toastMessage = msg)
                }
            },
            onError = { error ->
                _uiState.update {
                    it.copy(testingId = null, toastMessage = UiFailure.fromNetwork(error, "Test failed").message)
                }
            },
        )
    }

    /** Restart the whole gateway. Reloads platforms once the job reports success. */
    fun restartGateway() {
        gatewayActions.run(
            verb = GatewayVerb.Restart,
            onStart = {
                _uiState.update {
                    it.copy(isRestarting = true, errorMessage = null)
                }
            },
            onOutcome = { outcome ->
                _uiState.update {
                    it.copy(isRestarting = false, restartNeeded = outcome == GatewayOutcome.Succeeded)
                }
                outcome.message(GatewayVerb.Restart)?.let { message ->
                    _uiState.update { it.copy(toastMessage = message) }
                }
                if (outcome == GatewayOutcome.Succeeded) {
                    viewModelScope.launch {
                        delay(4000)
                        loadPlatforms()
                    }
                }
            },
        )
    }

    // ── Telegram onboarding ────────────────────────────────────────────────

    fun startTelegramOnboarding() {
        val state = _uiState.value
        if (state.onboardingPhase == OnboardingPhase.STARTING ||
            state.onboardingPhase == OnboardingPhase.WAITING
        ) {
            return
        }
        _uiState.update {
            it.copy(
                onboardingPhase = OnboardingPhase.STARTING,
                onboardingError = null,
                onboardingBotUsername = null,
                onboardingAllowedIds = emptyList(),
                onboardingDetectedOwnerId = null,
                onboardingNewAllowedId = "",
            )
        }
        viewModelScope.launch {
            val result =
                safeApiCall("start telegram onboarding") {
                    source.startTelegramOnboarding(
                        TelegramOnboardingStartRequest(botName = "Hermes Agent"),
                    )
                }
            _uiState.update {
                when (result) {
                    is com.m57.hermescontrol.data.remote.NetworkResult.Success -> {
                        val setup = result.data
                        it.copy(
                            onboardingPhase = OnboardingPhase.WAITING,
                            onboardingSetup = setup,
                            onboardingQrDataUrl = setup.qrPayload,
                            onboardingExpiresIn = formatExpiry(setup.expiresAt),
                        )
                    }

                    is com.m57.hermescontrol.data.remote.NetworkResult.Failure -> {
                        it.copy(
                            onboardingPhase = OnboardingPhase.IDLE,
                            onboardingError =
                                UiFailure.fromNetwork(result, "Failed to start Telegram onboarding").message,
                        )
                    }
                }
            }
            if (_uiState.value.onboardingPhase == OnboardingPhase.WAITING) {
                pollOnboardingStatus()
            }
        }
    }

    private fun pollOnboardingStatus() {
        launchJob?.cancel()
        launchJob =
            viewModelScope.launch {
                while (_uiState.value.onboardingPhase == OnboardingPhase.WAITING) {
                    delay(2000)
                    val pairingId = _uiState.value.onboardingSetup?.pairingId ?: break
                    val result =
                        safeApiCall("load telegram onboarding status") {
                            source.getTelegramOnboardingStatus(pairingId)
                        }
                    when (result) {
                        is com.m57.hermescontrol.data.remote.NetworkResult.Success -> {
                            val status = result.data
                            if (status.status == "ready") {
                                _uiState.update {
                                    it.copy(
                                        onboardingPhase = OnboardingPhase.READY,
                                        onboardingBotUsername = status.botUsername,
                                        onboardingError = null,
                                    )
                                }
                                val ownerId = status.ownerUserId
                                if (ownerId != null && TELEGRAM_USER_ID_RE.matches(ownerId)) {
                                    _uiState.update {
                                        it.copy(
                                            onboardingDetectedOwnerId = ownerId,
                                            onboardingAllowedIds = listOf(ownerId),
                                        )
                                    }
                                }
                                return@launch
                            }
                            _uiState.update { it.copy(onboardingError = null) }
                        }

                        is com.m57.hermescontrol.data.remote.NetworkResult.Failure -> {
                            val expired = isOnboardingExpired(_uiState.value.onboardingSetup)
                            if (expired) {
                                _uiState.update {
                                    it.copy(
                                        onboardingPhase = OnboardingPhase.IDLE,
                                        onboardingSetup = null,
                                        onboardingQrDataUrl = null,
                                        onboardingError =
                                            "Telegram pairing expired. " +
                                                "Start a new QR setup to try again.",
                                    )
                                }
                                return@launch
                            }
                            _uiState.update {
                                it.copy(
                                    onboardingError = "Still waiting for Telegram. Retrying…",
                                )
                            }
                        }
                    }
                    // Update expiry countdown
                    _uiState.update {
                        it.copy(
                            onboardingExpiresIn = formatExpiry(it.onboardingSetup?.expiresAt),
                        )
                    }
                }
            }
    }

    fun cancelTelegramOnboarding() {
        val pairingId = _uiState.value.onboardingSetup?.pairingId
        launchJob?.cancel()
        if (pairingId != null) {
            viewModelScope.launch {
                safeApiCall("cancel telegram onboarding") {
                    source.cancelTelegramOnboarding(pairingId)
                }
            }
        }
        resetOnboarding()
    }

    fun setOnboardingNewAllowedId(id: String) {
        _uiState.update { it.copy(onboardingNewAllowedId = id) }
    }

    fun addOnboardingAllowedId() {
        val trimmed = _uiState.value.onboardingNewAllowedId.trim()
        if (!TELEGRAM_USER_ID_RE.matches(trimmed)) {
            _uiState.update {
                it.copy(
                    onboardingError = "Allowed Telegram user IDs must be numeric.",
                )
            }
            return
        }
        _uiState.update { state ->
            val ids = state.onboardingAllowedIds
            state.copy(
                onboardingError = null,
                onboardingNewAllowedId = "",
                onboardingAllowedIds =
                    if (ids.contains(trimmed)) ids else ids + trimmed,
            )
        }
    }

    fun removeOnboardingAllowedId(id: String) {
        _uiState.update { state ->
            state.copy(
                onboardingAllowedIds = state.onboardingAllowedIds.filter { it != id },
            )
        }
    }

    fun applyTelegramOnboarding() {
        val setup = _uiState.value.onboardingSetup ?: return
        val allowedIds = _uiState.value.onboardingAllowedIds
        if (allowedIds.isEmpty()) {
            _uiState.update {
                it.copy(
                    onboardingError = "Add at least one allowed Telegram user ID.",
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                onboardingPhase = OnboardingPhase.APPLYING,
                onboardingError = null,
            )
        }
        viewModelScope.launch {
            val result =
                safeApiCall("apply telegram onboarding") {
                    source.applyTelegramOnboarding(
                        setup.pairingId,
                        TelegramOnboardingApplyRequest(
                            allowedUserIds = allowedIds,
                        ),
                    )
                }
            when (result) {
                is com.m57.hermescontrol.data.remote.NetworkResult.Success -> {
                    val applyResult = result.data
                    _uiState.update {
                        it.copy(
                            toastMessage = "Telegram saved. Restarting gateway…",
                        )
                    }
                    resetOnboarding()
                    if (applyResult.needsRestart) {
                        restartGateway()
                    } else {
                        loadPlatforms()
                    }
                }

                is com.m57.hermescontrol.data.remote.NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            onboardingPhase = OnboardingPhase.READY,
                            onboardingError =
                                UiFailure.fromNetwork(result, "Failed to apply Telegram onboarding").message,
                        )
                    }
                }
            }
        }
    }

    private fun resetOnboarding() {
        launchJob?.cancel()
        _uiState.update {
            it.copy(
                onboardingPhase = OnboardingPhase.IDLE,
                onboardingSetup = null,
                onboardingQrDataUrl = null,
                onboardingBotUsername = null,
                onboardingAllowedIds = emptyList(),
                onboardingDetectedOwnerId = null,
                onboardingNewAllowedId = "",
                onboardingError = null,
                onboardingExpiresIn = "",
            )
        }
    }

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}

private val TELEGRAM_USER_ID_RE = Regex("^\\d+$")

private fun formatExpiry(expiresAt: String?): String {
    if (expiresAt == null) return ""
    val ms =
        try {
            parseIsoUtcSeconds(expiresAt)
                ?.minus(nowMillis())
        } catch (_: Exception) {
            null
        }
            ?: return ""
    if (ms <= 0) return "expired"
    val seconds = (ms / 1000).toInt()
    val mins = seconds / 60
    val secs = seconds % 60
    return "$mins:${secs.toString().padStart(2, '0')}"
}

private fun isOnboardingExpired(setup: com.m57.hermescontrol.data.model.TelegramOnboardingStartResponse?): Boolean {
    val expiresAt = setup?.expiresAt ?: return false
    val ms =
        try {
            parseIsoUtcSeconds(expiresAt)
        } catch (_: Exception) {
            null
        }
            ?: return false
    return nowMillis() >= ms
}
