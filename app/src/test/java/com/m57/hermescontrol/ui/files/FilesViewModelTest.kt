package com.m57.hermescontrol.ui.files

import com.m57.hermescontrol.data.model.ManagedDirectoryCreate
import com.m57.hermescontrol.data.model.ManagedFileActionResponse
import com.m57.hermescontrol.data.model.ManagedFileDelete
import com.m57.hermescontrol.data.model.ManagedFileEntry
import com.m57.hermescontrol.data.model.ManagedFilesListResponse
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.MediaResult
import com.m57.hermescontrol.data.remote.MediaStore
import com.m57.hermescontrol.data.remote.NetworkError
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.source.FilesSource
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.files_error_folder_name_required
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The media store this test drives. It answers with what the test needs and, unlike a mocked
 * module object, it belongs to the test — two of these can exist at once and neither sees the
 * other's answers.
 */
private class FakeMediaStore(
    private val result: MediaResult,
) : MediaStore {
    override fun normalizePath(raw: String): String? = raw

    override fun sha(value: String): String = value.hashCode().toString()

    override suspend fun fetch(
        path: String,
        cacheDir: String,
    ): MediaResult = result
}

/**
 * A files source that refuses to be called. These tests exercise validation and the download
 * path; constructing the view model used to reach the real gateway adapter, which needs
 * AuthManager to be initialised — a dependency these tests never asked for.
 */
private class UnusedFilesSource : FilesSource {
    override suspend fun listManagedFiles(path: String?): GatewayResponse<ManagedFilesListResponse> = error("unused")

    override suspend fun createManagedDirectory(
        body: ManagedDirectoryCreate,
    ): GatewayResponse<ManagedFileActionResponse> = error("unused")

    override suspend fun deleteManagedFile(body: ManagedFileDelete): GatewayResponse<ManagedFileActionResponse> =
        error("unused")

    override suspend fun uploadManagedFileStream(
        path: String,
        overwrite: Boolean,
        fileName: String,
        content: ByteArray,
        mimeType: String?,
    ): GatewayResponse<ManagedFileActionResponse> = error("unused")
}

@OptIn(ExperimentalCoroutinesApi::class)
class FilesViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `createDir validation emits localized message resource`() {
        val viewModel = FilesViewModel(ioDispatcher = dispatcher, source = UnusedFilesSource())

        viewModel.openCreateDir()
        viewModel.createDir()

        // After the migration to Compose Resources, the ViewModel no
        // longer holds an Android `R.string` Int — it carries the
        // generated `StringResource` key directly so the screen can
        // resolve it through `stringResource(Res.string.x)` at render
        // time. Compare keys, not resource ids.
        assertEquals(
            Res.string.files_error_folder_name_required,
            viewModel.uiState.value.toastMessage?.key,
        )
    }

    @Test
    fun `downloadFile returns authenticated gateway bytes and clears opening state`() =
        runTest(dispatcher) {
            val bytes = byteArrayOf(1, 2, 3)
            val cacheDir = File(System.getProperty("java.io.tmpdir"), "files-${System.nanoTime()}").apply { mkdirs() }
            val cached = File(cacheDir, "image.png").apply { writeBytes(bytes) }
            val media =
                FakeMediaStore(
                    MediaResult.LocalFile(name = "image.png", mimeType = "image/png", path = cached.absolutePath),
                )
            val viewModel = FilesViewModel(ioDispatcher = dispatcher, source = UnusedFilesSource(), media = media)
            var result: NetworkResult<DownloadedFile>? = null

            viewModel.downloadFile(
                ManagedFileEntry(name = "image.png", path = "/tmp/image.png"),
                cacheDir.absolutePath,
            ) { result = it }
            advanceUntilIdle()

            val downloaded = (result as NetworkResult.Success).data
            assertEquals("image.png", downloaded.name)
            assertEquals("image/png", downloaded.mimeType)
            assertArrayEquals(bytes, File(downloaded.cachePath!!).readBytes())
            assertNull(viewModel.uiState.value.openingPath)
        }

    @Test
    fun `downloadFile maps device size cap to HTTP 413`() =
        runTest(dispatcher) {
            val cacheDir = File(System.getProperty("java.io.tmpdir"), "files-${System.nanoTime()}").apply { mkdirs() }
            val viewModel =
                FilesViewModel(
                    ioDispatcher = dispatcher,
                    source = UnusedFilesSource(),
                    media = FakeMediaStore(MediaResult.TooLarge),
                )
            var result: NetworkResult<DownloadedFile>? = null

            viewModel.downloadFile(
                ManagedFileEntry(name = "large.bin", path = "/tmp/large.bin"),
                cacheDir.absolutePath,
            ) { result = it }
            advanceUntilIdle()

            val error = (result as NetworkResult.Failure).error as NetworkError.Http
            assertEquals(413, error.code)
            assertNull(viewModel.uiState.value.openingPath)
        }
}
