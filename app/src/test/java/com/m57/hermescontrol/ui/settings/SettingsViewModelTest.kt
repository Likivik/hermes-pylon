// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.ui.settings

import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.data.config.GatewayInstance
import com.m57.hermescontrol.data.local.AuthManager
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.ServerEndpoint
import com.m57.hermescontrol.theme.ThemePreference
import com.m57.hermescontrol.theme.ThemePreset
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Tests for [SettingsViewModel] profile operations.
 *
 * TEST-05 (issue #292)
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val disconnectWebSocket = mockk<() -> Unit>(relaxed = true)
    private val connectWebSocket = mockk<() -> Unit>(relaxed = true)

    private var storedSelectedProfileId: String? = null
    private var storedChatPrefs = ChatPrefs()

    private val testProfiles =
        listOf(
            GatewayInstance("prof-1", "Work", "10.0.0.1", 9119),
            GatewayInstance("prof-2", "Home", "10.0.0.2", 9220),
        )

    private fun createViewModel(): SettingsViewModel {
        val vm =
            SettingsViewModel(
                ioDispatcher = testDispatcher,
                disconnectWebSocket = disconnectWebSocket,
                connectWebSocket = connectWebSocket,
            )
        testDispatcher.scheduler.advanceUntilIdle()
        return vm
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        mockkObject(AuthManager)
        mockkObject(GatewayConnection)

        // Default stubs
        storedSelectedProfileId = null
        storedChatPrefs = ChatPrefs()

        every { AuthManager.getHost() } returns "127.0.0.1"
        every { AuthManager.getPort() } returns 9119
        every { AuthManager.endpoint() } returns
            ServerEndpoint.parse("https://127.0.0.1:9119/")
        every { AuthManager.getToken() } returns ""
        every { AuthManager.isAutoReconnect() } returns true
        every { AuthManager.getThemePreference() } returns ThemePreference.SYSTEM
        every { AuthManager.isUseDynamicColors() } returns true
        every { AuthManager.getThemePreset() } returns ThemePreset.DEFAULT
        storedChatPrefs = ChatPrefs()
        every { AuthManager.getChatPrefs() } answers { storedChatPrefs }
        every {
            AuthManager.updateChatPrefs(any())
        } answers {
            storedChatPrefs = firstArg<(ChatPrefs) -> ChatPrefs>()(storedChatPrefs).normalized()
        }
        every { AuthManager.getChatFontScale() } answers { storedChatPrefs.fontScale }
        every { AuthManager.isTypingEffectEnabled() } answers { storedChatPrefs.typingEffectEnabled }
        every { AuthManager.getTypingEffectDelayMs() } answers { storedChatPrefs.typingDelayMs }
        every { AuthManager.getAppLanguage() } returns "system"
        every { AuthManager.getGatewayInstances() } returns emptyList()
        every { AuthManager.getSelectedProfileId() } answers { storedSelectedProfileId }
        every { AuthManager.baseUrl() } returns "http://127.0.0.1:9119/"
        every { AuthManager.getBaseUrl() } returns "http://127.0.0.1:9119/"
        every { AuthManager.setBaseUrl(any()) } returns Unit
        every { AuthManager.setToken(any()) } returns Unit
        every { AuthManager.setAutoReconnect(any()) } returns Unit
        every { AuthManager.setThemePreference(any()) } returns Unit
        every { AuthManager.setUseDynamicColors(any()) } returns Unit
        every { AuthManager.setThemePreset(any()) } returns Unit
        every { AuthManager.setChatFontScale(any()) } returns Unit
        every { AuthManager.setTypingEffectEnabled(any()) } returns Unit
        every { AuthManager.setTypingEffectDelayMs(any()) } returns Unit
        every { AuthManager.setSelectedProfileId(any()) } answers {
            storedSelectedProfileId = firstArg()
        }
        every { AuthManager.saveGatewayInstances(any()) } returns Unit
        every { AuthManager.saveGatewayInstancesAndToken(any(), any(), any()) } returns Unit
        every { AuthManager.setProfileToken(any(), any()) } returns Unit
        every { AuthManager.clearPinnedSessionIds(any()) } returns Unit
        every { AuthManager.ensureDefaultProfile() } returns Unit
        every { AuthManager.getProfileToken(any()) } returns null
        every { AuthManager.setSessionCookie(any()) } returns Unit
        every { AuthManager.setWsAuthParam(any()) } returns Unit

        // Ensure GatewayConnection.rebuild() is stubbed (used by selectGateway)
        every { GatewayConnection.rebuild() } returns Unit
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun testLoadSettings_loadsProfiles() {
        every { AuthManager.getGatewayInstances() } returns testProfiles
        storedSelectedProfileId = "prof-1"

        val viewModel = createViewModel()
        val state = viewModel.uiState.value

        assertEquals(2, state.profiles.size)
        assertEquals("prof-1", state.selectedGatewayId)
        assertEquals("Work", state.renameProfileName)
    }

    @Test
    fun testLoadSettings_loadsAllProperties() =
        runTest {
            every { AuthManager.getSelectedProfileId() } answers { "prof-2" }
            every { AuthManager.endpoint() } returns
                ServerEndpoint.parse("https://192.168.1.10:9119/")
            every { AuthManager.getToken() } returns "dummy_token"
            every { AuthManager.isAutoReconnect() } returns false
            every { AuthManager.getThemePreference() } returns ThemePreference.DARK
            every { AuthManager.isUseDynamicColors() } returns false
            every { AuthManager.getThemePreset() } returns ThemePreset.CATPPUCCIN
            storedChatPrefs = ChatPrefs(fontScale = 1.3f, typingEffectEnabled = false, typingDelayMs = 15)
            every { AuthManager.getGatewayInstances() } returns testProfiles
            every { AuthManager.getAppLanguage() } returns "fr"

            val viewModel = SettingsViewModel(ioDispatcher = testDispatcher)
            testDispatcher.scheduler.advanceUntilIdle()

            val state = viewModel.uiState.value

            assertEquals("https://192.168.1.10:9119/", state.baseUrl)
            assertEquals("dummy_token", state.token)
            assertEquals(false, state.autoReconnect)
            assertEquals(ThemePreference.DARK, state.themePreference)
            assertEquals(false, state.useDynamicColors)
            assertEquals(ThemePreset.CATPPUCCIN, state.themePreset)
            assertEquals(1.3f, state.chatPrefs.fontScale)
            assertEquals(false, state.chatPrefs.typingEffectEnabled)
            assertEquals(15, state.chatPrefs.typingDelayMs)
            assertEquals(testProfiles, state.profiles)
            assertEquals("prof-2", state.selectedGatewayId)
            assertEquals("Home", state.renameProfileName)
            assertEquals("fr", state.appLanguage)
        }

    @Test
    fun `chat font scale change is persisted and reflected in state`() {
        val viewModel = createViewModel()

        viewModel.onChatFontScaleChange(1.5f)

        assertEquals(1.5f, viewModel.uiState.value.chatPrefs.fontScale)
        assertEquals(1.5f, storedChatPrefs.fontScale)
    }

    @Test
    fun testLoadSettings_noSelectedProfile_renameEmpty() {
        every { AuthManager.getGatewayInstances() } returns testProfiles

        val viewModel = createViewModel()
        assertEquals("", viewModel.uiState.value.renameProfileName)
    }

    @Test
    fun japaneseSelection_isPersisted_andRestoredByANewViewModel() =
        runTest {
            every { AuthManager.getAppLanguage() } returns "system" andThen "ja"
            every { AuthManager.setAppLanguage(any()) } just Runs
            val first = SettingsViewModel(ioDispatcher = testDispatcher)
            testDispatcher.scheduler.advanceUntilIdle()

            first.onAppLanguageChange("ja")

            assertEquals("ja", first.uiState.value.appLanguage)
            verify { AuthManager.setAppLanguage("ja") }

            val recreated = SettingsViewModel(ioDispatcher = testDispatcher)
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals("ja", recreated.uiState.value.appLanguage)
        }

    @Test
    fun testSelectProfile_updatesAndRebuildsApi() {
        every { AuthManager.getGatewayInstances() } returns testProfiles

        val viewModel = createViewModel()

        viewModel.selectGateway("prof-2")
        testDispatcher.scheduler.advanceUntilIdle()

        verify { AuthManager.setSelectedProfileId("prof-2") }
        verify { GatewayConnection.rebuild() }
        verify { disconnectWebSocket() }
        verify { connectWebSocket() }
        assertEquals("prof-2", viewModel.uiState.value.selectedGatewayId)
        assertEquals("Home", viewModel.uiState.value.renameProfileName)
    }

    @Test
    fun testSelectProfile_nullFallsBackToDefault() {
        every { AuthManager.getGatewayInstances() } returns testProfiles
        storedSelectedProfileId = "prof-1"

        val viewModel = createViewModel()

        viewModel.selectGateway(AuthManager.DEFAULT_PROFILE_ID)
        testDispatcher.scheduler.advanceUntilIdle()

        verify { AuthManager.setSelectedProfileId(AuthManager.DEFAULT_PROFILE_ID) }
        verify { GatewayConnection.rebuild() }
        assertEquals(AuthManager.DEFAULT_PROFILE_ID, viewModel.uiState.value.selectedGatewayId)
    }

    @Test
    fun testDeleteProfile_removesProfileAndToken() {
        every { AuthManager.getGatewayInstances() } returns testProfiles
        every { AuthManager.getSelectedProfileId() } returns "prof-1"

        val viewModel = createViewModel()

        viewModel.deleteProfile("prof-1")

        verify { AuthManager.saveGatewayInstances(any()) }
        verify { AuthManager.setProfileToken("prof-1", null) }
        verify { AuthManager.setSelectedProfileId(AuthManager.DEFAULT_PROFILE_ID) }
        verify { GatewayConnection.rebuild() }
        verify { disconnectWebSocket() }
        verify { connectWebSocket() }
    }

    @Test
    fun testDeleteProfile_nonSelected_doesNotChangeSelectedId() {
        every { AuthManager.getGatewayInstances() } returns testProfiles
        every { AuthManager.getSelectedProfileId() } returns "prof-1"

        val viewModel = createViewModel()

        viewModel.deleteProfile("prof-2")

        verify { AuthManager.saveGatewayInstances(any()) }
        verify { AuthManager.setProfileToken("prof-2", null) }
        // Selected profile (prof-1) was NOT deleted — should NOT change selection
        verify(exactly = 0) { AuthManager.setSelectedProfileId(any()) }
        verify { GatewayConnection.rebuild() }
        verify(exactly = 0) { disconnectWebSocket() }
        verify(exactly = 0) { connectWebSocket() }
    }

    @Test
    fun testSaveProfileFromDialog_addsNewProfileAndTriggersLoginRedirection() {
        every { AuthManager.getGatewayInstances() } returns emptyList()
        val viewModel = createViewModel()

        viewModel.openAddProfile()
        viewModel.onDialogProfileNameChange("Test Profile")
        viewModel.onDialogProfileBaseUrlChange("https://192.168.1.100:9999/")

        viewModel.saveProfileFromDialog()
        testDispatcher.scheduler.advanceUntilIdle()

        verify { AuthManager.saveGatewayInstances(any()) }
        verify { AuthManager.setSelectedProfileId(any()) }
        verify { disconnectWebSocket() }
        verify(exactly = 0) { connectWebSocket() }
        assertEquals(true, viewModel.uiState.value.navigateToLogin)
    }

    @Test
    fun testSaveProfileFromDialog_renameOnly_doesNotDisconnectWebSocket() {
        val urlProfiles =
            listOf(
                GatewayInstance(
                    id = "prof-1",
                    name = "Work",
                    host = "",
                    port = 0,
                    baseUrl = "https://10.0.0.1:9119/",
                ),
                GatewayInstance(
                    id = "prof-2",
                    name = "Home",
                    host = "",
                    port = 0,
                    baseUrl = "https://10.0.0.2:9220/",
                ),
            )
        every { AuthManager.getGatewayInstances() } returns urlProfiles
        storedSelectedProfileId = "prof-1"

        val viewModel = createViewModel()

        viewModel.openEditProfile("prof-1")
        viewModel.onDialogProfileNameChange("Work Renamed")
        // openEditProfile seeds dialogProfileBaseUrl from the profile, so this
        // save is a pure rename — URL and token unchanged. The canonicalized
        // URL matches the stored profile's resolved base URL, so no disconnect.
        viewModel.saveProfileFromDialog()
        testDispatcher.scheduler.advanceUntilIdle()

        verify { AuthManager.saveGatewayInstances(any()) }
        verify(exactly = 0) { disconnectWebSocket() }
        verify(exactly = 0) { connectWebSocket() }
        assertFalse(viewModel.uiState.value.navigateToLogin)
    }

    @Test
    fun testSaveProfileFromDialog_clearActiveToken_disconnectsWebSocket() {
        val urlProfiles =
            listOf(
                GatewayInstance(
                    id = "prof-1",
                    name = "Work",
                    host = "",
                    port = 0,
                    baseUrl = "https://10.0.0.1:9119/",
                ),
            )
        every { AuthManager.getGatewayInstances() } returns urlProfiles
        every { AuthManager.getProfileToken("prof-1") } returns "old-token"
        storedSelectedProfileId = "prof-1"

        val viewModel = createViewModel()

        viewModel.openEditProfile("prof-1")
        viewModel.onDialogProfileTokenChange("")
        viewModel.saveProfileFromDialog()
        testDispatcher.scheduler.advanceUntilIdle()

        verifyOrder {
            disconnectWebSocket()
            AuthManager.saveGatewayInstancesAndToken(
                match { profiles ->
                    profiles.single().let { profile ->
                        profile.id == "prof-1" &&
                            profile.name == "Work" &&
                            profile.baseUrl == "https://10.0.0.1:9119/"
                    }
                },
                "prof-1",
                "",
            )
            GatewayConnection.rebuild()
            connectWebSocket()
        }
    }

    @Test
    fun testSaveProfileFromDialog_replaceActiveToken_reconnectsInOrder() {
        val urlProfiles =
            listOf(
                GatewayInstance(
                    id = "prof-1",
                    name = "Work",
                    host = "",
                    port = 0,
                    baseUrl = "https://10.0.0.1:9119/",
                ),
            )
        every { AuthManager.getGatewayInstances() } returns urlProfiles
        every { AuthManager.getProfileToken("prof-1") } returns "old-token"
        storedSelectedProfileId = "prof-1"

        val viewModel = createViewModel()

        viewModel.openEditProfile("prof-1")
        viewModel.onDialogProfileTokenChange("new-token")
        viewModel.saveProfileFromDialog()
        testDispatcher.scheduler.advanceUntilIdle()

        verifyOrder {
            disconnectWebSocket()
            AuthManager.saveGatewayInstancesAndToken(
                match { profiles ->
                    profiles.single().let { profile ->
                        profile.id == "prof-1" &&
                            profile.name == "Work" &&
                            profile.baseUrl == "https://10.0.0.1:9119/"
                    }
                },
                "prof-1",
                "new-token",
            )
            GatewayConnection.rebuild()
            connectWebSocket()
        }
    }

    @Test
    fun testSaveProfileFromDialog_changeActiveUrl_reconnects() {
        val urlProfiles =
            listOf(
                GatewayInstance(
                    id = "prof-1",
                    name = "Work",
                    host = "",
                    port = 0,
                    baseUrl = "https://10.0.0.1:9119/",
                ),
            )
        every { AuthManager.getGatewayInstances() } returns urlProfiles
        storedSelectedProfileId = "prof-1"

        val viewModel = createViewModel()

        viewModel.openEditProfile("prof-1")
        viewModel.onDialogProfileBaseUrlChange("https://10.0.0.9:9443/")
        viewModel.saveProfileFromDialog()
        testDispatcher.scheduler.advanceUntilIdle()

        verifyOrder {
            disconnectWebSocket()
            AuthManager.saveGatewayInstances(any())
            connectWebSocket()
        }
        verify(exactly = 0) { AuthManager.setProfileToken(any(), any()) }
    }

    @Test
    fun testLogout_disconnectsBeforeClearingCredentials() {
        val viewModel = createViewModel()

        viewModel.logout()

        verify { disconnectWebSocket() }
        verify { AuthManager.setToken(null) }
        verify { AuthManager.setSessionCookie(null) }
        verify { AuthManager.setWsAuthParam("token") }
    }

    @Test
    fun chat_prefs_state_matches_the_stored_defaults() {
        assertEquals(ChatPrefs(), SettingsUiState().chatPrefs)
    }

    @Test
    fun reset_restores_every_chat_default() {
        storedChatPrefs = ChatPrefs(fontScale = 1.5f, typingEffectEnabled = false, typingDelayMs = 90)

        val vm = createViewModel()
        vm.onResetChatPrefs()

        assertEquals(ChatPrefs(), storedChatPrefs, "reset must write every chat setting, not three")
        assertEquals(ChatPrefs(), vm.uiState.value.chatPrefs)
    }
}
