package com.m57.hermescontrol.ui.plugins

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.data.local.AuthSessionState
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.PluginPromptClient
import com.m57.hermescontrol.data.remote.PluginPromptPending
import com.m57.hermescontrol.data.remote.PluginPromptSpec
import com.m57.hermescontrol.data.remote.PluginPromptSubmitResult
import com.m57.hermescontrol.data.remote.WardenPromptClient
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.data.ws.HermesWsClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import com.m57.hermescontrol.util.ioDispatcher as ioDispatcher

/** Stops native Warden polling while the hosted Warden page is on screen. */
interface WardenPollingPause {
    val paused: Boolean
}

object WardenPollingGate : WardenPollingPause {
    @Volatile
    override var paused: Boolean = false
        private set

    fun enterPage() {
        paused = true
    }

    fun leavePage() {
        paused = false
    }
}

data class WardenPromptUiState(
    val prompt: PluginPromptSpec? = null,
    val submitting: Boolean = false,
    val errorMessage: String? = null,
    val openWardenPage: Boolean = false,
)

class WardenPromptViewModel(
    private val surfaceId: String,
    private val ioDispatcher: CoroutineDispatcher = AppEnvironment.current.io,
    private val clientProvider: suspend () -> PluginPromptClient? = {
        defaultWardenClientProvider(surfaceId)
    },
    private val connectionStatus: StateFlow<ConnectionStatus> = HermesWsClient.connectionStatus,
    private val pollingPause: WardenPollingPause = WardenPollingGate,
    private val pollIntervalMillis: Long = 1_500L,
) : ViewModel() {
    private val _uiState = MutableStateFlow(WardenPromptUiState())
    val uiState: StateFlow<WardenPromptUiState> = _uiState.asStateFlow()

    private var pollJob: Job? = null
    private var client: PluginPromptClient? = null
    private val handledIds = mutableSetOf<String>()
    private var submittingId: String? = null

    fun start() {
        if (pollJob?.isActive == true) return
        pollJob =
            viewModelScope.launch {
                while (isActive) {
                    if (pollingPause.paused || connectionStatus.value != ConnectionStatus.CONNECTED) {
                        clearRuntimeState(clearHandled = false)
                        delay(pollIntervalMillis)
                        continue
                    }
                    val current =
                        client
                            ?: withContext(ioDispatcher) {
                                try {
                                    clientProvider()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                            }
                    if (current == null) {
                        clearRuntimeState(clearHandled = false)
                        delay(pollIntervalMillis)
                        continue
                    }
                    client = current
                    val pending =
                        withContext(ioDispatcher) {
                            try {
                                current.pending()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                PluginPromptPending.Failure("Could not check Warden prompts")
                            }
                        }
                    when (pending) {
                        is PluginPromptPending.Prompt -> {
                            showPrompt(current, pending.prompt)
                        }

                        PluginPromptPending.None -> {
                            if (_uiState.value.prompt == null && submittingId == null) handledIds.clear()
                        }

                        is PluginPromptPending.Unsupported -> {
                            clearRuntimeState(clearHandled = true)
                            _uiState.update { it.copy(openWardenPage = true) }
                            pollJob = null
                            return@launch
                        }

                        is PluginPromptPending.Failure -> {
                            clearRuntimeState(clearHandled = false)
                            if (pending.sessionExpired) {
                                AuthSessionState.requireSignIn()
                                pollJob = null
                                return@launch
                            }
                        }
                    }
                    delay(pollIntervalMillis)
                }
            }
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
        clearRuntimeState(clearHandled = true)
    }

    fun answer(values: Map<String, String>) {
        val prompt = _uiState.value.prompt ?: return
        submit(prompt) { current ->
            current.answer(prompt, values)
        }
    }

    fun cancel() {
        val prompt = _uiState.value.prompt ?: return
        submit(prompt) { current ->
            current.cancel(prompt)
        }
    }

    fun consumeOpenWardenPage() {
        _uiState.update { it.copy(openWardenPage = false) }
    }

    private fun submit(
        prompt: PluginPromptSpec,
        call: suspend (PluginPromptClient) -> PluginPromptSubmitResult,
    ) {
        if (submittingId != null) return
        val current = client ?: return
        submittingId = prompt.id
        _uiState.update { it.copy(prompt = null, submitting = true, errorMessage = null) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    try {
                        call(current)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        PluginPromptSubmitResult.Failure("Warden could not accept the answer")
                    }
                }
            submittingId = null
            when (result) {
                PluginPromptSubmitResult.Done,
                PluginPromptSubmitResult.Working,
                PluginPromptSubmitResult.Gone,
                -> {
                    handledIds += prompt.id
                    _uiState.update { it.copy(submitting = false) }
                }

                is PluginPromptSubmitResult.Retry -> {
                    handledIds.remove(prompt.id)
                    _uiState.update { it.copy(submitting = false, errorMessage = result.message) }
                }

                is PluginPromptSubmitResult.Failure -> {
                    if (result.sessionExpired) {
                        AuthSessionState.requireSignIn()
                        stop()
                    } else {
                        handledIds.remove(prompt.id)
                        _uiState.update { it.copy(submitting = false, errorMessage = result.message) }
                    }
                }
            }
        }
    }

    private suspend fun showPrompt(
        current: PluginPromptClient,
        prompt: PluginPromptSpec,
    ) {
        if (_uiState.value.prompt != null) return
        if (prompt.id == submittingId) return
        if (prompt.id in handledIds) return
        val acknowledged =
            withContext(ioDispatcher) {
                try {
                    current.ack(prompt.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
            }
        if (!acknowledged) return
        handledIds += prompt.id
        _uiState.update {
            it.copy(prompt = prompt, errorMessage = it.errorMessage ?: prompt.errorMessage)
        }
    }

    private fun clearRuntimeState(clearHandled: Boolean) {
        client = null
        if (clearHandled) handledIds.clear()
        _uiState.update { it.copy(prompt = null, errorMessage = null) }
    }
}

private suspend fun defaultWardenClientProvider(surfaceId: String): PluginPromptClient? {
    val api = GatewayConnection.hermesApi
    val hub = api.getPlugins().body() ?: return null
    val warden = hub.plugins.firstOrNull { it.name == WardenPromptClient.PLUGIN_ID } ?: return null
    if (!warden.enabled) return null
    return WardenPromptClient(api.pluginApi(WardenPromptClient.PLUGIN_ID), surfaceId)
}
