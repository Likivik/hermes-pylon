package com.m57.hermescontrol.preview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.m57.hermescontrol.data.local.ChatMessageEntity
import com.m57.hermescontrol.data.local.InMemoryAuthStore
import com.m57.hermescontrol.data.model.Attachment
import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.ui.chat.ChatScreen
import com.m57.hermescontrol.ui.chat.ChatViewModel
import com.m57.hermescontrol.ui.profiles.ProfileProvider
import com.m57.hermescontrol.ui.chat.fakes.FakeChatGateway
import com.m57.hermescontrol.ui.chat.fakes.FakeChatMessageDao
import com.m57.hermescontrol.ui.chat.fakes.FakeChatPersistenceRepository
import com.m57.hermescontrol.ui.chat.fakes.FakeChatTransport
import com.m57.hermescontrol.ui.chat.fakes.testChatEnvironment
import com.m57.hermescontrol.ui.common.ComposeResourcesStringResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.encodeToString

/**
 * Compose hot-reload preview host: the real ChatScreen over a fixed, offline fixture.
 *
 * The ChatViewModel is real; the transport, gateway, auth store and persistence are all in-memory.
 * The gateway has no HermesApi, so history refresh fails as a network failure and the seeded cache wins.
 */
@Composable
fun PreviewHost(modifier: Modifier = Modifier) {
    val previewSessionId = "preview-session"
    val previewProfileId = "profile-preview"
    val environment = remember { testChatEnvironment() }
    val repository = remember {
        val dao = FakeChatMessageDao()
        val fileAttachment = HermesJson.instance.encodeToString(
            listOf(
                Attachment(
                    uri = "content://preview/hot-reload.png",
                    name = "hot-reload.png",
                    mimeType = "image/png",
                    size = 182_400,
                ),
            ),
        )
        dao.addMessageDirect(
            ChatMessageEntity(
                id = "preview-1",
                sessionId = previewSessionId,
                role = "USER",
                content = "How does the hot preview loop look?",
                reasoningText = "",
                timestamp = 1_700_000_000_000,
                toolName = null,
                toolCallId = null,
                toolStatus = null,
                isStreaming = false,
                attachmentsJson = "[]",
                displayKind = null,
            ),
        )
        dao.addMessageDirect(
            ChatMessageEntity(
                id = "preview-2",
                sessionId = previewSessionId,
                role = "ASSISTANT",
                content =
                    "Here is the current screen. Edit Compose code, reload, and this card updates from the emulator.",
                reasoningText = "",
                timestamp = 1_700_000_020_000,
                toolName = null,
                toolCallId = null,
                toolStatus = null,
                isStreaming = false,
                attachmentsJson = fileAttachment,
                displayKind = null,
            ),
        )
        FakeChatPersistenceRepository(dao)
    }
    val transport = remember { FakeChatTransport() }
    val viewModel = remember {
        val gateway = FakeChatGateway().apply { selectedProfileId = previewProfileId }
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
        )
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
