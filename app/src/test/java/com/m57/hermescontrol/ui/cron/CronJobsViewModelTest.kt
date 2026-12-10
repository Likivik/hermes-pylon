package com.m57.hermescontrol.ui.cron

import com.m57.hermescontrol.data.model.CreateCronJobRequest
import com.m57.hermescontrol.data.model.CronJob
import com.m57.hermescontrol.data.model.UpdateCronJobRequest
import com.m57.hermescontrol.data.remote.ApiProvider
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.HermesApi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CronJobsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val mockApi = mockk<HermesApi>(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun `monitor source is mutually exclusive and no-agent clears it`() {
        val viewModel = CronJobsViewModel(ioDispatcher = dispatcher, api = ApiProvider { mockApi })
        viewModel.openNewJobDialog()
        viewModel.setMonitorMode("script")
        viewModel.updateEditorField("monitor_script", "check.sh")
        viewModel.setMonitorMode("url")
        viewModel.updateEditorField("monitor_url", "https://example.com/status")

        assertEquals("", viewModel.uiState.value.editorState.monitor_script)
        assertEquals("https://example.com/status", viewModel.uiState.value.editorState.monitor_url)

        viewModel.toggleNoAgent()
        assertTrue(viewModel.uiState.value.editorState.no_agent)
        assertEquals("off", viewModel.uiState.value.editorState.monitorMode)
        assertEquals("", viewModel.uiState.value.editorState.monitor_url)
    }

    @Test
    fun `failed monitor follow-up keeps created job and reports partial failure`() =
        runTest(dispatcher) {
            val viewModel = CronJobsViewModel(ioDispatcher = dispatcher, api = ApiProvider { mockApi })
            viewModel.openNewJobDialog()
            viewModel.updateEditorField("name", "Watch")
            viewModel.updateEditorField("schedule", "every 10m")
            viewModel.setMonitorMode("script")
            viewModel.updateEditorField("monitor_script", "check.sh")
            coEvery {
                mockApi.createCronJob(
                    any(),
                )
            } returns GatewayResponse.success(CronJob(id = "job-1", name = "Watch"))
            coEvery { mockApi.updateCronJob("job-1", any()) } returns
                GatewayResponse.error(400, "monitor rejected")

            viewModel.saveEditor()
            advanceUntilIdle()

            coVerify(exactly = 0) { mockApi.deleteCronJob(any()) }
            assertTrue(viewModel.uiState.value.editorState.isOpen)
            assertFalse(viewModel.uiState.value.editorState.isNew)
            assertEquals("job-1", viewModel.uiState.value.editorState.jobId)
            assertTrue(viewModel.uiState.value.editorState.toastMessage.orEmpty().contains("created"))
            val update = slot<UpdateCronJobRequest>()
            coVerify { mockApi.updateCronJob("job-1", capture(update)) }
            assertEquals(JsonPrimitive("check.sh"), update.captured.updates["monitor_script"])
        }

    @Test
    fun `delete requires explicit confirmation`() =
        runTest(dispatcher) {
            val viewModel = CronJobsViewModel(ioDispatcher = dispatcher, api = ApiProvider { mockApi })
            val job = CronJob(id = "job-delete", name = "Delete me")

            viewModel.requestDeleteJob(job)
            assertEquals(job, viewModel.uiState.value.deleteTarget)
            coVerify(exactly = 0) { mockApi.deleteCronJob(any()) }

            viewModel.dismissDeleteDialog()
            assertNull(viewModel.uiState.value.deleteTarget)
            viewModel.requestDeleteJob(job)
            viewModel.confirmDeleteJob()
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.deleteTarget)
            coVerify(exactly = 1) { mockApi.deleteCronJob("job-delete") }
        }

    @Test
    fun `new job with run continuity sends self context`() =
        runTest(dispatcher) {
            val viewModel = CronJobsViewModel(ioDispatcher = dispatcher, api = ApiProvider { mockApi })
            viewModel.openNewJobDialog()
            viewModel.updateEditorField("name", "Daily digest")
            viewModel.updateEditorField("schedule", "every 1d")
            viewModel.toggleRunContinuity()
            coEvery { mockApi.createCronJob(any()) } returns
                GatewayResponse.success(CronJob(id = "job-continuity", name = "Daily digest"))
            coEvery { mockApi.getCronJobs() } returns GatewayResponse.success(emptyList())

            viewModel.saveEditor()
            advanceUntilIdle()

            val request = slot<CreateCronJobRequest>()
            coVerify(exactly = 1) { mockApi.createCronJob(capture(request)) }
            assertEquals(listOf("self"), request.captured.context_from)
        }

    @Test
    fun `editing continuity preserves non-self context sources`() =
        runTest(dispatcher) {
            val viewModel = CronJobsViewModel(ioDispatcher = dispatcher, api = ApiProvider { mockApi })
            coEvery { mockApi.getCronJob("job-context") } returns
                GatewayResponse.success(
                    CronJob(
                        id = "job-context",
                        name = "Digest",
                        schedule = JsonPrimitive("every 1d"),
                        context_from = listOf("project", "self"),
                    ),
                )
            coEvery { mockApi.updateCronJob("job-context", any()) } returns
                GatewayResponse.success(CronJob(id = "job-context", name = "Digest"))
            coEvery { mockApi.getCronJobs() } returns GatewayResponse.success(emptyList())

            viewModel.openEditJobDialog("job-context")
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.editorState.runContinuity)

            viewModel.toggleRunContinuity()
            viewModel.saveEditor()
            advanceUntilIdle()

            val request = slot<UpdateCronJobRequest>()
            coVerify { mockApi.updateCronJob("job-context", capture(request)) }
            assertEquals(
                JsonArray(listOf(JsonPrimitive("project"))),
                request.captured.updates["context_from"],
            )
        }

    @Test
    fun `editing unrelated fields retains non-self context sources`() =
        runTest(dispatcher) {
            val viewModel = CronJobsViewModel(ioDispatcher = dispatcher, api = ApiProvider { mockApi })
            coEvery { mockApi.getCronJob("job-external-context") } returns
                GatewayResponse.success(
                    CronJob(
                        id = "job-external-context",
                        name = "Digest",
                        schedule = JsonPrimitive("every 1d"),
                        context_from = listOf("project"),
                    ),
                )
            coEvery { mockApi.updateCronJob("job-external-context", any()) } returns
                GatewayResponse.success(CronJob(id = "job-external-context", name = "Digest"))
            coEvery { mockApi.getCronJobs() } returns GatewayResponse.success(emptyList())

            viewModel.openEditJobDialog("job-external-context")
            advanceUntilIdle()
            viewModel.updateEditorField("name", "Renamed digest")
            viewModel.saveEditor()
            advanceUntilIdle()

            val request = slot<UpdateCronJobRequest>()
            coVerify { mockApi.updateCronJob("job-external-context", capture(request)) }
            assertEquals(
                JsonArray(listOf(JsonPrimitive("project"))),
                request.captured.updates["context_from"],
            )
        }
}
