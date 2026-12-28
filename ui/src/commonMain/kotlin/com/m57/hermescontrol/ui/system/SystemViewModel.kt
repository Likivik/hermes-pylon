// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.ui.system

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.BuildFlags
import com.m57.hermescontrol.data.gateway.ActionPoll
import com.m57.hermescontrol.data.gateway.GatewayOutcome
import com.m57.hermescontrol.data.gateway.GatewayVerb
import com.m57.hermescontrol.data.gateway.pollActionUntilStopped
import com.m57.hermescontrol.data.model.ActionResponse
import com.m57.hermescontrol.data.model.ActionStatusResponse
import com.m57.hermescontrol.data.model.CheckpointsResponse
import com.m57.hermescontrol.data.model.CredentialPoolProvider
import com.m57.hermescontrol.data.model.CuratorResponse
import com.m57.hermescontrol.data.model.DebugShareResponse
import com.m57.hermescontrol.data.model.DoctorResponse
import com.m57.hermescontrol.data.model.HookResponse
import com.m57.hermescontrol.data.model.LearningGraphResponse
import com.m57.hermescontrol.data.model.MemoryResetRequest
import com.m57.hermescontrol.data.model.MemoryResponse
import com.m57.hermescontrol.data.model.PortalResponse
import com.m57.hermescontrol.data.model.StatusResponse
import com.m57.hermescontrol.data.model.SystemStatsResponse
import com.m57.hermescontrol.data.model.UpdateCheckResponse
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.DefaultHost
import com.m57.hermescontrol.data.remote.source.Host
import com.m57.hermescontrol.data.remote.toJsonObject
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import com.m57.hermescontrol.ui.gateway.GatewayActionController
import com.m57.hermescontrol.ui.gateway.message
import com.m57.hermescontrol.util.HermesLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.m57.hermescontrol.util.ioDispatcher as ioDispatcher

data class SystemUiState(
    val isLoading: Boolean = false,
    val stats: SystemStatsResponse? = null,
    val portal: PortalResponse? = null,
    val curator: CuratorResponse? = null,
    val memory: MemoryResponse? = null,
    val learningGraph: LearningGraphResponse? = null,
    val credentials: List<CredentialPoolProvider> = emptyList(),
    val checkpoints: CheckpointsResponse? = null,
    val hooks: HookResponse? = null,
    val updateInfo: UpdateCheckResponse? = null,
    val status: StatusResponse? = null,
    val doctorReport: DoctorResponse? = null,
    val activeAction: String? = null,
    val actionLog: ActionStatusResponse? = null,
    val updateReceipt: UpdateReceiptDisplay? = null,
    val backupArchive: String? = null,
    val downloadableBackup: String? = null,
    val debugShare: DebugShareResponse? = null,
    val errorMessage: UiFailure? = null,
    val toastMessage: String? = null,
    // Form states
    val credProvider: String = "openrouter",
    val credKey: String = "",
    val credLabel: String = "",
    val addingCred: Boolean = false,
    // Hook modal
    val hookModalOpen: Boolean = false,
    val hookEvent: String = "pre_tool_call",
    val hookCommand: String = "",
    val hookMatcher: String = "",
    val hookTimeout: String = "",
    val hookApprove: Boolean = true,
    val creatingHook: Boolean = false,
    // Import
    val importPath: String = "",
    // Debug share
    val shareRedact: Boolean = true,
    val sharing: Boolean = false,
    // Update
    val checkingUpdate: Boolean = false,
    val updateConfirmOpen: Boolean = false,
)

class SystemViewModel(
    private val ioDispatcher: CoroutineDispatcher = AppEnvironment.current.io,
    host: Host? = null,
) :
    ViewModel(),
        ToastHost {
    companion object {
        private const val TAG = "SystemViewModel"
    }

    /**
     * Resolved on first call, not at construction.
     *
     * Building the gateway client needs platform initialisation, and a screen opened for its dialogs
     * never touches the network — so constructing it must not depend on a started connection.
     */
    private val source: Host by lazy { host ?: DefaultHost(GatewayConnection.hermesApi) }

    private val _uiState = MutableStateFlow(SystemUiState())
    val uiState: StateFlow<SystemUiState> = _uiState.asStateFlow()

    private var actionPollingJob: Job? = null

    // ── Full parallel data load ────────────────────────────────────────

    fun loadAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }

            coroutineScope {
                val statsDeferred =
                    async(ioDispatcher) { safeApiCall(operation = "load system stats") { source.getSystemStats() } }
                val statusDeferred =
                    async(ioDispatcher) { safeApiCall(operation = "load system status") { source.getStatus() } }
                val portalDeferred =
                    async(ioDispatcher) { safeApiCall(operation = "load portal") { source.getPortal() } }
                val curatorDeferred =
                    async(ioDispatcher) { safeApiCall(operation = "load curator") { source.getCurator() } }
                val memoryDeferred =
                    async(ioDispatcher) { safeApiCall(operation = "load memory") { source.getMemory() } }
                val learningDeferred =
                    async(ioDispatcher) { safeApiCall(operation = "load learning graph") { source.getLearningGraph() } }
                val credDeferred =
                    async(
                        ioDispatcher,
                    ) { safeApiCall(operation = "load credential pool") { source.getCredentialPool() } }
                val checkpointsDeferred =
                    async(ioDispatcher) { safeApiCall(operation = "load checkpoints") { source.getCheckpoints() } }
                val hooksDeferred = async(ioDispatcher) { safeApiCall(operation = "load hooks") { source.getHooks() } }
                val updateDeferred =
                    async(
                        ioDispatcher,
                    ) { safeApiCall(operation = "check for update") { source.checkHermesUpdate(false) } }
                val doctorDeferred =
                    async(ioDispatcher) { safeApiCall(operation = "run doctor") { source.runDoctor() } }

                val statsResult = statsDeferred.await()
                val statusResult = statusDeferred.await()
                val portalResult = portalDeferred.await()
                val curatorResult = curatorDeferred.await()
                val memoryResult = memoryDeferred.await()
                val learningResult = learningDeferred.await()
                val credResult = credDeferred.await()
                val checkpointsResult = checkpointsDeferred.await()
                val hooksResult = hooksDeferred.await()
                val updateResult = updateDeferred.await()
                val doctorResult = doctorDeferred.await()

                val coreResults = listOf<NetworkResult<*>>(statsResult, statusResult, doctorResult)
                val coreFailure = coreResults.filterIsInstance<NetworkResult.Failure>().firstOrNull()
                val hasCoreData = coreResults.any { it is NetworkResult.Success }
                val systemError =
                    if (!hasCoreData) {
                        coreFailure?.let { UiFailure.fromNetwork(it, "Failed to load system") }
                    } else {
                        null
                    }

                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        stats = (statsResult as? NetworkResult.Success)?.data,
                        status = (statusResult as? NetworkResult.Success)?.data,
                        portal = (portalResult as? NetworkResult.Success)?.data,
                        curator = (curatorResult as? NetworkResult.Success)?.data,
                        memory = (memoryResult as? NetworkResult.Success)?.data,
                        learningGraph = (learningResult as? NetworkResult.Success)?.data,
                        credentials =
                            ((credResult as? NetworkResult.Success)?.data)?.providers ?: emptyList(),
                        checkpoints = (checkpointsResult as? NetworkResult.Success)?.data,
                        hooks = (hooksResult as? NetworkResult.Success)?.data,
                        updateInfo = (updateResult as? NetworkResult.Success)?.data,
                        doctorReport = (doctorResult as? NetworkResult.Success)?.data,
                        errorMessage = systemError,
                    )
                }

                // Log failures in debug builds
                if (BuildFlags.isDebug) {
                    listOf(
                        "stats" to statsResult,
                        "status" to statusResult,
                        "portal" to portalResult,
                        "curator" to curatorResult,
                        "memory" to memoryResult,
                        "credentials" to credResult,
                        "checkpoints" to checkpointsResult,
                        "hooks" to hooksResult,
                        "update" to updateResult,
                        "doctor" to doctorResult,
                    ).forEach { (name, result) ->
                        if (result is NetworkResult.Failure) {
                            HermesLog.w(
                                TAG,
                                "$name endpoint failed (${result.error::class.simpleName})",
                            )
                        }
                    }
                }
            }
        }
    }

    // ── Targeted Data Reloads ──────────────────────────────────────────

    fun loadCredentials() {
        viewModelScope.launch {
            val result =
                withContext(
                    ioDispatcher,
                ) { safeApiCall(operation = "load credential pool") { source.getCredentialPool() } }
            if (result is NetworkResult.Success) {
                _uiState.update { it.copy(credentials = result.data.providers ?: emptyList()) }
            }
        }
    }

    fun loadHooks() {
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { safeApiCall(operation = "load hooks") { source.getHooks() } }
            if (result is NetworkResult.Success) {
                _uiState.update { it.copy(hooks = result.data) }
            }
        }
    }

    fun loadCurator() {
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { safeApiCall(operation = "load curator") { source.getCurator() } }
            if (result is NetworkResult.Success) {
                _uiState.update { it.copy(curator = result.data) }
            }
        }
    }

    fun loadMemory() {
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { safeApiCall(operation = "load memory") { source.getMemory() } }
            if (result is NetworkResult.Success) {
                _uiState.update { it.copy(memory = result.data) }
            }
        }
    }

    fun loadStatus() {
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) { safeApiCall(operation = "load system status") { source.getStatus() } }
            if (result is NetworkResult.Success) {
                _uiState.update { it.copy(status = result.data) }
            }
        }
    }

    // ── Gateway actions ────────────────────────────────────────────────

    private val gatewayActions = GatewayActionController(viewModelScope)

    fun startGateway() = runGatewayVerb(GatewayVerb.Start)

    fun stopGateway() = runGatewayVerb(GatewayVerb.Stop)

    fun restartGateway() = runGatewayVerb(GatewayVerb.Restart)

    private fun runGatewayVerb(verb: GatewayVerb) {
        gatewayActions.run(
            verb = verb,
            onStart = { _uiState.update { it.copy(toastMessage = "Gateway ${verb.name.lowercase()} in progress…") } },
            onOutcome = { outcome ->
                outcome.message(verb)?.let { message -> _uiState.update { it.copy(toastMessage = message) } }
                if (outcome == GatewayOutcome.Succeeded) loadStatus()
            },
        )
    }

    // ── Update actions ─────────────────────────────────────────────────

    fun checkForUpdate(force: Boolean) {
        _uiState.update { it.copy(checkingUpdate = true) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "check for update") { source.checkHermesUpdate(force) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(checkingUpdate = false, updateInfo = result.data) }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            checkingUpdate = false,
                            toastMessage = "Update check failed: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun applyUpdate() {
        runOperation(
            apiCall = { safeApiCall(operation = "apply update") { source.updateHermes() } },
            label = "Update",
        )
    }

    fun openUpdateConfirm() {
        _uiState.update { it.copy(updateConfirmOpen = true) }
    }

    fun closeUpdateConfirm() {
        _uiState.update { it.copy(updateConfirmOpen = false) }
    }

    // ── Curator actions ────────────────────────────────────────────────

    fun toggleCuratorPaused() {
        val currentlyPaused = _uiState.value.curator?.paused ?: return
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "toggle curator paused") {
                        source.setCuratorPaused(
                            mapOf("paused" to !currentlyPaused).toJsonObject(),
                        )
                    }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = "Curator ${if (!currentlyPaused) "paused" else "resumed"}",
                        )
                    }
                    loadCurator()
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Failed to toggle curator: ${result.error.message}") }
                }
            }
        }
    }

    fun runCuratorNow() {
        runOperation(
            apiCall = { safeApiCall(operation = "run curator") { source.runCurator() } },
            label = "Curator run",
        )
    }

    // ── Memory actions ─────────────────────────────────────────────────

    fun resetMemory(target: String) {
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "reset memory") { source.resetMemory(MemoryResetRequest(target = target)) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(toastMessage = "Memory ($target) reset successfully") }
                    loadMemory()
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Failed to reset memory: ${result.error.message}") }
                }
            }
        }
    }

    // ── Credential pool actions ────────────────────────────────────────

    fun updateCredProvider(v: String) {
        _uiState.update { it.copy(credProvider = v) }
    }

    fun updateCredKey(v: String) {
        _uiState.update { it.copy(credKey = v) }
    }

    fun updateCredLabel(v: String) {
        _uiState.update { it.copy(credLabel = v) }
    }

    fun addCredential() {
        val state = _uiState.value
        if (state.credKey.isBlank()) {
            _uiState.update { it.copy(toastMessage = "Key/token is required") }
            return
        }
        _uiState.update { it.copy(addingCred = true) }
        viewModelScope.launch {
            val body =
                buildMap {
                    put("provider", state.credProvider)
                    put("token", state.credKey)
                    if (state.credLabel.isNotBlank()) put("label", state.credLabel)
                }
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "add credential") { source.addCredentialPoolEntry(body) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            addingCred = false,
                            credKey = "",
                            credLabel = "",
                            toastMessage = "Credential added",
                        )
                    }
                    loadCredentials()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(addingCred = false, toastMessage = "Failed to add credential: ${result.error.message}")
                    }
                }
            }
        }
    }

    fun removeCredential(
        provider: String,
        index: Int,
    ) {
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "remove credential") { source.removeCredentialPoolEntry(provider, index) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(toastMessage = "Credential removed") }
                    loadCredentials()
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Failed to remove credential: ${result.error.message}") }
                }
            }
        }
    }

    // ── Operation actions ──────────────────────────────────────────────

    fun runSecurityAudit() {
        runOperation(
            apiCall = { safeApiCall(operation = "run security audit") { source.runSecurityAudit() } },
            label = "Security audit",
        )
    }

    fun runPromptSize() {
        runOperation(
            apiCall = { safeApiCall(operation = "run prompt size check") { source.runPromptSize() } },
            label = "Prompt size check",
        )
    }

    fun runDump() {
        runOperation(
            apiCall = { safeApiCall(operation = "run dump") { source.runDump() } },
            label = "Dump",
        )
    }

    fun runConfigMigrate() {
        runOperation(
            apiCall = { safeApiCall(operation = "run config migrate") { source.runConfigMigrate() } },
            label = "Config migrate",
        )
    }

    fun runUpdateSkills() {
        runOperation(
            apiCall = { safeApiCall(operation = "update skills from hub") { source.updateSkillsFromHub() } },
            label = "Skills update",
        )
    }

    // ── Backup actions ─────────────────────────────────────────────────

    fun triggerBackup() {
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) { safeApiCall(operation = "trigger backup") { source.triggerBackup() } }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            toastMessage = "Backup triggered",
                            backupArchive = result.data.archive,
                        )
                    }
                    loadAll()
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Failed to trigger backup: ${result.error.message}") }
                }
            }
        }
    }

    fun downloadBackup() {
        val archive =
            _uiState.value.backupArchive ?: run {
                _uiState.update { it.copy(toastMessage = "No backup archive available") }
                return
            }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "download backup") { source.downloadBackup(archive) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(toastMessage = "Backup downloaded") }
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Failed to download backup: ${result.error.message}") }
                }
            }
        }
    }

    fun updateImportPath(v: String) {
        _uiState.update { it.copy(importPath = v) }
    }

    fun runImport(path: String) {
        runOperation(
            apiCall = {
                safeApiCall(
                    operation = "run import",
                ) { source.runImport(mapOf("path" to path).toJsonObject()) }
            },
            label = "Import",
        )
    }

    // ── Debug share actions ────────────────────────────────────────────

    fun toggleShareRedact() {
        _uiState.update { it.copy(shareRedact = !it.shareRedact) }
    }

    fun runDebugShare() {
        val shareRedact = _uiState.value.shareRedact
        _uiState.update { it.copy(sharing = true) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(
                        operation = "create debug share",
                    ) { source.runDebugShare(mapOf("redact" to shareRedact).toJsonObject()) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            sharing = false,
                            debugShare = result.data,
                            toastMessage = "Debug share created",
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            sharing = false,
                            toastMessage = "Debug share failed: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    // ── Checkpoints actions ────────────────────────────────────────────

    fun pruneCheckpoints() {
        runOperation(
            apiCall = { safeApiCall(operation = "prune checkpoints") { source.pruneCheckpoints() } },
            label = "Checkpoint prune",
        )
    }

    // ── Hook actions ───────────────────────────────────────────────────

    fun toggleHookModal() {
        _uiState.update { it.copy(hookModalOpen = !it.hookModalOpen) }
    }

    fun updateHookEvent(v: String) {
        _uiState.update { it.copy(hookEvent = v) }
    }

    fun updateHookCommand(v: String) {
        _uiState.update { it.copy(hookCommand = v) }
    }

    fun updateHookMatcher(v: String) {
        _uiState.update { it.copy(hookMatcher = v) }
    }

    fun updateHookTimeout(v: String) {
        _uiState.update { it.copy(hookTimeout = v) }
    }

    fun updateHookApprove(v: Boolean) {
        _uiState.update { it.copy(hookApprove = v) }
    }

    fun createHook() {
        val state = _uiState.value
        if (state.hookCommand.isBlank()) {
            _uiState.update { it.copy(toastMessage = "Command is required") }
            return
        }
        _uiState.update { it.copy(creatingHook = true) }
        viewModelScope.launch {
            val body =
                buildMap<String, Any> {
                    put("event", state.hookEvent)
                    put("command", state.hookCommand)
                    if (state.hookMatcher.isNotBlank()) put("matcher", state.hookMatcher)
                    if (state.hookTimeout.isNotBlank()) put("timeout", state.hookTimeout.toIntOrNull() ?: 30)
                    put("allowed", state.hookApprove)
                }
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "create hook") { source.createHook(body.toJsonObject()) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            creatingHook = false,
                            hookModalOpen = false,
                            hookCommand = "",
                            hookMatcher = "",
                            hookTimeout = "",
                            toastMessage = "Hook created",
                        )
                    }
                    loadHooks()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            creatingHook = false,
                            toastMessage = "Failed to create hook: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    fun deleteHook(
        event: String,
        command: String,
    ) {
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(
                        operation = "delete hook",
                    ) { source.deleteHook(mapOf("event" to event, "command" to command)) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(toastMessage = "Hook deleted") }
                    loadHooks()
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Failed to delete hook: ${result.error.message}") }
                }
            }
        }
    }

    // ── Action log polling ─────────────────────────────────────────────

    private fun pollActionStatus(name: String) {
        actionPollingJob?.cancel()
        _uiState.update {
            it.copy(
                activeAction = name,
                actionLog = null,
                updateReceipt = null,
            )
        }
        actionPollingJob =
            viewModelScope.launch {
                // One poller serves this log and the gateway lifecycle: same interval, same meaning
                // for a failed read, same stop condition.
                val poll =
                    pollActionUntilStopped(
                        read = { withContext(ioDispatcher) { source.getActionStatus(name) } },
                        delay = { ms -> delay(ms) },
                        pollIntervalMs = 1200,
                        timeoutMs = 15 * 60 * 1000L,
                        onTick = { log -> _uiState.update { it.copy(actionLog = log) } },
                    )
                when (poll) {
                    is ActionPoll.Stopped -> {
                        if (shouldLoadUpdateReceipt(name)) {
                            loadUpdateReceipt()
                        }
                        loadAll()
                    }

                    is ActionPoll.Failed ->
                        _uiState.update { it.copy(toastMessage = "Action log unreadable: ${poll.detail ?: poll.code}") }

                    ActionPoll.TimedOut -> _uiState.update { it.copy(toastMessage = "$name is still running") }

                    ActionPoll.Superseded -> Unit
                }
            }
    }

    fun closeActionLog() {
        actionPollingJob?.cancel()
        _uiState.update {
            it.copy(
                activeAction = null,
                actionLog = null,
                updateReceipt = null,
            )
        }
    }

    private suspend fun loadUpdateReceipt() {
        val result =
            withContext(ioDispatcher) {
                safeApiCall(operation = "load update receipt") { source.getUpdateReceipt() }
            }
        if (result !is NetworkResult.Success) return
        val display = summarizeUpdateReceipt(result.data) ?: return
        _uiState.update { it.copy(updateReceipt = display) }
    }

    // ── Helpers ────────────────────────────────────────────────────────

    private fun runOperation(
        apiCall: suspend () -> NetworkResult<ActionResponse>,
        label: String,
    ) {
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { apiCall() }
            when (result) {
                is NetworkResult.Success -> {
                    result.data.name?.let { pollActionStatus(it) }
                    _uiState.update { it.copy(toastMessage = "$label started") }
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "$label failed: ${result.error.message}") }
                }
            }
        }
    }

    // ── Transient state ────────────────────────────────────────────────

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
