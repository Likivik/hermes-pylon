package com.m57.hermescontrol.preview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.m57.hermescontrol.data.local.InMemoryAuthStore
import com.m57.hermescontrol.data.model.LiveSessionSnapshot
import com.m57.hermescontrol.data.model.SessionLiveStatus
import com.m57.hermescontrol.data.ws.ConnectionBinding
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.data.ws.SessionLiveConnection
import com.m57.hermescontrol.data.ws.SessionLiveStatusSource
import com.m57.hermescontrol.data.ws.SourcedSessionLiveEvent
import com.m57.hermescontrol.ui.chat.ChatScreen
import com.m57.hermescontrol.ui.chat.ChatViewModel
import com.m57.hermescontrol.ui.chat.fakes.FakeChatGateway
import com.m57.hermescontrol.ui.chat.fakes.FakeChatMessageDao
import com.m57.hermescontrol.ui.chat.fakes.FakeChatPersistenceRepository
import com.m57.hermescontrol.ui.chat.fakes.FakeChatTransport
import com.m57.hermescontrol.ui.chat.fakes.FixtureChatApi
import com.m57.hermescontrol.ui.chat.fakes.FixtureSessions
import com.m57.hermescontrol.ui.chat.fakes.testChatEnvironment
import com.m57.hermescontrol.ui.common.ComposeResourcesStringResolver
import com.m57.hermescontrol.ui.profiles.ProfileProvider
import com.m57.hermescontrol.ui.sessions.SessionsScreen
import com.m57.hermescontrol.ui.sessions.SessionsViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

/** Screens the hot-reload preview can host; select with the `screen` launch extra. */
enum class PreviewScreen {
    CHAT,
    SESSIONS,
}

/**
 * Compose hot-reload preview host: real screens over the sanitized session snapshot.
 *
 * ViewModels are real; transports, persistence and auth stores are in-memory. The gateway serves
 * [FixtureChatApi]/[FixtureSessions]: both screens read the same exported session rows, so the
 * list and the opened transcript agree.
 */
@Composable
fun PreviewHost(
    modifier: Modifier = Modifier,
    screen: PreviewScreen = PreviewScreen.SESSIONS,
) {
    val fixtureApi = remember { FixtureChatApi.load() }
    when (screen) {
        PreviewScreen.CHAT -> ChatPreview(fixtureApi, modifier)
        PreviewScreen.SESSIONS -> SessionsPreview(fixtureApi, modifier)
    }
}

@Composable
private fun ChatPreview(
    fixtureApi: FixtureChatApi,
    modifier: Modifier = Modifier,
) {
    val previewProfileId = "profile-preview"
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

@Composable
private fun SessionsPreview(
    fixtureApi: FixtureChatApi,
    modifier: Modifier = Modifier,
) {
    val previewProfileId = "profile-preview"
    val viewModel = remember {
        SessionsViewModel(
            connectionGeneration = { 0L },
            selectedProfileId = { previewProfileId },
            profileProvider = ProfileProvider { previewProfileId },
            liveStatusSource = PreviewLiveStatusSource(fixtureApi, previewProfileId),
            source = FixtureSessions(fixtureApi),
        )
    }
    SessionsScreen(viewModel = viewModel, modifier = modifier)
}

/** Static live statuses for the preview: the newest session works, the next waits. */
private class PreviewLiveStatusSource(
    fixtureApi: FixtureChatApi,
    private val profileId: String,
) : SessionLiveStatusSource {
    private val snapshot =
        LiveSessionSnapshot(
            statusByStoredId =
                fixtureApi.rows
                    .sortedByDescending { it.lastActivityAt ?: it.startedAt ?: 0.0 }
                    .take(2)
                    .mapIndexed { index, row ->
                        row.id to if (index == 0) SessionLiveStatus.WORKING else SessionLiveStatus.WAITING
                    }.toMap(),
            storedIdByRuntimeId = emptyMap(),
        )

    override suspend fun fetchActiveSessionsSnapshot(connection: SessionLiveConnection): LiveSessionSnapshot = snapshot

    override val sourcedEvents: Flow<SourcedSessionLiveEvent> = emptyFlow()
    override val connectionStatus: StateFlow<ConnectionStatus> = MutableStateFlow(ConnectionStatus.CONNECTED)
    override val selectedProfileIds: Flow<String> = flowOf(profileId)

    override fun currentConnection(profileId: String): SessionLiveConnection = SessionLiveConnection(profileId, 0)
}
