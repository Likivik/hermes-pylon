package com.m57.hermescontrol.ui.keys

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.data.gateway.GatewayOutcome
import com.m57.hermescontrol.data.gateway.GatewayVerb
import com.m57.hermescontrol.data.model.EnvVarConfig
import com.m57.hermescontrol.data.model.EnvVarDeleteRequest
import com.m57.hermescontrol.data.model.EnvVarRevealRequest
import com.m57.hermescontrol.data.model.EnvVarUpdate
import com.m57.hermescontrol.data.remote.ApiProvider
import com.m57.hermescontrol.data.remote.DefaultApiProvider
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.DefaultKeys
import com.m57.hermescontrol.data.remote.source.Keys
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import com.m57.hermescontrol.ui.common.safeLaunchLoad
import com.m57.hermescontrol.ui.gateway.GatewayActionController
import com.m57.hermescontrol.ui.gateway.message
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.m57.hermescontrol.util.ioDispatcher as ioDispatcher

data class CategorySection(
    val name: String,
    val vars: Map<String, EnvVarConfig>,
    val expanded: Boolean,
)

data class KeysUiState(
    val isLoading: Boolean = false,
    val categories: List<CategorySection> = emptyList(),
    val revealedValues: Map<String, String> = emptyMap(),
    val newKeyName: String = "",
    val newKeyValue: String = "",
    val isAddingKey: Boolean = false,
    val showAddDialog: Boolean = false,
    val deleteTargetKey: String? = null,
    val deletingKeys: Set<String> = emptySet(),
    val keysChanged: Boolean = false,
    val isRestartingGateway: Boolean = false,
    val errorMessage: UiFailure? = null,
    val toastMessage: String? = null,
)

private val CATEGORY_ORDER =
    listOf(
        "LLM Providers",
        "Tool API Keys",
        "Messaging Platforms",
        "Agent Settings",
    )

class KeysViewModel(
    private val ioDispatcher: CoroutineDispatcher = AppEnvironment.current.io,
    private val api: ApiProvider = DefaultApiProvider,
    private val source: Keys = DefaultKeys(api.api()),
) :
    ViewModel(),
        ToastHost {
    private val _uiState = MutableStateFlow(KeysUiState())
    val uiState: StateFlow<KeysUiState> = _uiState.asStateFlow()

    private val gatewayActions = GatewayActionController(viewModelScope)

    private fun buildCategoryList(
        envVars: Map<String, EnvVarConfig>,
        expandedCategories: Set<String> =
            _uiState.value.categories
                .map { it.name }
                .toSet(),
    ): List<CategorySection> {
        // Group by category, uncategorized go to "Other"
        val grouped = mutableMapOf<String, MutableMap<String, EnvVarConfig>>()
        envVars.forEach { (key, config) ->
            val category = config.category?.ifBlank { null } ?: "Other"
            grouped.getOrPut(category) { mutableMapOf() }[key] = config
        }

        // Sort categories: known order first, then alphabetically
        val knownCategories = CATEGORY_ORDER.filter { it in grouped }
        val otherCategories = (grouped.keys - CATEGORY_ORDER.toSet()).sorted()

        return (knownCategories + otherCategories).map { name ->
            val currentExpanded =
                if (expandedCategories.isEmpty()) {
                    // First load — expand all by default
                    true
                } else {
                    name in expandedCategories
                }
            CategorySection(
                name = name,
                vars = grouped[name] ?: emptyMap(),
                expanded = currentExpanded,
            )
        }
    }

    fun loadKeys() {
        safeLaunchLoad(
            ioDispatcher = ioDispatcher,
            apiCall = { safeApiCall(operation = "load env vars") { source.getEnvVars() } },
            onStart = { _uiState.update { it.copy(isLoading = true, errorMessage = null) } },
            onSuccess = { data ->
                val envVars = data.orEmpty()
                val currentCategories = _uiState.value.categories
                val expandedCategories = currentCategories.map { it.name to it.expanded }.toMap()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        categories = buildCategoryList(envVars, expandedCategories.keys),
                        revealedValues =
                            it.revealedValues.filterKeys { key ->
                                key in envVars
                            },
                    )
                }
            },
            onError = { result ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = UiFailure.fromNetwork(result, "Failed to load keys"),
                    )
                }
            },
        )
    }

    fun toggleCategory(category: String) {
        _uiState.update { state ->
            state.copy(
                categories =
                    state.categories.map { section ->
                        if (section.name == category) {
                            section.copy(expanded = !section.expanded)
                        } else {
                            section
                        }
                    },
            )
        }
    }

    fun openAddDialog() {
        _uiState.update { it.copy(showAddDialog = true) }
    }

    fun dismissAddDialog() {
        _uiState.update {
            it.copy(
                showAddDialog = false,
                newKeyName = "",
                newKeyValue = "",
            )
        }
    }

    fun setNewKeyName(name: String) {
        _uiState.update { it.copy(newKeyName = name) }
    }

    fun setNewKeyValue(value: String) {
        _uiState.update { it.copy(newKeyValue = value) }
    }

    fun addKey() {
        val key = _uiState.value.newKeyName.trim()
        val value = _uiState.value.newKeyValue.trim()
        if (key.isBlank() || value.isBlank()) {
            _uiState.update { it.copy(toastMessage = "Key and value are required") }
            return
        }

        _uiState.update { it.copy(isAddingKey = true) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "add env var") { source.updateEnvVar(EnvVarUpdate(key, value)) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isAddingKey = false,
                            showAddDialog = false,
                            newKeyName = "",
                            newKeyValue = "",
                            keysChanged = true,
                            toastMessage = "Key added successfully",
                        )
                    }
                    loadKeys()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isAddingKey = false,
                            toastMessage = UiFailure.fromNetwork(result, "Failed to add key").message,
                        )
                    }
                }
            }
        }
    }

    fun requestDeleteKey(key: String) {
        _uiState.update { it.copy(deleteTargetKey = key) }
    }

    fun dismissDeleteDialog() {
        _uiState.update { it.copy(deleteTargetKey = null) }
    }

    fun confirmDeleteKey() {
        val key = _uiState.value.deleteTargetKey ?: return
        _uiState.update { it.copy(deleteTargetKey = null) }
        deleteKey(key)
    }

    private fun deleteKey(key: String) {
        _uiState.update { it.copy(deletingKeys = it.deletingKeys + key) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "delete env var") { source.deleteEnvVar(EnvVarDeleteRequest(key)) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            deletingKeys = it.deletingKeys - key,
                            revealedValues = it.revealedValues - key,
                            keysChanged = true,
                            toastMessage = "Key deleted successfully",
                        )
                    }
                    loadKeys()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            deletingKeys = it.deletingKeys - key,
                            toastMessage = UiFailure.fromNetwork(result, "Failed to delete key").message,
                        )
                    }
                }
            }
        }
    }

    fun revealKey(key: String) {
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "reveal env var") { source.revealEnvVar(EnvVarRevealRequest(key)) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    val body = result.data
                    _uiState.update { state ->
                        state.copy(
                            revealedValues = state.revealedValues + (body.key to body.value),
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = UiFailure.fromNetwork(result, "Failed to reveal key").message,
                        )
                    }
                }
            }
        }
    }

    fun hideKey(key: String) {
        _uiState.update { state ->
            state.copy(
                revealedValues = state.revealedValues.toMutableMap().apply { remove(key) },
            )
        }
    }

    fun updateKey(
        key: String,
        value: String,
    ) {
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "update env var") { source.updateEnvVar(EnvVarUpdate(key, value)) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            revealedValues = it.revealedValues - key,
                            keysChanged = true,
                            toastMessage = "Key updated successfully",
                        )
                    }
                    loadKeys()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = UiFailure.fromNetwork(result, "Failed to update key").message,
                        )
                    }
                }
            }
        }
    }

    fun showToast(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    fun restartGateway() {
        gatewayActions.run(
            verb = GatewayVerb.Restart,
            onStart = { _uiState.update { it.copy(isRestartingGateway = true) } },
            onOutcome = { outcome ->
                _uiState.update {
                    it.copy(
                        isRestartingGateway = false,
                        keysChanged = outcome != GatewayOutcome.Succeeded,
                    )
                }
                outcome.message(GatewayVerb.Restart)?.let { message ->
                    _uiState.update { it.copy(toastMessage = message) }
                }
            },
        )
    }

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
