package com.m57.hermescontrol.ui.gateway

import com.m57.hermescontrol.data.model.ActionStatusResponse
import com.m57.hermescontrol.data.model.MemoryPressureStatus
import com.m57.hermescontrol.data.model.StatusResponse
import com.m57.hermescontrol.data.remote.ApiProvider
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.HermesApi
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GatewayViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var mockApi: HermesApi

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        mockApi = mockk()
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun `loadStatus success updates state with status data`() =
        runTest {
            val mockResponse = StatusResponse(version = "test")
            coEvery { mockApi.getStatus() } returns GatewayResponse.success(mockResponse)

            val viewModel = GatewayViewModel(ioDispatcher = testDispatcher, api = ApiProvider { mockApi })

            // Before calling, status should be null
            assertNull(viewModel.uiState.value.status)
            assertFalse(viewModel.uiState.value.isLoading)

            viewModel.loadStatus()

            // Assert loading state (before coroutine executes)
            assertTrue(viewModel.uiState.value.isLoading)
            assertNull(viewModel.uiState.value.error)

            testDispatcher.scheduler.advanceUntilIdle()

            // Assert final state
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(mockResponse, viewModel.uiState.value.status)
            assertNull(viewModel.uiState.value.error)
        }

    @Test
    fun `loadStatus error updates state with error message`() =
        runTest {
            coEvery { mockApi.getStatus() } returns GatewayResponse.error(500, "Server Error")

            val viewModel = GatewayViewModel(ioDispatcher = testDispatcher, api = ApiProvider { mockApi })

            viewModel.loadStatus()
            assertTrue(viewModel.uiState.value.isLoading)

            testDispatcher.scheduler.advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isLoading)
            assertNull(viewModel.uiState.value.status)
            val failure = viewModel.uiState.value.error
            assertEquals("Failed to load status", failure?.message)
            assertTrue(failure?.diagnosticId != null)
        }

    @Test
    fun `loadStatus network exception updates state with error message`() =
        runTest {
            coEvery { mockApi.getStatus() } throws RuntimeException("Network timeout")

            val viewModel = GatewayViewModel(ioDispatcher = testDispatcher, api = ApiProvider { mockApi })

            viewModel.loadStatus()

            testDispatcher.scheduler.advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isLoading)
            assertNull(viewModel.uiState.value.status)
            val failure = viewModel.uiState.value.error
            assertEquals("Failed to load status", failure?.message)
            assertTrue(failure?.diagnosticId != null)
        }

    @Test
    fun `profile change clears stale pressure`() =
        runTest {
            coEvery { mockApi.getStatus() } returns
                GatewayResponse.success(StatusResponse(memory = MemoryPressureStatus("critical"))) andThen
                GatewayResponse.success(StatusResponse())
            val viewModel = GatewayViewModel(ioDispatcher = testDispatcher, api = ApiProvider { mockApi })
            viewModel.onProfileChanged("old")
            advanceUntilIdle()
            assertEquals("critical", viewModel.uiState.value.status?.memory?.pressure)
            viewModel.onProfileChanged("new")
            assertNull(viewModel.uiState.value.status)
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.status?.memory)
        }

    @Test
    fun `newer same-profile refresh wins over older response`() =
        runTest {
            val firstStarted = CompletableDeferred<Unit>()
            val firstResult = CompletableDeferred<GatewayResponse<StatusResponse>>()
            var callCount = 0
            coEvery { mockApi.getStatus() } coAnswers {
                callCount += 1
                if (callCount == 1) {
                    firstStarted.complete(Unit)
                    firstResult.await()
                } else {
                    GatewayResponse.success(StatusResponse())
                }
            }
            val viewModel = GatewayViewModel(ioDispatcher = testDispatcher, api = ApiProvider { mockApi })
            viewModel.onProfileChanged("profile")
            runCurrent()
            firstStarted.await()
            viewModel.loadStatus()
            runCurrent()
            firstResult.complete(GatewayResponse.success(StatusResponse(memory = MemoryPressureStatus("critical"))))
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.status?.memory)
        }

    @Test
    fun `unknown sample preserves previous actionable pressure`() =
        runTest {
            coEvery { mockApi.getStatus() } returns
                GatewayResponse.success(StatusResponse(memory = MemoryPressureStatus("critical"))) andThen
                GatewayResponse.success(StatusResponse(memory = MemoryPressureStatus("unknown")))
            val viewModel = GatewayViewModel(ioDispatcher = testDispatcher, api = ApiProvider { mockApi })
            viewModel.onProfileChanged("profile")
            advanceUntilIdle()
            viewModel.loadStatus()
            advanceUntilIdle()

            assertEquals("critical", viewModel.uiState.value.status?.memory?.pressure)
        }

    @Test
    fun `profile change fences old action transport and completion`() =
        runTest {
            val oldApi = mockApi
            val newApi = mockk<HermesApi>()
            val oldActionStarted = CompletableDeferred<Unit>()
            val oldActionResult = CompletableDeferred<GatewayResponse<Unit>>()
            coEvery { oldApi.getStatus() } returns GatewayResponse.success(StatusResponse())
            coEvery { oldApi.startGateway() } coAnswers {
                oldActionStarted.complete(Unit)
                oldActionResult.await()
            }
            coEvery { newApi.getStatus() } returns GatewayResponse.success(StatusResponse())
            coEvery { newApi.startGateway() } returns GatewayResponse.success(Unit)
            // The action is not finished when the request returns: the lifecycle polls the job's
            // log until it stops, so the fake must have a terminal status.
            coEvery { newApi.getActionStatus(any(), any()) } returns
                GatewayResponse.success(ActionStatusResponse(running = false, exit_code = 0))
            coEvery { oldApi.getActionStatus(any(), any()) } returns
                GatewayResponse.success(ActionStatusResponse(running = true, exit_code = null))

            val viewModel = GatewayViewModel(ioDispatcher = testDispatcher, api = ApiProvider { mockApi })
            viewModel.onProfileChanged("old")
            advanceUntilIdle()
            viewModel.startGateway()
            runCurrent()
            oldActionStarted.await()
            mockApi = newApi
            viewModel.onProfileChanged("new")
            runCurrent()
            viewModel.startGateway()
            runCurrent()
            oldActionResult.complete(GatewayResponse.error(500, "stale"))
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.error)
            // The wording is now produced once, by GatewayOutcome.message(); the point of this test
            // is which result lands, not the exact phrase.
            assertEquals("Gateway started", viewModel.uiState.value.toastMessage)
            assertFalse(viewModel.uiState.value.isActionRunning)
        }
}
