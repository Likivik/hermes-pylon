package com.m57.hermescontrol.ui.cron

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.data.model.CreateCronJobRequest
import com.m57.hermescontrol.data.model.CronJob
import com.m57.hermescontrol.data.model.UpdateCronJobRequest
import com.m57.hermescontrol.data.remote.ApiProvider
import com.m57.hermescontrol.data.remote.DefaultApiProvider
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.CronJobs
import com.m57.hermescontrol.data.remote.source.DefaultCronJobs
import com.m57.hermescontrol.data.ws.toJsonElement
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import com.m57.hermescontrol.ui.common.safeLaunchLoad
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class CronJobsUiState(
    val isLoading: Boolean = false,
    val jobs: List<CronJob> = emptyList(),
    val error: UiFailure? = null,
    val toastMessage: String? = null,
    val deleteTarget: CronJob? = null,
    // Editor state
    val editorState: CronJobEditorState = CronJobEditorState(),
)

class CronJobsViewModel(
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = AppEnvironment.current.io,
    private val api: ApiProvider = DefaultApiProvider,
    private val source: CronJobs = DefaultCronJobs(api.api()),
) :
    ViewModel(),
        ToastHost {
    private val _uiState = MutableStateFlow(CronJobsUiState())
    val uiState: StateFlow<CronJobsUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    fun loadCronJobs() {
        loadJob =
            safeLaunchLoad(
                currentJob = loadJob,
                ioDispatcher = ioDispatcher,
                apiCall = { safeApiCall(operation = "load cron jobs") { source.getCronJobs() } },
                onStart = { _uiState.update { it.copy(isLoading = true, error = null) } },
                onSuccess = { data ->
                    _uiState.update { it.copy(isLoading = false, jobs = data.orEmpty()) }
                },
                onError = { result ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = UiFailure.fromNetwork(result, "Failed to load cron jobs"),
                        )
                    }
                },
            )
    }

    fun pauseCronJob(id: String) {
        val originalJobs = _uiState.value.jobs
        _uiState.update { state ->
            state.copy(
                jobs =
                    state.jobs.map {
                        if (it.id == id) it.copy(state = "paused") else it
                    },
            )
        }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "pause cron job") { source.pauseCronJob(id) }
                }
            if (result is NetworkResult.Failure) {
                revertJobs(originalJobs, "Failed to pause cron job: ${result.error.message}")
            }
        }
    }

    fun resumeCronJob(id: String) {
        val originalJobs = _uiState.value.jobs
        _uiState.update { state ->
            state.copy(
                jobs =
                    state.jobs.map {
                        if (it.id == id) it.copy(state = "active") else it
                    },
            )
        }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "resume cron job") { source.resumeCronJob(id) }
                }
            if (result is NetworkResult.Failure) {
                revertJobs(originalJobs, "Failed to resume cron job: ${result.error.message}")
            }
        }
    }

    fun triggerCronJob(id: String) {
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "trigger cron job") { source.triggerCronJob(id) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update { it.copy(toastMessage = "Job triggered successfully") }
                }

                is NetworkResult.Failure -> {
                    _uiState.update { it.copy(toastMessage = "Failed to trigger cron job: ${result.error.message}") }
                }
            }
        }
    }

    fun deleteCronJob(id: String) {
        val originalJobs = _uiState.value.jobs
        _uiState.update { state ->
            state.copy(jobs = state.jobs.filter { it.id != id })
        }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "delete cron job") { source.deleteCronJob(id) }
                }
            if (result is NetworkResult.Failure) {
                revertJobs(originalJobs, "Failed to delete cron job: ${result.error.message}")
            }
        }
    }

    fun requestDeleteJob(job: CronJob) {
        _uiState.update { it.copy(deleteTarget = job) }
    }

    fun dismissDeleteDialog() {
        _uiState.update { it.copy(deleteTarget = null) }
    }

    fun confirmDeleteJob() {
        val target = _uiState.value.deleteTarget ?: return
        _uiState.update { it.copy(deleteTarget = null) }
        deleteCronJob(target.id)
    }

    // ── Editor ──

    fun openNewJobDialog() {
        _uiState.update {
            it.copy(
                editorState =
                    CronJobEditorState(
                        isOpen = true,
                        isNew = true,
                    ),
            )
        }
    }

    fun openEditJobDialog(id: String) {
        _uiState.update {
            it.copy(
                editorState =
                    CronJobEditorState(
                        isOpen = true,
                        isNew = false,
                        jobId = id,
                        isLoading = true,
                    ),
            )
        }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "load cron job") { source.getCronJob(id) }
                }
            when (result) {
                is NetworkResult.Success -> {
                    val job = result.data
                    _uiState.update {
                        it.copy(
                            editorState =
                                CronJobEditorState(
                                    isOpen = true,
                                    isNew = false,
                                    jobId = id,
                                    name = job.name,
                                    schedule = extractScheduleString(job),
                                    prompt = job.prompt.orEmpty(),
                                    deliver = job.deliver ?: "local",
                                    skills = (job.skills ?: emptyList()).joinToString("\n"),
                                    model = job.model.orEmpty(),
                                    provider = job.provider.orEmpty(),
                                    base_url = job.base_url.orEmpty(),
                                    script = job.script.orEmpty(),
                                    workdir = job.workdir.orEmpty(),
                                    enabled = job.enabled ?: true,
                                    no_agent = job.no_agent ?: false,
                                    runContinuity = SELF_CONTEXT_SOURCE in job.context_from.orEmpty(),
                                    contextFrom = job.context_from.orEmpty(),
                                    monitorMode =
                                        when {
                                            !job.monitor_script.isNullOrBlank() -> "script"
                                            !job.monitor_url.isNullOrBlank() -> "url"
                                            else -> "off"
                                        },
                                    monitor_script = job.monitor_script.orEmpty(),
                                    monitor_url = job.monitor_url.orEmpty(),
                                ),
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            editorState =
                                CronJobEditorState(
                                    isOpen = true,
                                    isNew = false,
                                    jobId = id,
                                    toastMessage = "Failed to load job: ${result.error.message}",
                                ),
                        )
                    }
                }
            }
        }
    }

    fun closeEditor() {
        _uiState.update { it.copy(editorState = CronJobEditorState()) }
    }

    fun updateEditorField(
        name: String,
        value: String,
    ) {
        _uiState.update { state ->
            state.copy(
                editorState =
                    state.editorState.applyFieldChange(name, value).copy(
                        toastMessage = null,
                    ),
            )
        }
    }

    fun saveEditor() {
        val editor = _uiState.value.editorState
        if (editor.schedule.isBlank()) {
            _uiState.update { it.copy(editorState = editor.copy(toastMessage = "Schedule is required")) }
            return
        }
        _uiState.update { it.copy(editorState = editor.copy(isSaving = true)) }

        viewModelScope.launch {
            var partialCreate = false
            var partialCreatedJobId: String? = null
            val result =
                withContext(ioDispatcher) {
                    if (editor.isNew) {
                        val created =
                            safeApiCall(operation = "create cron job") {
                                source.createCronJob(
                                    CreateCronJobRequest(
                                        name = editor.name,
                                        schedule = editor.schedule,
                                        prompt = editor.prompt,
                                        deliver = editor.deliver,
                                        skills = parseLines(editor.skills),
                                        model = editor.model.ifBlank { null },
                                        provider = editor.provider.ifBlank { null },
                                        base_url = editor.base_url.ifBlank { null },
                                        script = editor.script.ifBlank { null },
                                        workdir = editor.workdir.ifBlank { null },
                                        no_agent = editor.no_agent,
                                        context_from = editor.continuityContextSources().ifEmpty { null },
                                        monitor_script = editor.monitor_script.ifBlank { null },
                                        monitor_url = editor.monitor_url.ifBlank { null },
                                    ),
                                )
                            }
                        val monitorUpdates = editorMonitorUpdates(editor)
                        if (created is NetworkResult.Success && monitorUpdates.isNotEmpty()) {
                            val applied =
                                safeApiCall(operation = "update cron job") {
                                    source.updateCronJob(
                                        created.data.id,
                                        UpdateCronJobRequest(
                                            updates = monitorUpdates.mapValues { it.value.toJsonElement() },
                                        ),
                                    )
                                }
                            if (applied is NetworkResult.Failure) {
                                partialCreate = true
                                partialCreatedJobId = created.data.id
                            }
                            applied
                        } else {
                            created
                        }
                    } else {
                        val updates = mutableMapOf<String, Any?>()
                        if (editor.name.isNotEmpty()) updates["name"] = editor.name
                        updates["schedule"] = editor.schedule
                        updates["prompt"] = editor.prompt
                        updates["deliver"] = editor.deliver
                        updates["skills"] = parseLines(editor.skills)
                        updates["model"] = editor.model.ifBlank { null }
                        updates["provider"] = editor.provider.ifBlank { null }
                        updates["base_url"] = editor.base_url.ifBlank { null }
                        updates["script"] = editor.script.ifBlank { null }
                        updates["workdir"] = editor.workdir.ifBlank { null }
                        updates["no_agent"] = editor.no_agent
                        updates["context_from"] = editor.continuityContextSources().ifEmpty { null }
                        updates["monitor_script"] = editor.monitor_script.ifBlank { null }
                        updates["monitor_url"] = editor.monitor_url.ifBlank { null }
                        safeApiCall(operation = "update cron job") {
                            source.updateCronJob(
                                editor.jobId ?: "",
                                UpdateCronJobRequest(updates = updates.mapValues { it.value.toJsonElement() }),
                            )
                        }
                    }
                }
            when (result) {
                is NetworkResult.Success -> {
                    closeEditor()
                    loadCronJobs()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            editorState =
                                it.editorState.copy(
                                    isNew = if (partialCreate) false else it.editorState.isNew,
                                    jobId = partialCreatedJobId ?: it.editorState.jobId,
                                    isSaving = false,
                                    toastMessage =
                                        if (partialCreate) {
                                            "Job was created, but monitor setup failed: ${result.error.message}"
                                        } else {
                                            "Failed to save: ${result.error.message}"
                                        },
                                ),
                        )
                    }
                }
            }
        }
    }

    fun clearEditorToast() {
        _uiState.update { it.copy(editorState = it.editorState.copy(toastMessage = null)) }
    }

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun revertJobs(
        originalJobs: List<CronJob>,
        errorMsg: String,
    ) {
        _uiState.update { it.copy(jobs = originalJobs, toastMessage = errorMsg) }
    }

    private fun extractScheduleString(job: CronJob): String {
        val s = job.schedule
        return when (s) {
            is JsonPrimitive -> s.content
            is JsonObject -> (s["value"] as? JsonPrimitive)?.content ?: job.scheduleText
            else -> job.scheduleText
        }
    }

    private fun parseLines(skills: String): List<String> =
        skills
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun toggleRunContinuity() {
        _uiState.update { state ->
            state.copy(
                editorState =
                    state.editorState.copy(
                        runContinuity = !state.editorState.runContinuity,
                        toastMessage = null,
                    ),
            )
        }
    }

    fun toggleNoAgent() {
        _uiState.update {
            val enabling = !it.editorState.no_agent
            it.copy(
                editorState =
                    it.editorState.copy(
                        no_agent = enabling,
                        monitorMode = if (enabling) "off" else it.editorState.monitorMode,
                        monitor_script = if (enabling) "" else it.editorState.monitor_script,
                        monitor_url = if (enabling) "" else it.editorState.monitor_url,
                    ),
            )
        }
    }

    fun setMonitorMode(mode: String) {
        _uiState.update { state ->
            state.copy(
                editorState =
                    state.editorState.copy(
                        monitorMode = mode,
                        monitor_script = if (mode == "script") state.editorState.monitor_script else "",
                        monitor_url = if (mode == "url") state.editorState.monitor_url else "",
                    ),
            )
        }
    }
}
