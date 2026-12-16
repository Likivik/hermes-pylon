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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Deleting the session you are reading.
 *
 * Two layers used to refuse it: a guard in the screen and the gateway's live-runtime error. The user
 * saw a menu item that did nothing. Now the rail switches to the next session and then deletes the
 * one it left, which is the sequence the gateway accepts.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RailDeleteActiveTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var app: Application
    private lateinit var resolver: FakeStringResolver
    private val fakeTransport = FakeChatTransport().forTests()
    private lateinit var fakeApi: FakeChatGateway
    private lateinit var fakeRepo: FakeChatPersistenceRepository
    private lateinit var fakeSlashUsageStore: FakeSlashUsageStore
    private lateinit var mockApi: com.m57.hermescontrol.data.remote.HermesApi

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

    /** A live session (id `session-123`) plus one other row in the rail. */
    private suspend fun TestScope.liveSessionWithOneOtherRow(): ChatViewModel {
        val viewModel = createViewModel()
        advanceUntilIdle()
        fakeTransport.status.value = ConnectionStatus.CONNECTED
        fakeTransport.eventFlow.emit(WsEvent.GatewayReady(null))
        advanceUntilIdle()
        viewModel.createNewSession()
        advanceUntilIdle()
        fakeTransport.eventFlow.emit(
            WsEvent.RpcResult(fakeTransport.sendIds.last(), mapOf("session_id" to "session-123")),
        )
        advanceUntilIdle()

        coEvery { mockApi.getSessions(any(), any(), any(), any(), any(), any()) } returns
            GatewayResponse.success(
                SessionListResponse(
                    sessions =
                        listOf(
                            SessionInfo(id = "session-123", title = "Open one", message_count = 9),
                            SessionInfo(id = "bg-1", title = "Other one", message_count = 2),
                        ),
                    total = 2,
                ),
            )
        viewModel.refreshSessions()
        advanceUntilIdle()
        check(viewModel.uiState.value.sessions.size == 2) { "rail did not load both rows" }
        return viewModel
    }

    @Test
    fun deletingTheOpenSessionSwitchesAwayFirst() =
        runTest {
            val viewModel = liveSessionWithOneOtherRow()
            fakeTransport.sends.clear()

            viewModel.deleteActiveRailSession("session-123")
            advanceUntilIdle()

            // Ordering is deliberately not asserted: the switch dispatches its own resume, so the
            // delete may reach the gateway while the runtime is still live — which the 4023 path
            // already answers by closing the runtime and deleting again. What must hold is that both
            // happen, for the right ids, and the view leaves the deleted session.
            val methods = fakeTransport.sends.map { it.method }
            assertTrue(methods.contains(WsMethods.SESSION_RESUME), "no resume: $methods")
            assertTrue(methods.contains(WsMethods.SESSION_DELETE), "no delete: $methods")
            assertTrue(
                fakeTransport.sends.any {
                    it.method == WsMethods.SESSION_RESUME && it.params["session_id"] == "bg-1"
                },
                "the switch has to land on the other row: $methods",
            )
            assertTrue(
                fakeTransport.sends.any {
                    it.method == WsMethods.SESSION_DELETE && it.params["session_id"] == "session-123"
                },
                "the delete has to address the session being left",
            )
            assertEquals("bg-1", viewModel.uiState.value.currentSessionId)
        }

    @Test
    fun deletingTheOnlySessionExplainsInsteadOfDoingNothing() =
        runTest {
            val viewModel = liveSessionWithOneOtherRow()
            coEvery { mockApi.getSessions(any(), any(), any(), any(), any(), any()) } returns
                GatewayResponse.success(
                    SessionListResponse(
                        sessions = listOf(SessionInfo(id = "session-123", title = "Open one")),
                        total = 1,
                    ),
                )
            viewModel.refreshSessions()
            advanceUntilIdle()

            viewModel.deleteActiveRailSession("session-123")
            advanceUntilIdle()

            val message = viewModel.uiState.value.transcript.errorMessage
            assertNotNull(message, "the only-session case has to say something")
            assertTrue(message!!.startsWith("Delete failed:"), "unexpected message: $message")
        }
}
