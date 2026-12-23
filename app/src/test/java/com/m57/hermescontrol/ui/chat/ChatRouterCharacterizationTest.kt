package com.m57.hermescontrol.ui.chat

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.data.local.InMemoryAuthStore
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.data.ws.WsEvent
import com.m57.hermescontrol.ui.chat.fakes.FakeChatGateway
import com.m57.hermescontrol.ui.chat.fakes.FakeChatPersistenceRepository
import com.m57.hermescontrol.ui.chat.fakes.FakeChatTransport
import com.m57.hermescontrol.ui.chat.fakes.FakeSlashUsageStore
import com.m57.hermescontrol.ui.chat.fakes.testChatEnvironment
import com.m57.hermescontrol.ui.common.FakeStringResolver
import io.mockk.mockk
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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Characterisation net for the event router, before it is cut out of the ViewModel.
 *
 * `handleWsEvent` is 342 lines and `handleRpcResult` is 325. Moving either without a net means the
 * extraction's correctness is judged by reading a diff. These scenarios pin the behaviour that must
 * survive the move: which events reach the transcript, which are ignored by session identity, and what
 * a completed turn leaves behind.
 *
 * Deliberately narrow. A broad harness in this module would duplicate the 169 tests in
 * `ChatViewModelTest`; this file exists to be *run against both sides* of the extraction.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatRouterCharacterizationTest {
    private val testDispatcher = StandardTestDispatcher()
    private val fakeTransport = FakeChatTransport().forTests()
    private val fakeApi = FakeChatGateway().forTests()
    private lateinit var app: Application
    private lateinit var resolver: FakeStringResolver
    private lateinit var testAuth: InMemoryAuthStore
    private lateinit var fakeRepo: FakeChatPersistenceRepository
    private lateinit var fakeSlashUsageStore: FakeSlashUsageStore
    private val createdViewModels = mutableListOf<ChatViewModel>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        testAuth =
            InMemoryAuthStore().apply {
                setToken("test-token")
                setSelectedProfileId("profile-test")
                setTypingEffectEnabled(false)
                setTypingEffectDelayMs(0)
                setAutoReconnect(false)
            }

        app = mockk(relaxed = true)
        resolver = FakeStringResolver()
        fakeRepo = FakeChatPersistenceRepository()
        fakeSlashUsageStore = FakeSlashUsageStore()
        fakeTransport.status.value = ConnectionStatus.DISCONNECTED
    }

    @AfterEach
    fun tearDown() {
        createdViewModels.forEach { it.viewModelScope.cancel() }
        createdViewModels.clear()
        Dispatchers.resetMain()
    }

    private fun createViewModel(): ChatViewModel =
        ChatViewModel(
            testChatEnvironment(fakeSlashUsageStore),
            resolver,
            false,
            fakeRepo,
            fakeSlashUsageStore,
            testDispatcher,
            io = testDispatcher,
            wsClient = fakeTransport,
            api = fakeApi,
            selectedGatewayId = { "profile-test" },
            selectedProfileIds = MutableStateFlow("profile-test"),
            store = testAuth,
        ).also { it.start() }.also { createdViewModels += it }

    /** Gateway up, one session created through the real request path. */
    private suspend fun TestScope.viewModelWithSession(): ChatViewModel {
        val vm = createViewModel()
        advanceUntilIdle()
        fakeTransport.status.value = ConnectionStatus.CONNECTED
        fakeTransport.eventFlow.emit(WsEvent.GatewayReady(null))
        advanceUntilIdle()

        vm.createNewSession()
        advanceUntilIdle()
        val createId = "req-id-${fakeTransport.sendCount}"
        fakeTransport.eventFlow.emit(WsEvent.RpcResult(createId, mapOf("session_id" to "s-1")))
        advanceUntilIdle()
        check(vm.uiState.value.currentSessionId == "s-1") { "session not installed" }
        return vm
    }

    @Test
    fun `a streamed turn lands in the transcript and clears the typing flag`() =
        runTest {
            val vm = viewModelWithSession()

            vm.sendMessage("hello")
            advanceUntilIdle()

            fakeTransport.eventFlow.emit(WsEvent.MessageStart("s-1"))
            advanceUntilIdle()
            fakeTransport.eventFlow.emit(WsEvent.MessageToken("hello", "s-1"))
            advanceUntilIdle()
            fakeTransport.eventFlow.emit(WsEvent.MessageToken(" world", "s-1"))
            advanceUntilIdle()
            fakeTransport.eventFlow.emit(WsEvent.MessageComplete("hello world", "s-1"))
            advanceUntilIdle()

            val state = vm.uiState.value
            val assistant = state.messages.lastOrNull { it.role == MessageRole.ASSISTANT }
            assertEquals("hello world", assistant?.content)
            assertFalse(state.isAgentTyping, "the turn is over")
            assertTrue(state.hasConnectedOnce)
        }

    @Test
    fun `tokens addressed to another session are ignored`() =
        runTest {
            val vm = viewModelWithSession()

            fakeTransport.eventFlow.emit(WsEvent.MessageStart("other"))
            advanceUntilIdle()
            fakeTransport.eventFlow.emit(WsEvent.MessageToken("leaked", "other"))
            advanceUntilIdle()

            val state = vm.uiState.value
            assertTrue(
                state.messages.none {
                    it.content.contains("leaked")
                },
                "nothing from another session may reach the transcript",
            )
        }

    @Test
    fun `a result that matches no pending request changes nothing`() =
        runTest {
            val vm = viewModelWithSession()
            val before = vm.uiState.value

            fakeTransport.eventFlow.emit(WsEvent.RpcResult("never-sent", mapOf("session_id" to "s-9")))
            advanceUntilIdle()

            assertEquals(before.currentSessionId, vm.uiState.value.currentSessionId)
            assertEquals(before.messages.size, vm.uiState.value.messages.size)
        }
}
