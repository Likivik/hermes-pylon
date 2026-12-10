package com.m57.hermescontrol.ui.connect

import com.m57.hermescontrol.data.config.GatewayInstance
import com.m57.hermescontrol.data.local.InMemoryAuthStore
import com.m57.hermescontrol.data.model.StatusResponse
import com.m57.hermescontrol.data.remote.CleartextPolicy
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.HermesApi
import com.m57.hermescontrol.data.remote.ServerEndpoint
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.connect_error_401
import com.m57.hermescontrol.generated.resources.connect_error_403
import com.m57.hermescontrol.generated.resources.connect_error_connection_failed
import com.m57.hermescontrol.generated.resources.connect_error_http_code
import com.m57.hermescontrol.generated.resources.connect_error_refused
import com.m57.hermescontrol.generated.resources.connect_error_timeout
import com.m57.hermescontrol.generated.resources.connect_error_token_required
import com.m57.hermescontrol.generated.resources.connect_error_url_invalid
import com.m57.hermescontrol.ui.common.FakeStringResolver
import io.mockk.*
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
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var mockApiService: HermesApi
    private lateinit var rebuildConnection: () -> Unit
    private lateinit var auth: InMemoryAuthStore
    private lateinit var resolver: FakeStringResolver

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val testMainDispatcher = Dispatchers.Main
        mockkStatic(Dispatchers::class)
        every { Dispatchers.IO } returns testDispatcher
        every { Dispatchers.Main } returns testMainDispatcher

        mockkStatic(android.util.Base64::class)
        mockkStatic(android.net.Uri::class)

        // Default Uri mock — returns null for all query params (pairing string parsing fails by default)
        val mockUri = mockk<android.net.Uri>(relaxed = true)
        every { android.net.Uri.parse(any()) } returns mockUri

        mockApiService = mockk()
        rebuildConnection = mockk(relaxed = true)
        auth =
            InMemoryAuthStore().apply {
                setBaseUrl("https://127.0.0.1:9119/")
                setToken("")
                // token auth, not ticket auth: a blank token is then an error rather than a pair attempt
                setWsAuthParam("token")
            }

        // The ViewModel no longer talks to `mockApp.getString(R.string.x)` —
        // it asks the injected `StringResolver` for each key. The strings
        // here are exactly what the old `R.string.x` mocks returned, so
        // assertions against `state.errorMessage` still hold.
        resolver =
            FakeStringResolver().apply {
                stub(Res.string.connect_error_token_required, "Token is required")
                stub(Res.string.connect_error_url_invalid, "URL is invalid")
                stub(Res.string.connect_error_401, "Invalid token (401 Unauthorized)")
                stub(Res.string.connect_error_403, "Access denied (403 Forbidden)")
                // The pre-formatted strings the ViewModel expects back from
                // the resolver (it stops applying %1\$d / %1\$s itself
                // because `resolver.get` already ran substitution at
                // `Context.getString`-time in the old code path). The
                // FakeStringResolver returns its stub verbatim, so we
                // hardcode the final value.
                stub(Res.string.connect_error_http_code, "Server returned HTTP 500")
                stub(Res.string.connect_error_refused, "Connection refused – is Hermes running?")
                stub(Res.string.connect_error_timeout, "Connection timed out")
                stub(
                    Res.string.connect_error_connection_failed,
                    "Connection failed: Something went wrong",
                )
            }
    }

    private fun createViewModel(): ConnectViewModel =
        ConnectViewModel(
            resolver = resolver,
            ioDispatcher = testDispatcher,
            source = com.m57.hermescontrol.data.remote.source.DefaultGatewayStatus(mockApiService),
            rebuildConnection = rebuildConnection,
            probeFactory = { _, _ -> mockApiService },
            store = auth,
        )

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun testInitialLoadingFromAuthManager() {
        auth.setToken("saved-token")
        auth.setBaseUrl("http://hermes.local:8888/")

        val viewModel = createViewModel()
        val state = viewModel.uiState.value

        assertEquals("saved-token", state.token)
        assertEquals("http://hermes.local:8888/", state.baseUrl)
        assertFalse(state.isConnecting)
        assertFalse(state.connectionSuccess)
        assertNull(state.errorMessage)
    }

    @Test
    fun testOnTokenChange() {
        val viewModel = createViewModel()
        viewModel.onTokenChange("  new-token  ")
        assertEquals("new-token", viewModel.uiState.value.token)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun `credential edit clears pressure returned by successful connect`() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("valid-token")
            coEvery { mockApiService.getStatus() } returns
                GatewayResponse.success(
                    StatusResponse(
                        memory = com.m57.hermescontrol.data.model.MemoryPressureStatus("critical"),
                    ),
                )
            viewModel.connect()
            advanceUntilIdle()
            assertEquals("critical", viewModel.uiState.value.status?.memory?.pressure)
            viewModel.onTokenChange("different-token")
            assertNull(viewModel.uiState.value.status)
        }

    @Test
    fun `newer status probe wins for unchanged profile fingerprint`() =
        runTest {
            val profile =
                GatewayInstance(
                    id = "profile",
                    name = "Profile",
                    baseUrl = "https://127.0.0.1:9119/",
                    wsAuthParam = "token",
                )
            val firstStarted = CompletableDeferred<Unit>()
            val firstResult = CompletableDeferred<GatewayResponse<StatusResponse>>()
            var callCount = 0
            auth.saveGatewayInstances(listOf(profile))
            auth.setSelectedProfileId("profile")
            auth.setProfileToken("profile", "profile-token")
            auth.setToken("profile-token")
            coEvery { mockApiService.getStatus() } coAnswers {
                callCount += 1
                if (callCount == 1) {
                    firstStarted.complete(Unit)
                    firstResult.await()
                } else {
                    GatewayResponse.success(StatusResponse())
                }
            }

            val viewModel = createViewModel()
            runCurrent()
            firstStarted.await()
            viewModel.loadStatus()
            runCurrent()
            firstResult.complete(
                GatewayResponse.success(
                    StatusResponse(
                        memory = com.m57.hermescontrol.data.model.MemoryPressureStatus("critical"),
                    ),
                ),
            )
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.status)
        }

    @Test
    fun `credential edit prevents stale connect response from restoring pressure`() =
        runTest {
            val response = CompletableDeferred<GatewayResponse<StatusResponse>>()
            coEvery { mockApiService.getStatus() } coAnswers { response.await() }
            val viewModel = createViewModel()
            viewModel.onTokenChange("old-token")
            viewModel.connect()
            runCurrent()
            viewModel.onTokenChange("new-token")
            response.complete(
                GatewayResponse.success(
                    StatusResponse(
                        memory = com.m57.hermescontrol.data.model.MemoryPressureStatus("critical"),
                    ),
                ),
            )
            advanceUntilIdle()

            assertEquals("new-token", viewModel.uiState.value.token)
            assertFalse(viewModel.uiState.value.connectionSuccess)
            assertNull(viewModel.uiState.value.status)
            // the stale probe must not have written its token
            assertNotEquals("old-token", auth.getToken())
        }

    @Test
    fun testConnect_blankToken_showsError() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("")
            viewModel.connect()
            advanceUntilIdle()
            assertEquals("Token is required", viewModel.uiState.value.errorMessage)
        }

    @Test
    fun testConnect_invalidUrl_showsError() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("valid-token")

            viewModel.onBaseUrlChange("https://127.0.0.1:65536/")
            viewModel.connect()
            advanceUntilIdle()
            assertEquals("URL is invalid", viewModel.uiState.value.errorMessage)

            viewModel.onBaseUrlChange("not-a-url")
            viewModel.connect()
            advanceUntilIdle()
            assertEquals("URL is invalid", viewModel.uiState.value.errorMessage)
        }

    @Test
    fun testConnect_success() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("valid-token")
            viewModel.onBaseUrlChange("https://127.0.0.1:9119/")

            val mockResponse = mockk<GatewayResponse<StatusResponse>>()
            every { mockResponse.isSuccessful } returns true
            every { mockResponse.body() } returns
                StatusResponse(
                    version = "1.0",
                    gateway_running = true,
                    active_sessions = 1,
                    auth_required = false,
                    gateway_platforms = emptyMap(),
                )
            coEvery { mockApiService.getStatus() } returns mockResponse

            viewModel.connect()

            assertTrue(viewModel.uiState.value.isConnecting)

            advanceUntilIdle()

            assertEquals("valid-token", auth.getToken())
            assertEquals("https://127.0.0.1:9119/", auth.getBaseUrl())
            assertNull(auth.getSessionCookie())
            assertEquals("token", auth.getWsAuthParam())
            verify { rebuildConnection() }

            val state = viewModel.uiState.value
            assertFalse(state.isConnecting)
            assertTrue(state.connectionSuccess)
            assertNull(state.errorMessage)
        }

    @Test
    fun testConnect_failure_unauthorized() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("invalid-token")
            viewModel.onBaseUrlChange("https://127.0.0.1:9119/")

            val mockResponse = mockk<GatewayResponse<StatusResponse>>()
            every { mockResponse.isSuccessful } returns false
            every { mockResponse.code } returns 401
            coEvery { mockApiService.getStatus() } returns mockResponse

            viewModel.connect()
            advanceUntilIdle()

            assertNull(auth.getToken())

            val state = viewModel.uiState.value
            assertFalse(state.isConnecting)
            assertFalse(state.connectionSuccess)
            assertEquals("Invalid token (401 Unauthorized)", state.errorMessage)
        }

    @Test
    fun testConnect_failure_unauthorized_clearsProfileToken() =
        runTest {
            auth.setSelectedProfileId("prof-1")

            val viewModel = createViewModel()
            viewModel.onTokenChange("invalid-token")
            viewModel.onBaseUrlChange("https://127.0.0.1:9119/")

            val mockResponse = mockk<GatewayResponse<StatusResponse>>()
            every { mockResponse.isSuccessful } returns false
            every { mockResponse.code } returns 401
            coEvery { mockApiService.getStatus() } returns mockResponse

            viewModel.connect()
            advanceUntilIdle()

            assertNull(auth.getToken())
            assertNull(auth.getProfileToken("prof-1"))

            val state = viewModel.uiState.value
            assertFalse(state.isConnecting)
            assertFalse(state.connectionSuccess)
            assertEquals("Invalid token (401 Unauthorized)", state.errorMessage)
        }

    @Test
    fun testConnect_failure_forbidden() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("invalid-token")
            viewModel.onBaseUrlChange("https://127.0.0.1:9119/")

            val mockResponse = mockk<GatewayResponse<StatusResponse>>()
            every { mockResponse.isSuccessful } returns false
            every { mockResponse.code } returns 403
            coEvery { mockApiService.getStatus() } returns mockResponse

            viewModel.connect()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isConnecting)
            assertFalse(state.connectionSuccess)
            assertEquals("Access denied (403 Forbidden)", state.errorMessage)
        }

    @Test
    fun testConnect_failure_otherHttpCode() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("token")
            viewModel.onBaseUrlChange("https://127.0.0.1:9119/")

            val mockResponse = mockk<GatewayResponse<StatusResponse>>()
            every { mockResponse.isSuccessful } returns false
            every { mockResponse.code } returns 500
            coEvery { mockApiService.getStatus() } returns mockResponse

            viewModel.connect()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isConnecting)
            assertFalse(state.connectionSuccess)
            assertEquals("Server returned HTTP 500", state.errorMessage)
        }

    @Test
    fun testConnect_exception_connectionRefused() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("token")
            viewModel.onBaseUrlChange("https://127.0.0.1:9119/")

            coEvery { mockApiService.getStatus() } throws Exception("Connection refused")

            viewModel.connect()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isConnecting)
            assertFalse(state.connectionSuccess)
            assertEquals("Connection refused – is Hermes running?", state.errorMessage)
        }

    @Test
    fun testConnect_exception_timeout() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("token")
            viewModel.onBaseUrlChange("https://127.0.0.1:9119/")

            coEvery { mockApiService.getStatus() } throws Exception("timeout exception")

            viewModel.connect()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isConnecting)
            assertFalse(state.connectionSuccess)
            assertEquals("Connection timed out", state.errorMessage)
        }

    @Test
    fun testConnect_exception_unknown() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("token")
            viewModel.onBaseUrlChange("https://127.0.0.1:9119/")

            coEvery { mockApiService.getStatus() } throws Exception("Something went wrong")

            viewModel.connect()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isConnecting)
            assertFalse(state.connectionSuccess)
            assertEquals("Connection failed: Something went wrong", state.errorMessage)
        }

    @Test
    fun testSelectProfile_updatesState() {
        val profile =
            GatewayInstance(
                id = "test-id",
                name = "Test Profile",
                baseUrl = "https://192.168.1.100:8080/",
            )
        auth.setProfileToken("test-id", "profile-token")

        val viewModel = createViewModel()
        viewModel.selectGateway(profile)

        val state = viewModel.uiState.value
        assertEquals("Test Profile", state.profileName)
        assertEquals("https://192.168.1.100:8080/", state.baseUrl)
        assertEquals("profile-token", state.token)
        assertEquals(profile, state.selectedProfile)

        assertEquals("test-id", auth.getSelectedProfileId())
    }

    @Test
    fun testConnect_saveProfile_savesAndSelects() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("valid-token")
            viewModel.onBaseUrlChange("https://127.0.0.1:9119/")
            viewModel.onProfileNameChange("New Profile")
            viewModel.onSaveProfileChange(true)

            val mockResponse = mockk<GatewayResponse<StatusResponse>>()
            every { mockResponse.isSuccessful } returns true
            every { mockResponse.body() } returns
                StatusResponse(
                    version = "1.0",
                    gateway_running = true,
                    active_sessions = 1,
                    auth_required = false,
                    gateway_platforms = emptyMap(),
                )
            coEvery { mockApiService.getStatus() } returns mockResponse

            viewModel.connect()
            advanceUntilIdle()

            val savedProfile = auth.getGatewayInstances().single()
            assertEquals("New Profile", savedProfile.name)
            assertEquals("https://127.0.0.1:9119/", savedProfile.baseUrl)
            assertEquals("token", savedProfile.wsAuthParam)
            assertEquals(savedProfile.id, auth.getSelectedProfileId())
            verify { rebuildConnection() }

            val state = viewModel.uiState.value
            assertTrue(state.connectionSuccess)
        }

    // ── Profile edge cases ─────────────────────────────────────────────

    @Test
    fun testLoadSavedValues_withProfiles_loadsSelected() {
        val profile =
            GatewayInstance(
                id = "prof-1",
                name = "Work",
                baseUrl = "https://10.0.0.1:9119/",
            )
        auth.setToken("")
        auth.setBaseUrl("https://127.0.0.1:9119/")
        auth.saveGatewayInstances(listOf(profile))
        auth.setSelectedProfileId("prof-1")

        val viewModel = createViewModel()
        val state = viewModel.uiState.value

        assertEquals("Work", state.profileName)
        assertEquals("https://10.0.0.1:9119/", state.baseUrl)
        assertEquals(profile, state.selectedProfile)
        assertEquals(1, state.profiles.size)
    }

    @Test
    fun testLoadSavedValues_withStaleSelectedId_fallsBackToDefaults() {
        val profile =
            GatewayInstance(
                id = "prof-1",
                name = "Work",
                baseUrl = "https://10.0.0.1:9119/",
            )
        auth.saveGatewayInstances(listOf(profile))
        auth.setSelectedProfileId("nonexistent-id")
        auth.setBaseUrl("https://127.0.0.1:9119/")

        val viewModel = createViewModel()
        val state = viewModel.uiState.value

        assertNull(state.selectedProfile)
        assertEquals("", state.profileName)
        assertEquals("https://127.0.0.1:9119/", state.baseUrl)
    }

    @Test
    fun testSelectProfile_withoutToken_usesEmptyString() {
        auth.setProfileToken("prof-2", null)

        val profile =
            GatewayInstance(
                id = "prof-2",
                name = "NoToken",
                baseUrl = "http://10.0.0.2:9220/",
            )
        val viewModel = createViewModel()
        viewModel.selectGateway(profile)

        assertEquals("", viewModel.uiState.value.token)
        assertEquals("NoToken", viewModel.uiState.value.profileName)
    }

    @Test
    fun testConnect_withoutSaveProfile_persistsToDefaultProfile() =
        runTest {
            val viewModel = createViewModel()
            viewModel.onTokenChange("standalone-token")
            viewModel.onBaseUrlChange("http://10.0.0.1:9119/")
            viewModel.onSaveProfileChange(false)

            val mockResponse = mockk<GatewayResponse<StatusResponse>>()
            every { mockResponse.isSuccessful } returns true
            every { mockResponse.body() } returns
                StatusResponse(
                    version = "1.0",
                    gateway_running = true,
                    active_sessions = 0,
                    auth_required = false,
                    gateway_platforms = emptyMap(),
                )
            coEvery { mockApiService.getStatus() } returns mockResponse

            viewModel.connect()
            advanceUntilIdle()

            assertEquals("standalone-token", auth.getToken())
            assertEquals("http://10.0.0.1:9119/", auth.getBaseUrl())
            // saving was off, so no named profile must appear
            assertTrue(auth.getGatewayInstances().isEmpty())
        }

    @Test
    fun testOnProfileNameChange_updatesState() {
        val viewModel = createViewModel()
        viewModel.onProfileNameChange("My Profile")
        assertEquals("My Profile", viewModel.uiState.value.profileName)
    }

    @Test
    fun testOnSaveProfileChange_togglesFlag() {
        val viewModel = createViewModel()
        assertFalse(viewModel.uiState.value.saveProfile)
        viewModel.onSaveProfileChange(true)
        assertTrue(viewModel.uiState.value.saveProfile)
        viewModel.onSaveProfileChange(false)
        assertFalse(viewModel.uiState.value.saveProfile)
    }

    @Test
    fun testMultipleProfiles_loadedOnInit() {
        val profiles =
            listOf(
                GatewayInstance("a", "Alpha", baseUrl = "http://10.0.0.1:9119/"),
                GatewayInstance("b", "Beta", baseUrl = "http://10.0.0.2:9220/"),
            )
        auth.saveGatewayInstances(profiles)
        auth.setSelectedProfileId(null)

        val viewModel = createViewModel()
        assertEquals(2, viewModel.uiState.value.profiles.size)
        assertEquals(
            "Alpha",
            viewModel.uiState.value.profiles[0]
                .name,
        )
        assertEquals(
            "Beta",
            viewModel.uiState.value.profiles[1]
                .name,
        )
    }
}
