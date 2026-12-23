package com.m57.hermescontrol.preview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.m57.hermescontrol.data.local.InMemoryAuthStore
import com.m57.hermescontrol.data.ws.ConnectionBinding
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.ui.chat.ChatScreen
import com.m57.hermescontrol.ui.chat.ChatViewModel
import com.m57.hermescontrol.ui.chat.fakes.FakeChatGateway
import com.m57.hermescontrol.ui.chat.fakes.FakeChatMessageDao
import com.m57.hermescontrol.ui.chat.fakes.FakeChatPersistenceRepository
import com.m57.hermescontrol.ui.chat.fakes.FakeChatTransport
import com.m57.hermescontrol.ui.chat.fakes.FixtureChatApi
import com.m57.hermescontrol.ui.chat.fakes.testChatEnvironment
import com.m57.hermescontrol.ui.common.ComposeResourcesStringResolver
import com.m57.hermescontrol.ui.profiles.ProfileProvider
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Compose hot-reload preview host: the real ChatScreen over the sanitized session snapshot.
 *
 * The ChatViewModel is real; the transport, persistence and auth store are in-memory. The gateway
 * serves [FixtureChatApi]: the rail lists the exported session rows and opening a session loads a
 * transcript synthesized from those rows, so the preview shows real gateway shapes end to end.
 */
@Composable
fun PreviewHost(modifier: Modifier = Modifier) {
    val previewProfileId = "profile-preview"
    val fixtureApi = remember { FixtureChatApi.load() }
    val previewSessionId = remember { fixtureApi.firstSessionId }
    val environment = remember { testChatEnvironment() }
    val repository = remember { FakeChatPersistenceRepository(FakeChatMessageDao()) }
    val transport =
        remember {
            FakeChatTransport().apply {
                // Refresh needs a live binding; the fixture transport never opens a socket.
                binding = ConnectionBinding.fixture(previewProfileId)
            }
        }
    val viewModel = remember {
        val gateway =
            FakeChatGateway(fixtureApi).apply {
                selectedProfileId = previewProfileId
            }
        ChatViewModel(
            environment = environment,
            resolver = ComposeResourcesStringResolver(),
            startCleanup = false,
            repo = repository,
            wsClient = transport,
            api = gateway,
            selectedGatewayId = { previewProfileId },
            selectedProfileIds = MutableStateFlow(previewProfileId),
            profileProvider = ProfileProvider { previewProfileId },
            store = InMemoryAuthStore(),
        ).also { it.start() }
    }
    LaunchedEffect(viewModel) {
        viewModel.switchSession(previewSessionId)
        // FakeChatTransport.connect() sets CONNECTING and never advances; mark it
        // connected so the preview shows the chat instead of the loading overlay.
        kotlinx.coroutines.delay(400)
        transport.status.value = ConnectionStatus.CONNECTED
    }
    ChatScreen(viewModel = viewModel, modifier = modifier)
}
