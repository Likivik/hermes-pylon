package com.m57.hermescontrol.ui.chat.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", application = android.app.Application::class)
class ChatSettingsDialogTest {
    @get:Rule
    val compose = createComposeRule()

    /** Renders the dialog and returns everything it writes, newest last. */
    private fun setDialog(
        initial: ChatPrefs,
        onDismiss: () -> Unit = {},
    ): MutableList<ChatPrefs> {
        val written = mutableListOf<ChatPrefs>()
        val prefs = mutableStateOf(initial)
        compose.setContent {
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
    fun everyChatSettingIsShown() {
        setDialog(ChatPrefs(typingEffectEnabled = true))

        compose.onNodeWithTag("chat_settings_dialog").assertExists()
        compose.onNodeWithTag("chat_settings_font_scale").assertExists()
        compose.onNodeWithTag("chat_settings_typing_effect").assertExists()
        compose.onNodeWithTag("chat_settings_typing_delay").assertExists()
        compose.onNodeWithTag("chat_settings_reasoning").assertExists()
        compose.onNodeWithTag("chat_settings_tools").assertExists()
    }

    @Test
    fun flippingTheTypingSwitchWritesThePrefs() {
        val written = setDialog(ChatPrefs(typingEffectEnabled = true))

        compose.onNodeWithTag("chat_settings_typing_effect").performClick()

        assertFalse(written.last().typingEffectEnabled)
    }

    @Test
    fun theDelayRowIsHiddenWhileTheEffectIsOff() {
        setDialog(ChatPrefs(typingEffectEnabled = false))

        compose.onNodeWithTag("chat_settings_typing_delay").assertDoesNotExist()
    }

    @Test
    fun resetWritesTheDefaults() {
        val written = setDialog(ChatPrefs(fontScale = 1.3f, typingEffectEnabled = false))

        // The dialog body scrolls with a ceiling, and reset is the last row: it can be below the fold.
        compose.onNodeWithTag("chat_settings_reset").performScrollTo().performClick()

        assertEquals(ChatPrefs(), written.last())
    }

    @Test
    fun doneDismisses() {
        var dismissed = 0
        setDialog(ChatPrefs(), onDismiss = { dismissed++ })

        compose.onNodeWithTag("chat_settings_dialog").assertExists()
        compose.onNodeWithTag("pylon_dialog_confirm").performClick()

        assertEquals(1, dismissed)
    }
}
