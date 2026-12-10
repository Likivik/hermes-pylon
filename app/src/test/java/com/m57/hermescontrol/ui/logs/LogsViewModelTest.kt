package com.m57.hermescontrol.ui.logs

import com.m57.hermescontrol.data.model.LogResponse
import com.m57.hermescontrol.data.model.ManagedFileActionResponse
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.source.LogsSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList

/** One call the view model made, in the terms the screen uses. */
private data class LogRequest(
    val file: String,
    val lines: Int,
    val level: String,
    val component: String,
)

/**
 * A logs source that records what it was asked and answers from a lambda the test supplies.
 *
 * Replaces the previous approach of patching the gateway singleton: this belongs to the test, so
 * nothing outside this class is changed and the answers cannot leak into another test.
 */
private class FakeLogsSource : LogsSource {
    val requests = CopyOnWriteArrayList<LogRequest>()

    var answer: suspend (LogRequest) -> GatewayResponse<LogResponse> = {
        GatewayResponse.success(LogResponse())
    }

    override suspend fun uploadManagedFileStream(
        path: String,
        overwrite: Boolean,
        fileName: String,
        content: ByteArray,
        mimeType: String?,
    ): GatewayResponse<ManagedFileActionResponse> = error("the logs screen does not upload")

    override suspend fun getLogs(
        file: String,
        lines: Int,
        level: String,
        component: String,
    ): GatewayResponse<LogResponse> {
        val request = LogRequest(file = file, lines = lines, level = level, component = component)
        requests += request
        return answer(request)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LogsViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val source = FakeLogsSource()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = LogsViewModel(ioDispatcher = testDispatcher, source = source)

    @Test
    fun `loadLogs requests the default server filters`() =
        runBlocking {
            source.answer = { GatewayResponse.success(LogResponse(lines = listOf("default"))) }

            val viewModel = viewModel()
            viewModel.loadLogs()
            withTimeout(5_000) {
                viewModel.uiState.first { it.logs == listOf("default") }
            }

            assertEquals(
                listOf(LogRequest(file = "agent", lines = 100, level = "ALL", component = "all")),
                source.requests,
            )
            assertEquals(LogsFilters(), viewModel.uiState.value.filters)
        }

    @Test
    fun `setFilters combines choices and reloads with the latest filters`() =
        runBlocking {
            val firstRequestStarted = CompletableDeferred<Unit>()
            source.answer = { request ->
                if (request.level == "ALL") {
                    firstRequestStarted.complete(Unit)
                    awaitCancellation()
                }
                GatewayResponse.success(LogResponse(lines = listOf("filtered")))
            }

            val viewModel = viewModel()
            viewModel.loadLogs()
            withTimeout(5_000) { firstRequestStarted.await() }

            viewModel.setFilters(LogsFilters(file = "errors"))
            viewModel.setFilters(viewModel.uiState.value.filters.copy(level = "DEBUG"))
            withTimeout(5_000) {
                viewModel.uiState.first { it.logs == listOf("filtered") }
            }

            val expected = LogsFilters(file = "errors", level = "DEBUG")

            // Each setFilters reloads, so the file change alone is one request. What matters is
            // that the last request carries both choices, and that the intermediate state was not
            // requested twice. The old mock-based test could not see the middle call at all,
            // because it verified one exact signature.
            assertEquals(
                LogRequest(
                    file = expected.file,
                    lines = expected.lines,
                    level = expected.level,
                    component = expected.component,
                ),
                source.requests.last(),
            )
            assertEquals(
                1,
                source.requests.count { it.file == expected.file && it.level == expected.level },
            )
            assertEquals(expected, viewModel.uiState.value.filters)
        }

    @Test
    fun `loadLogs accepts the legacy logs response field`() =
        runBlocking {
            source.answer = { GatewayResponse.success(LogResponse(logs = listOf("legacy"))) }

            val viewModel = viewModel()
            viewModel.loadLogs()
            withTimeout(5_000) {
                viewModel.uiState.first { it.logs == listOf("legacy") }
            }

            assertEquals(listOf("legacy"), viewModel.uiState.value.logs)
        }
}
