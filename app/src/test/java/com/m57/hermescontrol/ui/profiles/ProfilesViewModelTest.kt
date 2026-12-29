package com.m57.hermescontrol.ui.profiles

import com.m57.hermescontrol.data.model.ActiveProfileResponse
import com.m57.hermescontrol.data.model.CreateProfileRequest
import com.m57.hermescontrol.data.model.ProfileInfo
import com.m57.hermescontrol.data.model.ProfilesResponse
import com.m57.hermescontrol.data.model.Skill
import com.m57.hermescontrol.data.remote.ApiProvider
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.HermesApi
import com.m57.hermescontrol.util.HermesLog
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfilesViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var mockApi: HermesApi

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockApi = mockk(relaxed = true)
        coEvery { mockApi.getProfiles() } returns
            GatewayResponse.success(
                ProfilesResponse(
                    listOf(ProfileInfo(name = "default", is_default = true)),
                ),
            )
        coEvery { mockApi.getActiveProfile() } returns
            GatewayResponse.success(ActiveProfileResponse(active = "default"))
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun `cancelled profile load reports nothing`() {
        coEvery { mockApi.getProfiles() } coAnswers { throw CancellationException("cancelled") }
        HermesLog.ring.clear()
        val viewModel = ProfilesViewModel(ioDispatcher = testDispatcher, api = ApiProvider { mockApi })

        viewModel.loadProfiles()
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(viewModel.uiState.value.error)
        assertTrue(HermesLog.records.value.isEmpty())
    }

    @Test
    fun `cancelled builder load reports nothing`() {
        coEvery { mockApi.getModelOptions(any(), any()) } coAnswers {
            throw CancellationException("cancelled")
        }
        coEvery { mockApi.getSkills() } returns GatewayResponse.success(emptyList<Skill>())
        HermesLog.ring.clear()
        val viewModel = ProfilesViewModel(ioDispatcher = testDispatcher, api = ApiProvider { mockApi })

        viewModel.loadBuilderData()
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(viewModel.uiState.value.error)
        assertTrue(HermesLog.records.value.isEmpty())
    }

    @Test
    fun `clone success uses create endpoint with source and reloads`() {
        coEvery { mockApi.createProfile(any()) } returns GatewayResponse.success(Unit)
        val viewModel = ProfilesViewModel(ioDispatcher = testDispatcher, api = ApiProvider { mockApi })

        viewModel.cloneProfile("default", "dev-copy")
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify {
            mockApi.createProfile(
                CreateProfileRequest(
                    name = "dev-copy",
                    clone_from = "default",
                ),
            )
        }
        coVerify { mockApi.getProfiles() }
        assertTrue(
            viewModel.uiState.value.toastMessage.orEmpty()
                .contains("cloned successfully"),
        )
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `clone failure surfaces error and clears loading`() {
        coEvery { mockApi.createProfile(any()) } returns
            GatewayResponse.error(400, "{}")
        val viewModel = ProfilesViewModel(ioDispatcher = testDispatcher, api = ApiProvider { mockApi })

        viewModel.cloneProfile("default", "dev-copy")
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(
            viewModel.uiState.value.toastMessage.orEmpty()
                .contains("Failed to clone profile"),
        )
        assertFalse(viewModel.uiState.value.isLoading)
    }
}
