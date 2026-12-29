package com.m57.hermescontrol.ui.gateway

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.data.gateway.GatewayOutcome
import com.m57.hermescontrol.data.gateway.GatewayVerb
import com.m57.hermescontrol.data.model.StatusResponse
import com.m57.hermescontrol.data.remote.ApiProvider
import com.m57.hermescontrol.data.remote.DefaultApiProvider
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.DefaultGateways
import com.m57.hermescontrol.data.remote.source.Gateways
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import com.m57.hermescontrol.ui.common.reconcilePressureStatus
import com.m57.hermescontrol.ui.common.safeLaunchLoad
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import com.m57.hermescontrol.util.ioDispatcher as ioDispatcher

data class GatewayUiState(
    val isLoading: Boolean = false,
    val isActionRunning: Boolean = false,
    val status: StatusResponse? = null,
    val error: UiFailure? = null,
    val toastMessage: String? = null,
    /**
     * The last lifecycle outcome, kept on screen. The web build has no toast surface, so an
     * outcome that only lived in [toastMessage] was invisible there: the button looked like it
     * did nothing at all.
     */
    val lastActionMessage: String? = null,
    val lastActionFailed: Boolean = false,
)

class GatewayViewModel(
    private val ioDispatcher: CoroutineDispatcher = AppEnvironment.current.io,
    private val api: ApiProvider = DefaultApiProvider,
    private val source: Gateways = DefaultGateways(api.api()),
) :
    ViewModel(),
        ToastHost {
    private val _uiState = MutableStateFlow(GatewayUiState())
    val uiState: StateFlow<GatewayUiState> = _uiState.asStateFlow()

    private var profileId: String? = null
    private var statusGeneration = 0L
    private var actionGeneration = 0L

    fun onProfileChanged(newProfileId: String) {
        if (profileId == newProfileId) return
        statusGeneration += 1
        actionGeneration += 1
        profileId = newProfileId
        _uiState.value = GatewayUiState()
        loadStatus()
    }

    fun loadStatus() {
        val generation = ++statusGeneration
        val requestedProfileId = profileId
        safeLaunchLoad(
            ioDispatcher = ioDispatcher,
            apiCall = { safeApiCall(operation = "load status") { source.getStatus() } },
            onStart = { _uiState.update { it.copy(isLoading = true, error = null) } },
            onSuccess = { data ->
                if (profileId == requestedProfileId && generation == statusGeneration) {
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            status =
                                if (data.memory == null && data.disk == null) {
                                    data
                                } else {
                                    reconcilePressureStatus(current.status, data)
                                },
                        )
                    }
                }
            },
            onError = { result ->
                if (profileId == requestedProfileId && generation == statusGeneration) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = UiFailure.fromNetwork(result, "Failed to load status"),
                            status = null,
                        )
                    }
                }
            },
        )
    }

    private val gatewayActions = GatewayActionController(viewModelScope, apiFor = { api.api() })

    fun startGateway() = runGatewayVerb(GatewayVerb.Start)

    fun stopGateway() = runGatewayVerb(GatewayVerb.Stop)

    fun restartGateway() = runGatewayVerb(GatewayVerb.Restart)

    private fun runGatewayVerb(verb: GatewayVerb) {
        if (_uiState.value.isActionRunning) return
        // A profile or endpoint change mid-action rebuilds the client; the result must not land in
        // the new one's state. The lifecycle fences newer requests, this fences newer connections.
        val requestedProfileId = profileId
        val startedAt = GatewayConnection.generation
        gatewayActions.run(
            verb = verb,
            onStart = {
                _uiState.update { it.copy(isActionRunning = true, lastActionMessage = null, lastActionFailed = false) }
            },
            onOutcome = { outcome ->
                val stale = profileId != requestedProfileId || startedAt != GatewayConnection.generation
                if (!stale) {
                    val message = outcome.message(verb)
                    _uiState.update {
                        it.copy(
                            isActionRunning = false,
                            toastMessage = message,
                            lastActionMessage = message,
                            lastActionFailed = outcome != GatewayOutcome.Succeeded,
                        )
                    }
                    if (outcome == GatewayOutcome.Succeeded) loadStatus()
                }
            },
        )
    }

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
