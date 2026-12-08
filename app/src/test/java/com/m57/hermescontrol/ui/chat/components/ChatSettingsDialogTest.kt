package com.m57.hermescontrol.ui.chat.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import com.m57.hermescontrol.data.config.ChatPrefs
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
class ChatSettingsDialogTest {
    /** Renders the dialog and returns everything it writes, newest last. */
    private fun ComposeUiTest.setDialog(
        initial: ChatPrefs,
        onDismiss: () -> Unit = {},
    ): MutableList<ChatPrefs> {
        val written = mutableListOf<ChatPrefs>()
        val prefs = mutableStateOf(initial)
        setContent {
            HermesControlTheme {
                ChatSettingsDialog(
                    prefs = prefs.value,
                    onUpdate = { transform ->
                        val next = transform(prefs.value)
                        written += next
                        prefs.value = next
                    },
                    onDismiss = onDismiss,
                )
            }
        }
        return written
    }

    @Test
    fun everyChatSettingIsShown() =
        runComposeUiTest {
            setDialog(ChatPrefs(typingEffectEnabled = true))

            onNodeWithTag("chat_settings_dialog").assertExists()
            onNodeWithTag("chat_settings_font_scale").assertExists()
            onNodeWithTag("chat_settings_typing_effect").assertExists()
            onNodeWithTag("chat_settings_typing_delay").assertExists()
            onNodeWithTag("chat_settings_reasoning").assertExists()
            onNodeWithTag("chat_settings_tools").assertExists()
        }

    @Test
    fun flippingTheTypingSwitchWritesThePrefs() =
        runComposeUiTest {
            val written = setDialog(ChatPrefs(typingEffectEnabled = true))

            onNodeWithTag("chat_settings_typing_effect").performClick()

            assertFalse(written.last().typingEffectEnabled)
        }

    @Test
    fun theDelayRowIsHiddenWhileTheEffectIsOff() =
        runComposeUiTest {
            setDialog(ChatPrefs(typingEffectEnabled = false))

            onNodeWithTag("chat_settings_typing_delay").assertDoesNotExist()
        }

    @Test
    fun resetWritesTheDefaults() =
        runComposeUiTest {
            val written = setDialog(ChatPrefs(fontScale = 1.3f, typingEffectEnabled = false))

            // The dialog body scrolls with a ceiling, and reset is the last row: it can be below the fold.
            onNodeWithTag("chat_settings_reset").performScrollTo().performClick()

            assertEquals(ChatPrefs(), written.last())
        }

    @Test
    fun doneDismisses() =
        runComposeUiTest {
            var dismissed = 0
            setDialog(ChatPrefs(), onDismiss = { dismissed++ })

            onNodeWithTag("chat_settings_dialog").assertExists()
            onNodeWithTag("pylon_dialog_confirm").performClick()

            assertEquals(1, dismissed)
        }
}
