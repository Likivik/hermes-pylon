package com.m57.hermescontrol.ui.webhooks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.data.model.CreateWebhookRequest
import com.m57.hermescontrol.data.model.WebhookSubscription
import com.m57.hermescontrol.data.model.WebhookToggleSubscriptionRequest
import com.m57.hermescontrol.data.model.WebhooksToggleRequest
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.DefaultWebhooks
import com.m57.hermescontrol.data.remote.source.Webhooks
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import com.m57.hermescontrol.ui.common.safeLaunchLoad
import com.m57.hermescontrol.util.ioDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WebhooksUiState(
    val isLoading: Boolean = false,
    val isActionRunning: Boolean = false,
    val enabled: Boolean = false,
    val baseUrl: String? = null,
    val subscriptions: List<WebhookSubscription> = emptyList(),
    val errorMessage: UiFailure? = null,
    val toastMessage: String? = null,
    // Create form state
    val showCreateDialog: Boolean = false,
    val createFormName: String = "",
    val createFormDescription: String = "",
    val createFormEvents: String = "",
    val createFormDeliver: String = "log",
    val createFormSecret: String = "",
    val createFormError: UiFailure? = null,
    // Delete confirmation state
    val deleteTarget: WebhookSubscription? = null,
    val isDeleting: Boolean = false,
    // Toggle tracking
    val togglingName: String? = null,
)

class WebhooksViewModel(
    private val source: Webhooks = DefaultWebhooks(GatewayConnection.hermesApi),
) :
    ViewModel(),
        ToastHost {
    private val _uiState = MutableStateFlow(WebhooksUiState())
    val uiState: StateFlow<WebhooksUiState> = _uiState.asStateFlow()

    fun loadWebhooks() {
        safeLaunchLoad(
            apiCall = { safeApiCall(operation = "load webhooks") { source.getWebhooks() } },
            onStart = { _uiState.update { it.copy(isLoading = true, errorMessage = null) } },
            onSuccess = { data ->
                val body = data
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        enabled = body.enabled,
                        baseUrl = body.base_url,
                        subscriptions = body.subscriptions.orEmpty(),
                    )
                }
            },
            onError = { result ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = UiFailure.fromNetwork(result, "Failed to load webhooks"),
                    )
                }
            },
        )
    }

    fun toggleWebhooks(targetEnabled: Boolean) {
        val originalEnabled = _uiState.value.enabled
        _uiState.update { it.copy(enabled = targetEnabled) }

        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(
                        operation = "toggle webhooks",
                    ) { source.toggleWebhooks(WebhooksToggleRequest(targetEnabled)) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = "Webhooks global status ${if (targetEnabled) "enabled" else "disabled"}",
                        )
                    }
                    loadWebhooks()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            enabled = originalEnabled,
                            toastMessage = UiFailure.fromNetwork(result, "Failed to toggle webhooks").message,
                        )
                    }
                }
            }
        }
    }

    // ── Create dialog ────────────────────────────────────────────────

    fun showCreateDialog() {
        _uiState.update {
            it.copy(
                showCreateDialog = true,
                createFormName = "",
                createFormDescription = "",
                createFormEvents = "",
                createFormDeliver = "log",
                createFormSecret = "",
                createFormError = null,
            )
        }
    }

    fun dismissCreateDialog() {
        _uiState.update { it.copy(showCreateDialog = false, createFormError = null) }
    }

    fun updateCreateFormName(value: String) {
        _uiState.update { it.copy(createFormName = value, createFormError = null) }
    }

    fun updateCreateFormDescription(value: String) {
        _uiState.update { it.copy(createFormDescription = value) }
    }

    fun updateCreateFormEvents(value: String) {
        _uiState.update { it.copy(createFormEvents = value) }
    }

    fun updateCreateFormDeliver(value: String) {
        _uiState.update { it.copy(createFormDeliver = value) }
    }

    fun updateCreateFormSecret(value: String) {
        _uiState.update { it.copy(createFormSecret = value) }
    }

    fun createSubscription() {
        val state = _uiState.value
        val name = state.createFormName.trim()
        if (name.isBlank()) {
            _uiState.update { it.copy(createFormError = UiFailure.expected("Name is required")) }
            return
        }

        val events =
            state.createFormEvents
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }

        _uiState.update { it.copy(isActionRunning = true, createFormError = null) }

        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "create webhook") {
                        source.createWebhook(
                            CreateWebhookRequest(
                                name = name,
                                description = state.createFormDescription.trim().ifEmpty { null },
                                events = events.ifEmpty { null },
                                deliver = state.createFormDeliver.ifBlank { null },
                                secret = state.createFormSecret.trim().ifEmpty { null },
                            ),
                        )
                    }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isActionRunning = false,
                            showCreateDialog = false,
                            toastMessage = "Subscription \"$name\" created",
                        )
                    }
                    loadWebhooks()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isActionRunning = false,
                            createFormError = UiFailure.fromNetwork(result, "Failed to create subscription"),
                        )
                    }
                }
            }
        }
    }

    // ── Per-subscription toggle ──────────────────────────────────────

    fun toggleSubscription(
        name: String,
        enabled: Boolean,
    ) {
        _uiState.update { it.copy(togglingName = name) }

        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "toggle webhook") {
                        source.setWebhookEnabled(
                            name = name,
                            body = WebhookToggleSubscriptionRequest(enabled = enabled),
                        )
                    }
                }
            _uiState.update { it.copy(togglingName = null) }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = "Subscription \"$name\" ${if (enabled) "enabled" else "disabled"}",
                        )
                    }
                    loadWebhooks()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(toastMessage = UiFailure.fromNetwork(result, "Failed to toggle \"$name\"").message)
                    }
                }
            }
        }
    }

    // ── Delete confirmation ─────────────────────────────────────────

    fun promptDeleteSubscription(sub: WebhookSubscription) {
        _uiState.update { it.copy(deleteTarget = sub) }
    }

    fun dismissDeleteDialog() {
        _uiState.update { it.copy(deleteTarget = null) }
    }

    fun confirmDeleteSubscription() {
        val target = _uiState.value.deleteTarget ?: return
        _uiState.update { it.copy(isDeleting = true) }

        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "delete webhook") { source.deleteWebhook(target.name) }
                }
            _uiState.update { it.copy(isDeleting = false, deleteTarget = null) }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(toastMessage = "Subscription \"${target.name}\" deleted")
                    }
                    loadWebhooks()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = UiFailure.fromNetwork(result, "Failed to delete \"${target.name}\"").message,
                        )
                    }
                }
            }
        }
    }

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
