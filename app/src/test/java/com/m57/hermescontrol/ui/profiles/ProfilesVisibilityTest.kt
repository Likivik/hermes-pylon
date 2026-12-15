package com.m57.hermescontrol.ui.profiles

import com.m57.hermescontrol.data.model.ActiveProfileResponse
import com.m57.hermescontrol.data.model.ProfileInfo
import com.m57.hermescontrol.data.model.ProfilesResponse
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
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The screen that replaced Bots: hidden profiles, the always-visible active one, and avatars
 * fetched once per profile over the gateway socket.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfilesVisibilityTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    private fun profile(
        name: String,
        hidden: Boolean = false,
    ): ProfileInfo {
        val meta =
            if (hidden) {
                mapOf("hermes-bots" to JsonObject(mapOf("hidden" to JsonPrimitive(true))))
            } else {
                null
            }
        return ProfileInfo(name = name, ui_meta = meta)
    }

    @Test
    fun `hidden profiles are filtered out`() {
        val state =
            ProfilesUiState(
                profiles = listOf(profile("default"), profile("worker", hidden = true)),
                activeProfileName = "default",
            )
        assertEquals(listOf("default"), state.visibleProfiles.map { it.name })
        assertTrue(state.hasHiddenProfiles)
    }

    @Test
    fun `the active profile stays visible while hidden`() {
        val state =
            ProfilesUiState(
                profiles = listOf(profile("default"), profile("worker", hidden = true)),
                activeProfileName = "worker",
            )
        assertEquals(listOf("default", "worker"), state.visibleProfiles.map { it.name })
    }

    @Test
    fun `the eye reveals hidden profiles`() {
        val state =
            ProfilesUiState(
                profiles = listOf(profile("default"), profile("worker", hidden = true)),
                activeProfileName = "default",
                showHidden = true,
            )
        assertEquals(listOf("default", "worker"), state.visibleProfiles.map { it.name })
    }

    @Test
    fun `no hidden flag means no eye`() {
        val state = ProfilesUiState(profiles = listOf(profile("default")), activeProfileName = "default")
        assertFalse(state.hasHiddenProfiles)
    }

    @Test
    fun `avatars are fetched once per profile and a miss is cached`() {
        val mockApi: HermesApi = mockk(relaxed = true)
        coEvery { mockApi.getProfiles() } returns
            GatewayResponse.success(ProfilesResponse(listOf(ProfileInfo(name = "default"))))
        coEvery { mockApi.getActiveProfile() } returns
            GatewayResponse.success(ActiveProfileResponse(active = "default"))
        val calls = mutableListOf<String>()
        val viewModel =
            ProfilesViewModel(
                ioDispatcher = testDispatcher,
                api = ApiProvider { mockApi },
                rpc = { _, params ->
                    calls += params["name"] as String
                    CompletableDeferred<Any?>(mapOf("found" to false))
                },
            )

        viewModel.loadProfiles()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf("default"), calls)
        assertTrue("default" in viewModel.uiState.value.avatars)
        assertNull(viewModel.uiState.value.avatars["default"])

        viewModel.loadProfiles()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf("default"), calls, "a cached miss must not be asked again")
    }

    @Test
    fun `a found avatar is stored as its data url`() {
        val mockApi: HermesApi = mockk(relaxed = true)
        coEvery { mockApi.getProfiles() } returns
            GatewayResponse.success(ProfilesResponse(listOf(ProfileInfo(name = "default"))))
        coEvery { mockApi.getActiveProfile() } returns
            GatewayResponse.success(ActiveProfileResponse(active = "default"))
        val viewModel =
            ProfilesViewModel(
                ioDispatcher = testDispatcher,
                api = ApiProvider { mockApi },
                rpc = { _, _ ->
                    CompletableDeferred<Any?>(
                        mapOf("found" to true, "data" to "data:image/png;base64,AAAA"),
                    )
                },
            )

        viewModel.loadProfiles()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(
            "data:image/png;base64,AAAA",
            viewModel.uiState.value.avatars["default"],
        )
    }

    @Test
    fun `toggling the eye flips showHidden`() {
        val viewModel =
            ProfilesViewModel(
                ioDispatcher = testDispatcher,
                api = ApiProvider { mockk(relaxed = true) },
                rpc = { _, _ -> CompletableDeferred<Any?>(null) },
            )
        assertFalse(viewModel.uiState.value.showHidden)
        viewModel.toggleShowHidden()
        assertTrue(viewModel.uiState.value.showHidden)
        viewModel.toggleShowHidden()
        assertFalse(viewModel.uiState.value.showHidden)
    }
}
