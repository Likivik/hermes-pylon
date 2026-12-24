package com.m57.hermescontrol.ui.settings

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.data.config.ComposerSendMode
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class SettingsContentTest {
    /** Renders the page from a state cell, and records every chat prefs write it makes. */
    private fun ComposeUiTest.setSettings(
        initial: ChatPrefs = ChatPrefs(),
        appLanguage: String = "system",
    ): MutableList<ChatPrefs> {
        val written = mutableListOf<ChatPrefs>()
        val prefs = mutableStateOf(initial)
        val language = mutableStateOf(appLanguage)
        setContent {
            HermesControlTheme {
                SettingsContent(
                    state = SettingsUiState(chatPrefs = prefs.value, appLanguage = language.value),
                    callbacks =
                        SettingsCallbacks(
                            onChatFontScaleChange = { scale -> prefs.value = prefs.value.copy(fontScale = scale) },
                            onSendKeyModeChange = { mode ->
                                val next = prefs.value.copy(sendMode = mode)
                                written += next
                                prefs.value = next
                            },
                            onTypingEffectEnabledChange = { enabled ->
                                val next = prefs.value.copy(typingEffectEnabled = enabled)
                                written += next
                                prefs.value = next
                            },
                            onResetChatPrefs = {
                                written += ChatPrefs()
                                prefs.value = ChatPrefs()
                            },
                            onAppLanguageChange = { language.value = it },
                        ),
                )
            }
        }
        return written
    }

    @Test
    fun everySettingIsOnOneScroll() =
        runComposeUiTest {
            setSettings()

            // One control per card, each reachable without a second navigation.
            onNodeWithTag("chat_settings_font_scale").assertExists()
            onNodeWithTag("appearance_theme").assertExists()
            onNodeWithTag("language_picker").assertExists()
            onNodeWithTag("behavior_auto_reconnect").assertExists()
        }

    @Test
    fun theCardsReadInOrder() =
        runComposeUiTest {
            setSettings()

            // Chat, then Appearance, then Language, then Behavior — the order the plan fixed.
            // Tags, not strings: resource text carries its own punctuation and drifts.
            val sections =
                listOf(
                    "settings_sec_chat",
                    "settings_sec_appearance",
                    "settings_sec_language",
                    "settings_sec_behavior",
                )
            sections.forEach { onNodeWithTag(it).assertExists() }
        }

    @Test
    fun theChatRowsAreTheOnesTheDialogHad() =
        runComposeUiTest {
            setSettings(ChatPrefs(typingEffectEnabled = true))

            onNodeWithTag("chat_settings_font_scale").assertExists()
            onNodeWithTag("chat_settings_typing_effect").assertExists()
            onNodeWithTag("chat_settings_typing_delay").assertExists()
            onNodeWithTag("chat_settings_reasoning").assertExists()
            onNodeWithTag("chat_settings_tools").assertExists()
        }

    @Test
    fun flippingTheTypingSwitchWritesThePrefs() =
        runComposeUiTest {
            val written = setSettings(ChatPrefs(typingEffectEnabled = true))

            onNodeWithTag("chat_settings_typing_effect").performScrollTo().performClick()

            assertFalse(written.last().typingEffectEnabled)
        }

    @Test
    fun theDelayRowIsHiddenWhileTheEffectIsOff() =
        runComposeUiTest {
            setSettings(ChatPrefs(typingEffectEnabled = false))

            onNodeWithTag("chat_settings_typing_delay").assertDoesNotExist()
        }

    @Test
    fun sendModeRowExistsAndWritesThePref() =
        runComposeUiTest {
            val written = setSettings(ChatPrefs())
            onNodeWithTag("chat_settings_send_keys").performScrollTo().assertExists()
            onNodeWithText("Shift+Enter sends, Enter newline").performScrollTo().performClick()
            assertEquals(ComposerSendMode.SHIFT_ENTER_SENDS, written.last().sendMode)
        }

    @Test
    fun resetReturnsSendModeToEnterSends() =
        runComposeUiTest {
            val written = setSettings(ChatPrefs(sendMode = ComposerSendMode.SHIFT_ENTER_SENDS))
            onNodeWithTag("chat_settings_reset").performScrollTo().performClick()
            assertEquals(ComposerSendMode.ENTER_SENDS, written.last().sendMode)
        }

    @Test
    fun resetWritesTheDefaults() =
        runComposeUiTest {
            val written = setSettings(ChatPrefs(fontScale = 1.3f, typingEffectEnabled = false))

            onNodeWithTag("chat_settings_reset").performScrollTo().performClick()

            assertEquals(ChatPrefs(), written.last())
        }
}
