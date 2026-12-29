package com.m57.hermescontrol

import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.theme.ThemePreference
import com.m57.hermescontrol.theme.ThemePreset
import com.m57.hermescontrol.ui.chat.ChatMessage
import com.m57.hermescontrol.ui.chat.ChatScreen
import com.m57.hermescontrol.ui.chat.ChatUiState
import com.m57.hermescontrol.ui.chat.ChatViewModel
import com.m57.hermescontrol.ui.chat.ConnectionState
import com.m57.hermescontrol.ui.chat.MessageRole
import com.m57.hermescontrol.ui.chat.RailMeta
import com.m57.hermescontrol.ui.chat.RailState
import com.m57.hermescontrol.ui.chat.SessionUi
import com.m57.hermescontrol.ui.chat.StreamingState
import com.m57.hermescontrol.ui.chat.TranscriptState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * Roborazzi captures of the real [ChatScreen] — scaffold, top bar, rail,
 * transcript and composer — driven by a stub view model, so the pixels come
 * from production composables rather than a hand-built preview body.
 *
 * Record:  ./gradlew recordRoborazziDebug --tests "*ChatScreenRoboTest*"
 * Verify:  ./gradlew verifyRoborazziDebug
 */
@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w460dp-h920dp-420dpi",
    application = android.app.Application::class,
)
class ChatScreenRoboTest {
    @BeforeEach
    fun setUp() {
        FakeAndroidKeyStore.setup
    }

    @Test
    fun chat_dark_default() = capture("chat-dark-default", dark = true)

    @Test
    fun chat_light_default() = capture("chat-light-default", dark = false)
}

private fun capture(
    name: String,
    dark: Boolean,
) = captureScreen(
    name,
    themePreference = if (dark) ThemePreference.DARK else ThemePreference.LIGHT,
    themePreset = ThemePreset.DEFAULT,
) {
    ChatScreen(
        viewModel = stubChatViewModel(),
        onOpenDrawer = {},
    )
}

private fun stubChatViewModel(): ChatViewModel {
    val messages =
        listOf(
            ChatMessage(
                id = "m1",
                role = MessageRole.USER,
                content = "can we make the rail floating?",
                timestamp = 1_700_000_000_000,
            ),
            ChatMessage(
                id = "m2",
                role = MessageRole.ASSISTANT,
                content = "Yep — here's the C7 design composed with the real message list.",
                timestamp = 1_700_000_060_000,
            ),
        )
    val uiState =
        ChatUiState(
            transcript =
                TranscriptState(
                    messages = messages,
                    currentSessionId = "s3",
                    isSessionReady = true,
                    chatTitle = "Hermes",
                ),
            rail =
                RailState(
                    sessions =
                        listOf(
                            SessionUi(id = "s1", title = "ADHD support", messageCount = 4),
                            SessionUi(id = "s2", title = "RP app", messageCount = 1),
                            SessionUi(id = "s3", title = "Hermes", messageCount = 2),
                            SessionUi(id = "s4", title = "memory", messageCount = 2),
                            SessionUi(id = "s5", title = "serenity", messageCount = 0),
                        ),
                ),
            connection = ConnectionState(connectionStatus = ConnectionStatus.CONNECTED),
        )
    val viewModel = mockk<ChatViewModel>(relaxed = true)
    every { viewModel.uiState } returns MutableStateFlow(uiState).asStateFlow()
    every { viewModel.streamingState } returns MutableStateFlow(StreamingState()).asStateFlow()
    every { viewModel.railMeta } returns MutableStateFlow(emptyMap<String, RailMeta>()).asStateFlow()
    every { viewModel.slashCompletionState } returns
        MutableStateFlow(com.m57.hermescontrol.ui.chat.SlashCompletionUi()).asStateFlow()
    every { viewModel.subagentRoster } returns
        MutableStateFlow(emptyMap<String, com.m57.hermescontrol.data.ws.rpc.generated.SubagentSnapshot>()).asStateFlow()
    every { viewModel.subagentNotice } returns MutableStateFlow<String?>(null).asStateFlow()
    return viewModel
}
