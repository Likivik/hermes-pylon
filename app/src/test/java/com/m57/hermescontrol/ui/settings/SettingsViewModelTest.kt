// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.ui.settings

import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.data.config.GatewayInstance
import com.m57.hermescontrol.data.local.AuthManager
import com.m57.hermescontrol.data.local.AuthStore
import com.m57.hermescontrol.data.local.InMemoryAuthStore
import com.m57.hermescontrol.data.remote.source.DefaultSettings
import com.m57.hermescontrol.theme.ThemePreference
import com.m57.hermescontrol.theme.ThemePreset
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Tests for [SettingsViewModel] profile operations.
 *
 * The screen reads and writes its preferences through an auth store. The test hands in an in-memory one
 * and reads it back, so what the screen persisted is asserted directly instead of through a mock's record
 * of calls. Every side effect is also noted in one ordered log, which is what the reconnect tests need.
 *
 * TEST-05 (issue #292)
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val log = mutableListOf<String>()

    private val disconnectWebSocket = mockk<() -> Unit>(relaxed = true)
    private val connectWebSocket = mockk<() -> Unit>(relaxed = true)
    private val rebuildConnection = mockk<() -> Unit>(relaxed = true)

    /** Records the two bulk writes; everything else delegates straight to the in-memory store. */
    private class RecordingAuthStore(
        private val log: MutableList<String>,
        private val store: InMemoryAuthStore = InMemoryAuthStore(),
    ) : AuthStore by store {
        override fun saveGatewayInstances(profiles: List<GatewayInstance>) {
            log += "saveProfiles"
            store.saveGatewayInstances(profiles)
        }

        override fun saveGatewayInstancesAndToken(
            profiles: List<GatewayInstance>,
            profileId: String,
            token: String?,
        ) {
            log += "saveProfilesAndToken"
            store.saveGatewayInstancesAndToken(profiles, profileId, token)
        }
    }

    private lateinit var auth: RecordingAuthStore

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
                rebuildConnection = rebuildConnection,
                source = DefaultSettings(mockk(relaxed = true)),
                store = auth,
            )
        testDispatcher.scheduler.advanceUntilIdle()
        return vm
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        log.clear()
        every { disconnectWebSocket() } answers { log += "disconnect" }
        every { connectWebSocket() } answers { log += "connect" }
        every { rebuildConnection() } answers { log += "rebuild" }

        auth = RecordingAuthStore(log)
        auth.setBaseUrl("https://127.0.0.1:9119/")
        auth.setToken("")
        auth.setAutoReconnect(true)
        auth.setThemePreference(ThemePreference.SYSTEM)
        auth.setUseDynamicColors(true)
        auth.setThemePreset(ThemePreset.DEFAULT)
        auth.setAppLanguage("system")
        auth.saveGatewayInstances(emptyList())
        log.clear()
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Fails with the whole log in the message, so a regression says what order it actually saw. */
    private fun assertOrder(vararg steps: String) {
        val positions = steps.map { log.indexOf(it) }
        assertTrue(positions.all { it >= 0 }, "missing step, log=$log")
        assertEquals(positions.sorted(), positions, "wrong order, log=$log")
    }

    @Test
    fun testLoadSettings_loadsProfiles() {
        auth.saveGatewayInstances(testProfiles)
        auth.setSelectedProfileId("prof-1")

        val viewModel = createViewModel()
        val state = viewModel.uiState.value

        assertEquals(2, state.profiles.size)
        assertEquals("prof-1", state.selectedGatewayId)
        assertEquals("Work", state.renameProfileName)
    }

    @Test
    fun testLoadSettings_loadsAllProperties() =
        runTest {
            auth.saveGatewayInstances(testProfiles)
            auth.setSelectedProfileId("prof-2")
            auth.setBaseUrl("https://192.168.1.10:9119/")
            auth.setToken("dummy_token")
            auth.setAutoReconnect(false)
            auth.setThemePreference(ThemePreference.DARK)
            auth.setUseDynamicColors(false)
            auth.setThemePreset(ThemePreset.CATPPUCCIN)
            auth.updateChatPrefs {
                ChatPrefs(fontScale = 1.3f, typingEffectEnabled = false, typingDelayMs = 15)
            }
            auth.setAppLanguage("fr")

            val viewModel = createViewModel()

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
        assertEquals(1.5f, auth.getChatPrefs().fontScale)
    }

    @Test
    fun testLoadSettings_noSelectedProfile_renameEmpty() {
        auth.saveGatewayInstances(testProfiles)

        val viewModel = createViewModel()
        assertEquals("", viewModel.uiState.value.renameProfileName)
    }

    @Test
    fun japaneseSelection_isPersisted_andRestoredByANewViewModel() =
        runTest {
            val first = createViewModel()

            first.onAppLanguageChange("ja")

            assertEquals("ja", first.uiState.value.appLanguage)
            assertEquals("ja", auth.getAppLanguage())

            val recreated = createViewModel()
            assertEquals("ja", recreated.uiState.value.appLanguage)
        }

    @Test
    fun testSelectProfile_updatesAndRebuildsApi() {
        auth.saveGatewayInstances(testProfiles)

        val viewModel = createViewModel()

        viewModel.selectGateway("prof-2")
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("prof-2", auth.getSelectedProfileId())
        verify { rebuildConnection() }
        verify { disconnectWebSocket() }
        verify { connectWebSocket() }
        assertEquals("prof-2", viewModel.uiState.value.selectedGatewayId)
        assertEquals("Home", viewModel.uiState.value.renameProfileName)
    }

    @Test
    fun testSelectProfile_nullFallsBackToDefault() {
        auth.saveGatewayInstances(testProfiles)
        auth.setSelectedProfileId("prof-1")

        val viewModel = createViewModel()

        viewModel.selectGateway(AuthManager.DEFAULT_PROFILE_ID)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(AuthManager.DEFAULT_PROFILE_ID, auth.getSelectedProfileId())
        verify { rebuildConnection() }
        assertEquals(AuthManager.DEFAULT_PROFILE_ID, viewModel.uiState.value.selectedGatewayId)
    }

    @Test
    fun testDeleteProfile_removesProfileAndToken() {
        auth.saveGatewayInstances(testProfiles)
        auth.setSelectedProfileId("prof-1")
        auth.setProfileToken("prof-1", "secret")

        val viewModel = createViewModel()

        viewModel.deleteProfile("prof-1")

        assertEquals(listOf("prof-2"), auth.getGatewayInstances().map { it.id })
        assertNull(auth.getProfileToken("prof-1"))
        assertEquals(AuthManager.DEFAULT_PROFILE_ID, auth.getSelectedProfileId())
        verify { rebuildConnection() }
        verify { disconnectWebSocket() }
        verify { connectWebSocket() }
    }

    @Test
    fun testDeleteProfile_nonSelected_doesNotChangeSelectedId() {
        auth.saveGatewayInstances(testProfiles)
        auth.setSelectedProfileId("prof-1")
        auth.setProfileToken("prof-2", "secret")

        val viewModel = createViewModel()

        viewModel.deleteProfile("prof-2")

        assertEquals(listOf("prof-1"), auth.getGatewayInstances().map { it.id })
        assertNull(auth.getProfileToken("prof-2"))
        // Selected profile (prof-1) was NOT deleted — the selection must not move.
        assertEquals("prof-1", auth.getSelectedProfileId())
        verify { rebuildConnection() }
        verify(exactly = 0) { disconnectWebSocket() }
        verify(exactly = 0) { connectWebSocket() }
    }

    @Test
    fun testSaveProfileFromDialog_addsNewProfileAndTriggersLoginRedirection() {
        val viewModel = createViewModel()

        viewModel.openAddProfile()
        viewModel.onDialogProfileNameChange("Test Profile")
        viewModel.onDialogProfileBaseUrlChange("https://192.168.1.100:9999/")

        viewModel.saveProfileFromDialog()
        testDispatcher.scheduler.advanceUntilIdle()

        val saved = auth.getGatewayInstances()
        assertEquals(1, saved.size)
        assertEquals("Test Profile", saved.single().name)
        assertEquals(saved.single().id, auth.getSelectedProfileId())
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
        auth.saveGatewayInstances(urlProfiles)
        auth.setSelectedProfileId("prof-1")

        val viewModel = createViewModel()

        viewModel.openEditProfile("prof-1")
        viewModel.onDialogProfileNameChange("Work Renamed")
        // openEditProfile seeds dialogProfileBaseUrl from the profile, so this
        // save is a pure rename — URL and token unchanged. The canonicalized
        // URL matches the stored profile's resolved base URL, so no disconnect.
        viewModel.saveProfileFromDialog()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("Work Renamed", auth.getGatewayInstances().first { it.id == "prof-1" }.name)
        verify(exactly = 0) { disconnectWebSocket() }
        verify(exactly = 0) { connectWebSocket() }
        assertFalse(viewModel.uiState.value.navigateToLogin)
    }

    @Test
    fun testSaveProfileFromDialog_clearActiveToken_disconnectsWebSocket() {
        auth.saveGatewayInstances(listOf(workProfile()))
        auth.setProfileToken("prof-1", "old-token")
        auth.setSelectedProfileId("prof-1")

        val viewModel = createViewModel()

        viewModel.openEditProfile("prof-1")
        viewModel.onDialogProfileTokenChange("")
        viewModel.saveProfileFromDialog()
        testDispatcher.scheduler.advanceUntilIdle()

        val saved = auth.getGatewayInstances().single()
        assertEquals("prof-1", saved.id)
        assertEquals("Work", saved.name)
        assertEquals("https://10.0.0.1:9119/", saved.baseUrl)
        assertTrue(auth.getProfileToken("prof-1").isNullOrEmpty(), "the token must be cleared")
        assertOrder("disconnect", "saveProfilesAndToken", "rebuild", "connect")
    }

    @Test
    fun testSaveProfileFromDialog_replaceActiveToken_reconnectsInOrder() {
        auth.saveGatewayInstances(listOf(workProfile()))
        auth.setProfileToken("prof-1", "old-token")
        auth.setSelectedProfileId("prof-1")

        val viewModel = createViewModel()

        viewModel.openEditProfile("prof-1")
        viewModel.onDialogProfileTokenChange("new-token")
        viewModel.saveProfileFromDialog()
        testDispatcher.scheduler.advanceUntilIdle()

        val saved = auth.getGatewayInstances().single()
        assertEquals("prof-1", saved.id)
        assertEquals("Work", saved.name)
        assertEquals("https://10.0.0.1:9119/", saved.baseUrl)
        assertEquals("new-token", auth.getProfileToken("prof-1"))
        assertOrder("disconnect", "saveProfilesAndToken", "rebuild", "connect")
    }

    @Test
    fun testSaveProfileFromDialog_changeActiveUrl_reconnects() {
        auth.saveGatewayInstances(listOf(workProfile()))
        auth.setSelectedProfileId("prof-1")

        val viewModel = createViewModel()

        viewModel.openEditProfile("prof-1")
        viewModel.onDialogProfileBaseUrlChange("https://10.0.0.9:9443/")
        viewModel.saveProfileFromDialog()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("https://10.0.0.9:9443/", auth.getGatewayInstances().single().baseUrl)
        // the profile list is rewritten more than once, so only the final write has to follow the disconnect
        assertOrder("disconnect", "rebuild", "connect")
        assertTrue(
            log.lastIndexOf("saveProfiles") > log.indexOf("disconnect"),
            "the address change must be saved after disconnecting, log=$log",
        )
        // A URL change alone must not write a token.
        assertTrue(log.none { it == "saveProfilesAndToken" }, "url change wrote a token, log=$log")
    }

    @Test
    fun testLogout_disconnectsBeforeClearingCredentials() {
        auth.setSelectedProfileId("prof-1")
        auth.setProfileToken("prof-1", "secret")
        auth.setSessionCookie("cookie")

        val viewModel = createViewModel()

        viewModel.logout()

        verify { disconnectWebSocket() }
        assertNull(auth.getToken())
        assertNull(auth.getSessionCookie())
        assertEquals("token", auth.getWsAuthParam())
    }

    @Test
    fun chat_prefs_state_matches_the_stored_defaults() {
        assertEquals(ChatPrefs(), SettingsUiState().chatPrefs)
    }

    @Test
    fun reset_restores_every_chat_default() {
        auth.updateChatPrefs {
            ChatPrefs(fontScale = 1.5f, typingEffectEnabled = false, typingDelayMs = 90)
        }

        val vm = createViewModel()
        vm.onResetChatPrefs()

        assertEquals(
            ChatPrefs(),
            auth.getChatPrefs(),
            "reset must write every chat setting, not three",
        )
        assertEquals(ChatPrefs(), vm.uiState.value.chatPrefs)
    }

    private fun workProfile() =
        GatewayInstance(
            id = "prof-1",
            name = "Work",
            host = "",
            port = 0,
            baseUrl = "https://10.0.0.1:9119/",
        )
}
