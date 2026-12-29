package com.m57.hermescontrol.ui.files

import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.files_error_open_failed
import com.m57.hermescontrol.util.HermesLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FilesOpenDownloadedTest {
    private class RecordingActions : FilesActions by FilesScreenTest.NoopActions {
        var toast: FilesUiText? = null

        override fun showToast(message: FilesUiText) {
            toast = message
        }
    }

    private fun platform(result: Result<Unit>): FilesPlatform =
        object : FilesPlatform {
            override val canPickFiles = false

            override val canOpenDownloads = false

            override fun pickFile(
                mimeType: String,
                onPicked: (PickedFile) -> Unit,
                onError: (String?) -> Unit,
            ) = Unit

            override fun stagingDirectory(): String = "/tmp"

            override suspend fun openDownloaded(
                cachePath: String,
                name: String,
                mimeType: String,
            ): Result<Unit> = result

            override fun formatSize(bytes: Long): String = "$bytes B"

            override fun formatDateTime(epochMillis: Long): Pair<String, String> = "" to ""
        }

    @Test
    fun failedOpenReportsOnceAndShowsSafeMessage() =
        runTest {
            HermesLog.ring.clear()
            val actions = RecordingActions()

            openDownloadedFile(
                platform = platform(Result.failure(IllegalStateException("raw secret failure"))),
                cachePath = "/tmp/x.bin",
                name = "x.bin",
                mimeType = "application/octet-stream",
                actions = actions,
            )

            val toast = requireNotNull(actions.toast)
            assertEquals(Res.string.files_error_open_failed, toast.key)
            assertEquals(listOf("Could not open file"), toast.args)
            val records = HermesLog.records.value
            assertEquals(1, records.size)
            assertEquals("FilesScreen", records.single().component)
            assertEquals("IllegalStateException", records.single().errorType)
            assertTrue(records.single().diagnosticId != null)
            assertFalse(records.single().render().contains("raw secret failure"))
        }

    @Test
    fun cancelledOpenStaysQuiet() =
        runTest {
            HermesLog.ring.clear()
            val actions = RecordingActions()

            val thrown =
                runCatching {
                    openDownloadedFile(
                        platform = platform(Result.failure(CancellationException("cancelled"))),
                        cachePath = "/tmp/x.bin",
                        name = "x.bin",
                        mimeType = "application/octet-stream",
                        actions = actions,
                    )
                }.exceptionOrNull()

            assertTrue(thrown is CancellationException)
            assertNull(actions.toast)
            assertTrue(HermesLog.records.value.isEmpty())
        }
}
