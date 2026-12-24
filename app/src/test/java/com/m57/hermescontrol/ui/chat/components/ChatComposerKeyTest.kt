package com.m57.hermescontrol.ui.chat.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.input.TextFieldValue
import com.m57.hermescontrol.data.config.ComposerSendMode
import com.m57.hermescontrol.data.ws.CommandCatalog
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w460dp-h920dp-420dpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class ChatComposerKeyTest {
    private var sentCount = 0

    private fun ComposeUiTest.setComposer(
        initialText: String,
        mode: ComposerSendMode = ComposerSendMode.ENTER_SENDS,
    ) {
        var field by mutableStateOf(TextFieldValue(initialText))
        setContent {
            HermesControlTheme {
                ChatInputBar(
                    inputFieldValue = field,
                    onInputChange = { field = it },
                    onSend = { sentCount += 1 },
                    onMicTap = {},
                    isListening = false,
                    isAgentTyping = false,
                    isConnected = true,
                    isSessionReady = true,
                    commandCatalog = CommandCatalog(),
                    sendKeyMode = mode,
                )
            }
        }
    }

    @Test
    fun enter_sends_in_default_mode() =
        runComposeUiTest {
            setComposer("hello")
            onNodeWithTag("chat_input").requestFocus()
            onNodeWithTag("chat_input").performKeyInput { pressKey(Key.Enter) }
            assertEquals(1, sentCount)
        }

    @Test
    fun shift_enter_inserts_newline_and_does_not_send() =
        runComposeUiTest {
            setComposer("hello")
            onNodeWithTag("chat_input").requestFocus()
            onNodeWithTag("chat_input").performKeyInput {
                keyDown(Key.ShiftLeft)
                pressKey(Key.Enter)
                keyUp(Key.ShiftLeft)
            }
            assertEquals(0, sentCount)
        }

    @Test
    fun shift_mode_shift_enter_sends_and_enter_does_not() =
        runComposeUiTest {
            setComposer("hello", ComposerSendMode.SHIFT_ENTER_SENDS)
            onNodeWithTag("chat_input").requestFocus()
            onNodeWithTag("chat_input").performKeyInput { pressKey(Key.Enter) }
            assertEquals(0, sentCount)
            onNodeWithTag("chat_input").performKeyInput {
                keyDown(Key.ShiftLeft)
                pressKey(Key.Enter)
                keyUp(Key.ShiftLeft)
            }
            assertEquals(1, sentCount)
        }
}
