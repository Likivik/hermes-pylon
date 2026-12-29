package com.m57.hermescontrol.ui.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.data.model.ManagedDirectoryCreate
import com.m57.hermescontrol.data.model.ManagedFileActionResponse
import com.m57.hermescontrol.data.model.ManagedFileDelete
import com.m57.hermescontrol.data.model.ManagedFileEntry
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.MediaResult
import com.m57.hermescontrol.data.remote.MediaStore
import com.m57.hermescontrol.data.remote.NetworkError
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.mediaStore
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.FilesSource
import com.m57.hermescontrol.data.remote.source.FilesSourceOf
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.files_error_create_folder
import com.m57.hermescontrol.generated.resources.files_error_delete
import com.m57.hermescontrol.generated.resources.files_error_folder_name_required
import com.m57.hermescontrol.generated.resources.files_error_folder_name_slash
import com.m57.hermescontrol.generated.resources.files_error_upload_file
import com.m57.hermescontrol.generated.resources.files_status_deleted
import com.m57.hermescontrol.generated.resources.files_status_file_uploaded
import com.m57.hermescontrol.generated.resources.files_status_folder_created
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import com.m57.hermescontrol.ui.common.safeLaunchLoad
import com.m57.hermescontrol.util.LogSeverity
import com.m57.hermescontrol.util.reportUnexpectedFailure
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import com.m57.hermescontrol.util.ioDispatcher as ioDispatcher

data class FilesUiState(
    val currentPath: String = "",
    val parentPath: String? = null,
    /** Breadcrumb parts: pair of (absolute path, display name). */
    val crumbs: List<Pair<String, String>> = emptyList(),
    val entries: List<ManagedFileEntry> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: UiFailure? = null,
    // ── Transient action state ──
    val busyPaths: Set<String> = emptySet(),
    val isCreatingDir: Boolean = false,
    val newDirName: String = "",
    val isUploading: Boolean = false,
    val deleteTarget: ManagedFileEntry? = null,
    val openingPath: String? = null,
    val toastMessage: FilesUiText? = null,
)

data class FilesUiText(
    val key: StringResource,
    val args: List<Any> = emptyList(),
)

/** Decoded file ready to be written to disk and opened on-device. */
data class DownloadedFile(
    val name: String,
    val mimeType: String,
    /** On-disk cache path on platforms that have a media cache (Android). */
    val cachePath: String? = null,
    /** The payload itself on platforms that keep media in memory (desktop, web). */
    val bytes: ByteArray? = null,
)

/** Map a successful [NetworkResult] to a new value; pass failures through. */
inline fun <T, R> NetworkResult<T>.map(transform: (T) -> R): NetworkResult<R> =
    when (this) {
        is NetworkResult.Success -> NetworkResult.Success(transform(this.data))
        is NetworkResult.Failure -> this
    }

class FilesViewModel(
    private val ioDispatcher: CoroutineDispatcher = AppEnvironment.current.io,
    private val source: FilesSource = FilesSourceOf(GatewayConnection.hermesApi),
    private val media: MediaStore? = null,
) :
    ViewModel(),
        ToastHost {
    private val _uiState = MutableStateFlow(FilesUiState())
    val uiState: StateFlow<FilesUiState> = _uiState.asStateFlow()

    fun load(path: String? = null) {
        safeLaunchLoad(
            ioDispatcher = ioDispatcher,
            apiCall = {
                safeApiCall(operation = "list managed files") { source.listManagedFiles(path) }
            },
            onStart = { _uiState.update { it.copy(isLoading = true, errorMessage = null) } },
            onSuccess = { data ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        currentPath = data.path,
                        parentPath = data.parent,
                        crumbs = buildCrumbs(data.path),
                        entries = data.entries,
                    )
                }
            },
            onError = { failure ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = UiFailure.fromNetwork(failure, "Failed to list files"),
                    )
                }
            },
        )
    }

    fun refresh() = load(_uiState.value.currentPath.ifBlank { null })

    fun navigateTo(entry: ManagedFileEntry) {
        if (!entry.isDirectory) return
        load(entry.path)
    }

    fun navigateUp() {
        _uiState.value.parentPath?.let { load(it) }
    }

    fun navigateToCrumb(path: String) = load(path)

    // ── Create directory ──────────────────────────────────────────────────
    fun openCreateDir() {
        _uiState.update { it.copy(isCreatingDir = true, newDirName = "") }
    }

    fun dismissCreateDir() {
        _uiState.update { it.copy(isCreatingDir = false, newDirName = "") }
    }

    fun setNewDirName(name: String) {
        _uiState.update { it.copy(newDirName = name) }
    }

    fun createDir() {
        val name = _uiState.value.newDirName.trim()
        val base = _uiState.value.currentPath
        if (name.isBlank()) {
            _uiState.update { it.copy(toastMessage = FilesUiText(Res.string.files_error_folder_name_required)) }
            return
        }
        if (name.contains("/")) {
            _uiState.update { it.copy(toastMessage = FilesUiText(Res.string.files_error_folder_name_slash)) }
            return
        }
        val target = if (base.isBlank()) name else "$base/$name"
        _uiState.update { it.copy(isCreatingDir = false, newDirName = "", isLoading = true) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "create managed directory") {
                        source.createManagedDirectory(ManagedDirectoryCreate(target))
                    }
                }
            handleActionResult(
                result,
                Res.string.files_status_folder_created,
                Res.string.files_error_create_folder,
            )
        }
    }

    // ── Upload (streaming multipart) ──────────────────────────────────────
    fun uploadFile(
        fileName: String,
        bytes: ByteArray,
        mimeType: String,
    ) {
        val base = _uiState.value.currentPath
        val target = if (base.isBlank()) fileName else "$base/$fileName"
        _uiState.update { it.copy(isUploading = true) }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "upload managed file") {
                        source.uploadManagedFileStream(
                            path = target,
                            overwrite = true,
                            fileName = fileName,
                            content = bytes,
                            mimeType = mimeType,
                        )
                    }
                }
            handleActionResult(
                result,
                Res.string.files_status_file_uploaded,
                Res.string.files_error_upload_file,
            )
        }
    }

    // ── Delete ────────────────────────────────────────────────────────────
    fun requestDelete(entry: ManagedFileEntry) {
        _uiState.update { it.copy(deleteTarget = entry) }
    }

    fun dismissDelete() {
        _uiState.update { it.copy(deleteTarget = null) }
    }

    fun confirmDelete() {
        val target = _uiState.value.deleteTarget ?: return
        _uiState.update {
            it.copy(
                deleteTarget = null,
                busyPaths = it.busyPaths + target.path,
            )
        }
        viewModelScope.launch {
            val result =
                withContext(ioDispatcher) {
                    safeApiCall(operation = "delete managed file") {
                        source.deleteManagedFile(
                            ManagedFileDelete(target.path, recursive = target.isDirectory),
                        )
                    }
                }
            val cleared =
                _uiState.value.busyPaths - target.path
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            busyPaths = cleared,
                            toastMessage = FilesUiText(Res.string.files_status_deleted, listOf(target.name)),
                        )
                    }
                    refresh()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            busyPaths = cleared,
                            toastMessage =
                                FilesUiText(
                                    Res.string.files_error_delete,
                                    listOf(result.error.message),
                                ),
                        )
                    }
                }
            }
        }
    }

    // ── Read / open (authenticated bounded stream) ──────────────────────────
    fun downloadFile(
        entry: ManagedFileEntry,
        cacheDir: String,
        onResult: (NetworkResult<DownloadedFile>) -> Unit,
    ) {
        _uiState.update { it.copy(openingPath = entry.path) }
        viewModelScope.launch {
            val result =
                when (val download = (media ?: mediaStore).fetch(entry.path, cacheDir)) {
                    is MediaResult.LocalFile ->
                        NetworkResult.Success(
                            DownloadedFile(
                                name = entry.name,
                                mimeType = download.mimeType,
                                cachePath = download.path,
                            ),
                        )

                    is MediaResult.Bytes ->
                        NetworkResult.Success(
                            DownloadedFile(
                                name = entry.name,
                                mimeType = download.mimeType,
                                bytes = download.data,
                            ),
                        )

                    MediaResult.Unauthorized -> NetworkResult.Failure(NetworkError.AuthExpired())
                    MediaResult.Forbidden ->
                        NetworkResult.Failure(NetworkError.Http(403, "File access is forbidden"))
                    MediaResult.NotFound ->
                        NetworkResult.Failure(NetworkError.Http(404, "File was not found"))
                    MediaResult.TooLarge ->
                        NetworkResult.Failure(NetworkError.Http(413, "File is too large to open on this device"))
                    is MediaResult.Failure -> {
                        val report =
                            reportUnexpectedFailure(
                                component = "files",
                                operation = "download managed file",
                                error = download.throwable,
                                severity = LogSeverity.ERROR,
                            )
                        NetworkResult.Failure(
                            NetworkError.Unknown(
                                "File download failed",
                                download.throwable,
                            ),
                            report,
                        )
                    }
                }
            _uiState.update { it.copy(openingPath = null) }
            onResult(result)
        }
    }

    private fun handleActionResult(
        result: NetworkResult<ManagedFileActionResponse>,
        successKey: StringResource,
        errorKey: StringResource,
    ) {
        when (result) {
            is NetworkResult.Success -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isUploading = false,
                        toastMessage = FilesUiText(successKey),
                    )
                }
                refresh()
            }

            is NetworkResult.Failure -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isUploading = false,
                        toastMessage =
                            FilesUiText(
                                errorKey,
                                listOf(result.error.message),
                            ),
                    )
                }
            }
        }
    }

    fun showToast(message: FilesUiText) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    /** Reset transient state on screen re-entry (issue #619 pattern). */
    fun clearTransientState() {
        _uiState.update {
            it.copy(
                errorMessage = null,
                toastMessage = null,
                isCreatingDir = false,
                newDirName = "",
                isUploading = false,
                deleteTarget = null,
            )
        }
    }

    private fun buildCrumbs(path: String): List<Pair<String, String>> {
        if (path.isBlank()) return emptyList()
        val parts = path.split("/").filter { it.isNotBlank() }
        val crumbs = mutableListOf<Pair<String, String>>()
        var acc = ""
        for (part in parts) {
            acc += "/$part"
            crumbs.add(acc to part)
        }
        return crumbs
    }
}
