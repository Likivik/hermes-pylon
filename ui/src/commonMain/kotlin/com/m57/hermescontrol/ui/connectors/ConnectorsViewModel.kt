package com.m57.hermescontrol.ui.connectors

import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.data.ws.rpc.WsContracts
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectionOperationParams
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectionOperationTarget
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorAccountRow
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorAccountsParams
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorAccountsRemoveParams
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorAccountsRenameParams
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorAccountsResult
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorCatalogRow
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorRow
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorsCatalogResult
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorsConnectParams
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorsConnectResult
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorsListResult
import com.m57.hermescontrol.data.ws.toContractElement
import com.m57.hermescontrol.ui.chat.DefaultChatTransport
import com.m57.hermescontrol.util.AppClock
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val CONNECTOR_ALIAS = Regex("^[a-z0-9][a-z0-9-]{0,31}$")
private const val CONNECTOR_ALIAS_ERROR =
    "Use 1-32 lowercase letters, digits, or hyphens; start with a letter or digit"

/** Which pane the connectors screen shows. */
enum class ConnectorsTab { ACCOUNTS, CATALOG }

data class ConnectorsUiState(
    val loading: Boolean = false,
    /** Gateway does not offer connectors: the whole screen is one explanatory row. */
    val unavailable: Boolean = false,
    val tab: ConnectorsTab = ConnectorsTab.ACCOUNTS,
    val accounts: List<ConnectorAccountRow> = emptyList(),
    val connectors: List<ConnectorRow> = emptyList(),
    val catalog: List<ConnectorCatalogRow> = emptyList(),
    /** Per-target progress of the in-flight (or last) connect operation. */
    val targets: List<ConnectionOperationTarget> = emptyList(),
    val operationSettled: Boolean = false,
    val deadlineExpired: Boolean = false,
    val connectingSlug: String? = null,
    val toastMessage: String? = null,
)

/**
 * Connectors screen state machine.
 *
 * Transport is an injectable seam so tests never touch a live gateway; the
 * production default encodes/decodes through the typed `WsContracts` endpoints
 * (never hand-built wire params). Polling is single-flight, stops at the
 * operation deadline, and is cancelled when the screen leaves.
 */
class ConnectorsViewModel(
    private val request: (String, Map<String, Any?>) -> Deferred<Any?> = ::defaultConnectorsRequest,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val clock: AppClock = SystemClock,
) {
    private val _uiState = MutableStateFlow(ConnectorsUiState())
    val uiState: StateFlow<ConnectorsUiState> = _uiState.asStateFlow()

    private var pollJob: Job? = null
    private var catalogLoaded = false

    fun open() {
        scope.launch {
            _uiState.update { it.copy(loading = true) }
            try {
                val accounts = request("connectors.accounts", emptyMap()).await().decode<ConnectorAccountsResult>()
                val list =
                    request(
                        "connectors.list",
                        mapOf("owner" to mapOf("type" to "account")),
                    ).await().decode<ConnectorsListResult>()
                _uiState.update {
                    it.copy(
                        loading = false,
                        unavailable = list?.available == false,
                        accounts = accounts?.accounts.orEmpty(),
                        connectors = list?.connectors.orEmpty(),
                    )
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                HermesLog.w("Connectors", "operation failed: ${e.message}")
                _uiState.update { it.copy(loading = false, toastMessage = e.message ?: "Couldn't load connectors") }
            }
        }
    }

    fun selectTab(tab: ConnectorsTab) {
        if (_uiState.value.unavailable) return
        _uiState.update { it.copy(tab = tab) }
        if (tab == ConnectorsTab.CATALOG && !catalogLoaded) {
            scope.launch {
                try {
                    val result = request("connectors.catalog", emptyMap()).await().decode<ConnectorsCatalogResult>()
                    catalogLoaded = true
                    _uiState.update { it.copy(catalog = result?.connectors.orEmpty()) }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    HermesLog.w("Connectors", "operation failed: ${e.message}")
                    _uiState.update { it.copy(toastMessage = e.message ?: "Couldn't load the catalog") }
                }
            }
        }
    }

    fun connect(slug: String) {
        pollJob?.cancel()
        _uiState.update {
            it.copy(
                targets = emptyList(),
                operationSettled = false,
                deadlineExpired = false,
                connectingSlug = slug,
            )
        }
        scope.launch {
            try {
                val result =
                    request(
                        "connectors.connect",
                        mapOf(
                            "owner" to mapOf("type" to "account"),
                            "connectors" to listOf(slug),
                        ),
                    ).await().decode<ConnectorsConnectResult>()
                if (result == null) return@launch
                _uiState.update {
                    it.copy(targets = result.targets, operationSettled = result.settled)
                }
                if (!result.settled) startPolling(result.opId, result.deadlineAt)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                HermesLog.w("Connectors", "operation failed: ${e.message}")
                _uiState.update { it.copy(toastMessage = e.message ?: "Connect failed") }
            }
        }
    }

    private fun startPolling(
        opId: String,
        deadlineAt: Double,
    ) {
        pollJob =
            scope.launch {
                while (true) {
                    delay(POLL_INTERVAL_MS)
                    if (clock.nowMillis() >= deadlineAt.toLong()) {
                        _uiState.update { it.copy(deadlineExpired = true) }
                        break
                    }
                    val status =
                        try {
                            request(
                                "connectors.operation.status",
                                mapOf(
                                    "owner" to mapOf("type" to "account"),
                                    "op_id" to opId,
                                ),
                            ).await().decode<com.m57.hermescontrol.data.ws.rpc.generated.ConnectionOperationStatus>()
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            // A transient poll error is retried on the next tick; the
                            // last known target state stays on screen.
                            continue
                        }
                    if (status == null) break
                    _uiState.update {
                        it.copy(targets = status.targets, operationSettled = status.settled)
                    }
                    if (status.settled) break
                }
            }
    }

    fun renameAccount(
        connectionId: String,
        alias: String,
    ) {
        if (!CONNECTOR_ALIAS.matches(alias)) {
            _uiState.update { it.copy(toastMessage = CONNECTOR_ALIAS_ERROR) }
            return
        }
        scope.launch {
            try {
                request(
                    "connectors.accounts.rename",
                    mapOf("connection_id" to connectionId, "alias" to alias),
                ).await()
                refreshAccounts()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                HermesLog.w("Connectors", "operation failed: ${e.message}")
                _uiState.update { it.copy(toastMessage = e.message ?: "Rename failed") }
            }
        }
    }

    fun removeAccount(connectionId: String) {
        scope.launch {
            try {
                request("connectors.accounts.remove", mapOf("connection_id" to connectionId)).await()
                refreshAccounts()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // Refused: the account list stays exactly as it was.
                HermesLog.w("Connectors", "operation failed: ${e.message}")
                _uiState.update { it.copy(toastMessage = e.message ?: "Disconnect failed") }
            }
        }
    }

    private suspend fun refreshAccounts() {
        val accounts = request("connectors.accounts", emptyMap()).await().decode<ConnectorAccountsResult>()
        _uiState.update { it.copy(accounts = accounts?.accounts.orEmpty()) }
    }

    /** Leaving the screen: polling stops, the last state stays for a return visit. */
    fun onLeave() {
        pollJob?.cancel()
        pollJob = null
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    companion object {
        const val POLL_INTERVAL_MS = 2_000L
    }
}

private inline fun <reified T> Any?.decode(): T? {
    if (this == null) return null
    return HermesJson.instance.decodeFromJsonElement(
        kotlinx.serialization.serializer<T>(),
        toContractElement(),
    )
}

/**
 * Production transport: every call goes through the typed `WsContracts`
 * endpoint with params decoded into the generated wire model, so an unknown
 * key is a serialization error rather than a silent wire drift.
 */
private val connectorsRequestScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

private fun defaultConnectorsRequest(
    method: String,
    params: Map<String, Any?>,
): Deferred<Any?> = connectorsRequestScope.async { executeConnectorsRequest(method, params) }

private suspend fun executeConnectorsRequest(
    method: String,
    params: Map<String, Any?>,
): Any? {
    val edge = DefaultChatTransport.edge
    val jsonParams = params.toContractElement()
    return when (method) {
        "connectors.accounts" ->
            edge.request(
                WsContracts.connectorsAccounts,
                HermesJson.instance.decodeFromJsonElement(ConnectorAccountsParams.serializer(), jsonParams),
            ).await()
        "connectors.list" ->
            edge.request(
                WsContracts.connectorsList,
                HermesJson.instance.decodeFromJsonElement(
                    com.m57.hermescontrol.data.ws.rpc.generated.ConnectorsListParams.serializer(),
                    jsonParams,
                ),
            ).await()
        "connectors.catalog" ->
            edge.request(
                WsContracts.connectorsCatalog,
                com.m57.hermescontrol.data.ws.rpc.generated.ProfileParams(),
            ).await()
        "connectors.connect" ->
            edge.request(
                WsContracts.connectorsConnect,
                HermesJson.instance.decodeFromJsonElement(ConnectorsConnectParams.serializer(), jsonParams),
            ).await()
        "connectors.operation.status" ->
            edge.request(
                WsContracts.connectorsOperationStatus,
                HermesJson.instance.decodeFromJsonElement(ConnectionOperationParams.serializer(), jsonParams),
            ).await()
        "connectors.accounts.rename" ->
            edge.request(
                WsContracts.connectorsAccountsRename,
                HermesJson.instance.decodeFromJsonElement(ConnectorAccountsRenameParams.serializer(), jsonParams),
            ).await()
        "connectors.accounts.remove" ->
            edge.request(
                WsContracts.connectorsAccountsRemove,
                HermesJson.instance.decodeFromJsonElement(ConnectorAccountsRemoveParams.serializer(), jsonParams),
            ).await()
        else -> error("unknown connectors method $method")
    }
}
