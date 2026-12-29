package com.m57.hermescontrol.ui.process

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.data.model.ProcessInfo
import com.m57.hermescontrol.data.session.ActiveSessionHolder
import com.m57.hermescontrol.data.ws.HermesWsClient
import com.m57.hermescontrol.data.ws.rpc.WsContracts
import com.m57.hermescontrol.data.ws.rpc.generated.ProcessEntry
import com.m57.hermescontrol.data.ws.rpc.generated.ProcessKillParams
import com.m57.hermescontrol.data.ws.rpc.generated.ProcessListParams
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProcessesUiState(
    val isLoading: Boolean = false,
    val processes: List<ProcessInfo> = emptyList(),
    val error: UiFailure? = null,
    val toastMessage: String? = null,
    /** The process id currently being killed (drives the in-row spinner). */
    val killingId: String? = null,
    /** The active session id the list is scoped to (null = no chat session yet). */
    val sessionId: String? = null,
)

class ProcessesViewModel(
    /** Sends one RPC. Production goes over the shared socket; tests hand in a deferred. */
    private val request: (String, Map<String, Any>) -> CompletableDeferred<Any?> = { method, params ->
        HermesWsClient.request(method, params)
    },
) : ViewModel(),
    ToastHost {
    private val _uiState = MutableStateFlow(ProcessesUiState())
    val uiState: StateFlow<ProcessesUiState> = _uiState.asStateFlow()

    init {
        // Keep the session id in sync and auto-load whenever it becomes known.
        viewModelScope.launch {
            ActiveSessionHolder.activeSessionId.collect { sid ->
                _uiState.update { it.copy(sessionId = sid) }
                if (sid != null) {
                    load()
                } else {
                    _uiState.update {
                        it.copy(
                            processes = emptyList(),
                            error = null,
                        )
                    }
                }
            }
        }
    }

    /** Pull the active session's process snapshot from the gateway. */
    fun load() {
        val sessionId =
            ActiveSessionHolder.activeSessionId.value
                ?: run {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            processes = emptyList(),
                            error =
                                UiFailure.expected(
                                    "Open a chat session first — process list is session-scoped.",
                                ),
                        )
                    }
                    return
                }

        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            try {
                val endpoint = WsContracts.processList
                val result =
                    request(
                        endpoint.method,
                        endpoint.encodeParams(ProcessListParams(sessionId = sessionId)),
                    ).await()
                val processes = parseProcessList(result)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        processes = processes,
                        error = null,
                    )
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error =
                            UiFailure.unexpected(
                                component = "ui",
                                operation = "load processes",
                                error = e,
                                message = "Could not load processes",
                            ),
                    )
                }
            }
        }
    }

    /** Kill a single process by id, then refresh the list. */
    fun kill(processId: String) {
        val sessionId =
            ActiveSessionHolder.activeSessionId.value
                ?: run {
                    _uiState.update { it.copy(toastMessage = "No active session — cannot kill.") }
                    return
                }
        if (_uiState.value.killingId != null) return // one kill at a time

        _uiState.update { it.copy(killingId = processId) }
        viewModelScope.launch {
            try {
                val endpoint = WsContracts.processKill
                request(
                    endpoint.method,
                    endpoint.encodeParams(
                        ProcessKillParams(
                            sessionId = sessionId,
                            processId = processId,
                        ),
                    ),
                ).await()
                _uiState.update { it.copy(killingId = null, toastMessage = "Process killed") }
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure =
                    UiFailure.unexpected(
                        component = "ProcessesViewModel",
                        operation = "kill process",
                        error = e,
                        message = "Could not kill process",
                    )
                _uiState.update {
                    it.copy(
                        killingId = null,
                        toastMessage = failure.message,
                    )
                }
            }
        }
    }

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    /**
     * Parse the `process.list` RPC result (`{ "processes": [ {…} ] }`) into
     * [ProcessInfo]s. The result is a `kotlinx` `toAny()` map (numbers arrive as
     * Double/Long/Int, booleans as Boolean) — see [HermesWsClient].
     */
    private fun parseProcessList(result: Any?): List<ProcessInfo> {
        // inventory: handled — a malformed payload yields an empty list, never a crash
        val decoded = runCatching { WsContracts.processList.decodeResult(result) }.getOrNull()
        return decoded?.processes.orEmpty().map { it.toProcessInfo() }
    }
}

private fun Map<*, *>.str(key: String): String? = (this[key] as? String)?.takeIf { it.isNotBlank() }

private fun Map<*, *>.intOrNull(key: String): Int? = (this[key] as? Number)?.toInt()

private fun Map<*, *>.bool(key: String): Boolean = (this[key] as? Boolean) ?: false

/** Build a [ProcessInfo] from a raw `process.list` entry map. */
fun ProcessInfo.Companion.fromMap(raw: Map<*, *>): ProcessInfo? {
    val m = raw.mapKeys { it.key.toString() }
    val sessionId = m.str("session_id") ?: return null
    return ProcessInfo(
        sessionId = sessionId,
        command = m.str("command"),
        cwd = m.str("cwd"),
        pid = m.intOrNull("pid"),
        startedAt = m.str("started_at"),
        uptimeSeconds = m.intOrNull("uptime_seconds"),
        status = m.str("status"),
        outputPreview = m.str("output_preview"),
        outputTail = m.str("output_tail"),
        exitCode = m.intOrNull("exit_code"),
        sessionScoped = m.bool("session_scoped"),
    )
}

private fun ProcessEntry.toProcessInfo(): ProcessInfo =
    ProcessInfo(
        sessionId = sessionId,
        command = command.ifBlank { null },
        cwd = cwd,
        pid = pid?.toInt(),
        startedAt = startedAt,
        uptimeSeconds = uptimeSeconds?.toInt(),
        status = status,
        outputPreview = outputPreview.ifBlank { null },
        outputTail = outputTail,
        exitCode = exitCode?.toInt(),
        sessionScoped = sessionScoped ?: false,
    )
