// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.ui.chat

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.data.local.InMemoryAuthStore
import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionListResponse
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.session.ActiveSessionHolder
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.data.ws.HermesWsClient
import com.m57.hermescontrol.data.ws.WsEvent
import com.m57.hermescontrol.data.ws.WsMethods
import com.m57.hermescontrol.ui.chat.fakes.FakeChatGateway
import com.m57.hermescontrol.ui.chat.fakes.FakeChatPersistenceRepository
import com.m57.hermescontrol.ui.chat.fakes.FakeChatTransport
import com.m57.hermescontrol.ui.chat.fakes.FakeSlashUsageStore
import com.m57.hermescontrol.ui.chat.fakes.testChatEnvironment
import com.m57.hermescontrol.ui.common.FakeStringResolver
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Rail delete contract: a delete either removes the row and tells the server, or leaves the row and
 * says why. The bug this file exists for: with no socket the row vanished, the frame went nowhere and
 * the row returned on the next refresh in complete silence.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RailDeleteTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var app: Application
    private lateinit var resolver: FakeStringResolver
    private val fakeTransport = FakeChatTransport().forTests()
    private lateinit var fakeApi: FakeChatGateway
    private lateinit var fakeRepo: FakeChatPersistenceRepository
    private lateinit var fakeSlashUsageStore: FakeSlashUsageStore
    private lateinit var mockApi: com.m57.hermescontrol.data.remote.HermesApi

    private val backgroundId = "bg-session-1"

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        app = mockk(relaxed = true)
        resolver = FakeStringResolver()
        fakeRepo = FakeChatPersistenceRepository()
        fakeSlashUsageStore = FakeSlashUsageStore()
        fakeTransport.status.value = ConnectionStatus.DISCONNECTED

        mockApi = mockk(relaxed = true)
        fakeApi = FakeChatGateway().forTests()
        fakeApi.hermesApi = mockApi
        coEvery { mockApi.getSessions(any(), any(), any(), any(), any(), any()) } returns
            GatewayResponse.success(
                SessionListResponse(
                    sessions =
                        listOf(
                            SessionInfo(
                                id = backgroundId,
                                title = "Background session",
                                created_at = "2026-12-12T10:00:00Z",
                                message_count = 4,
                            ),
                        ),
                    total = 1,
                ),
            )
    }

    @AfterEach
    fun tearDown() {
        createdViewModels.forEach { it.viewModelScope.cancel() }
        createdViewModels.clear()
        Dispatchers.resetMain()
        ActiveSessionHolder.clear()
        unmockkAll()
        HermesWsClient.cancelBackgroundWorkForTest()
    }

    private val createdViewModels = mutableListOf<ChatViewModel>()

    private fun createViewModel(): ChatViewModel =
        ChatViewModel(
            testChatEnvironment(fakeSlashUsageStore),
            resolver,
            false,
            fakeRepo,
            fakeSlashUsageStore,
            testDispatcher,
            io = testDispatcher,
            mainDispatcher = testDispatcher,
            wsClient = fakeTransport,
            api = fakeApi,
            selectedGatewayId = { "profile-a" },
            selectedProfileIds = MutableStateFlow("profile-a"),
            store =
                InMemoryAuthStore().apply {
                    setToken("test-token")
                    setSelectedProfileId("profile-a")
                    setAutoReconnect(false)
                },
        ).also { createdViewModels += it }

    private suspend fun kotlinx.coroutines.test.TestScope.seedRail(viewModel: ChatViewModel) {
        viewModel.refreshSessions()
        advanceUntilIdle()
        check(viewModel.uiState.value.sessions.any { it.id == backgroundId }) {
            "rail did not load the seeded session"
        }
    }

    @Test
    fun deleteWithNoConnectionKeepsTheRowAndExplains() =
        runTest {
            val viewModel = createViewModel()
            advanceUntilIdle()
            seedRail(viewModel)

            viewModel.deleteRailSession(backgroundId)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(
                state.sessions.any { it.id == backgroundId },
                "the row must stay when the delete cannot be sent",
            )
            assertFalse(
                fakeTransport.sends.any { it.method == WsMethods.SESSION_DELETE },
                "no delete frame may be sent over a dead socket",
            )
            val message = state.transcript.errorMessage
            assertNotNull(message, "a refused delete has to say something")
            assertTrue(message!!.startsWith("Delete failed:"), "unexpected message: $message")
        }

    @Test
    fun deleteOnAConnectedSocketSendsAndDropsTheRow() =
        runTest {
            val viewModel = createViewModel()
            advanceUntilIdle()
            seedRail(viewModel)
            fakeTransport.status.value = ConnectionStatus.CONNECTED

            viewModel.deleteRailSession(backgroundId)
            // Answer the frame before virtual time reaches the delete deadline.
            fakeTransport.eventFlow.emit(
                WsEvent.RpcResult(fakeTransport.sendIds.last(), mapOf("ok" to true)),
            )
            advanceUntilIdle()

            assertEquals(
                listOf(backgroundId),
                fakeTransport.sends
                    .filter { it.method == WsMethods.SESSION_DELETE }
                    .map { it.params["session_id"] },
                "exactly one delete frame, addressed by the stored id",
            )
            assertFalse(viewModel.uiState.value.sessions.any { it.id == backgroundId })
        }

    @Test
    fun deleteTheGatewayNeverAnswersComesBackWithAMessage() =
        runTest {
            val viewModel = createViewModel()
            advanceUntilIdle()
            seedRail(viewModel)
            fakeTransport.status.value = ConnectionStatus.CONNECTED

            viewModel.deleteRailSession(backgroundId)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(
                state.sessions.any { it.id == backgroundId },
                "an unanswered delete must not delete the row locally",
            )
            val message = state.transcript.errorMessage
            assertNotNull(message, "an unanswered delete has to say so")
            assertTrue(
                message!!.startsWith("Delete failed: no answer"),
                "unexpected message: $message",
            )
        }
}
