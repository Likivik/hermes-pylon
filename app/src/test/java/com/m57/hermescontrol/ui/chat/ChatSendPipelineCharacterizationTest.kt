package com.m57.hermescontrol.ui.chat

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.data.local.InMemoryAuthStore
import com.m57.hermescontrol.data.remote.installAttachmentReader
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.data.ws.WsEvent
import com.m57.hermescontrol.data.ws.WsMethods
import com.m57.hermescontrol.ui.chat.fakes.FakeChatGateway
import com.m57.hermescontrol.ui.chat.fakes.FakeChatPersistenceRepository
import com.m57.hermescontrol.ui.chat.fakes.FakeChatTransport
import com.m57.hermescontrol.ui.chat.fakes.FakeSlashUsageStore
import com.m57.hermescontrol.ui.chat.fakes.testChatEnvironment
import com.m57.hermescontrol.ui.common.FakeStringResolver
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Characterisation net for the send pipeline, written before it is cut out of the ViewModel.
 *
 * `sendMessage` is 183 lines and had **no** test that named its routing decisions: refuse, dispatch a
 * slash command, open the model picker, submit a prompt, or redirect into a running turn. The 169 tests
 * in `ChatViewModelTest` exercise sends incidentally, as a step towards something else, so a rewrite
 * could preserve their outcomes and still send the wrong RPC.
 *
 * Six scenarios, one per decision. Run against both sides of the extraction.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatSendPipelineCharacterizationTest {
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
        installAttachmentReader(null)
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
        fakeTransport.eventFlow.emit(
            WsEvent.RpcResult(createId, mapOf("session_id" to "s-1", "execution_generation" to 1)),
        )
        advanceUntilIdle()
        check(vm.uiState.value.currentSessionId == "s-1") { "session not installed" }
        return vm
    }

    @Test
    fun `session create uses the canonical gui source`() =
        runTest {
            createViewModel()
            advanceUntilIdle()
            fakeTransport.status.value = ConnectionStatus.CONNECTED
            fakeTransport.eventFlow.emit(WsEvent.GatewayReady(null))
            advanceUntilIdle()

            createdViewModels.single().createNewSession()
            advanceUntilIdle()

            val create = fakeTransport.sends.single { it.method == WsMethods.SESSION_CREATE }
            assertEquals("gui", (create.params["source"] as JsonPrimitive).content)
        }

    @Test
    fun `a send before a session exists is refused`() =
        runTest {
            val vm = createViewModel()
            advanceUntilIdle()

            assertFalse(vm.sendMessage("hello"), "no session, no send")
            advanceUntilIdle()
            assertTrue(fakeTransport.sentMessages.isEmpty())
        }

    @Test
    fun `blank text with no attachments is refused`() =
        runTest {
            val vm = viewModelWithSession()

            assertFalse(vm.sendMessage("   "))
            advanceUntilIdle()
            assertTrue(fakeTransport.sentMessages.isEmpty())
        }

    @Test
    fun `a slash command is never submitted as a prompt`() =
        runTest {
            val vm = viewModelWithSession()

            assertTrue(vm.sendMessage("/status"), "a slash command is accepted")
            advanceUntilIdle()

            assertTrue(
                fakeTransport.sentMessages.none { it.text.contains("/status") },
                "the text must not reach prompt.submit",
            )
        }

    @Test
    fun `a bare slash model opens the picker instead of sending`() =
        runTest {
            val vm = viewModelWithSession()

            assertTrue(vm.sendMessage("/model"))
            advanceUntilIdle()

            assertTrue(vm.uiState.value.showModelPicker, "the picker is open")
            assertTrue(fakeTransport.sentMessages.isEmpty())
        }

    @Test
    fun `a normal send shows the user message before the network answers`() =
        runTest {
            val vm = viewModelWithSession()

            assertEquals(true, vm.sendMessage("hello"))
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals("hello", state.messages.last().content)
            assertEquals(MessageRole.USER, state.messages.last().role)
            assertTrue(state.isAgentTyping, "the turn is marked active")
            assertEquals("hello", fakeTransport.sentMessages.last().text)
            assertTrue(fakeTransport.redirects.isEmpty())
        }

    @Test
    fun `a send during an active turn redirects instead of submitting`() =
        runTest {
            val vm = viewModelWithSession()
            vm.sendMessage("first")
            advanceUntilIdle()

            // A turn is running: the backend said so, and nothing has completed it.
            fakeTransport.eventFlow.emit(WsEvent.MessageStart("s-1"))
            advanceUntilIdle()

            vm.sendMessage("follow-up")
            advanceUntilIdle()

            assertEquals(1, fakeTransport.redirects.size, "one redirect")
            assertEquals("follow-up", fakeTransport.redirects.single().text)
            assertEquals(1, fakeTransport.sentMessages.size, "nothing was submitted")
        }

    @Test
    fun `an image is staged before the prompt is submitted`() =
        runTest {
            installAttachmentReader { "QUJD" }
            // Hold the attach open: the prompt must not be submitted while it is in flight.
            val gate = CompletableDeferred<Any?>()
            fakeTransport.onRequest = { method, _, _ ->
                when (method) {
                    WsMethods.PROJECTS_TREE ->
                        CompletableDeferred<Any?>(
                            mapOf(
                                "projects" to emptyList<Any>(),
                                "active_id" to null,
                                "scoped_session_ids" to emptyList<String>(),
                            ),
                        )
                    WsMethods.IMAGE_ATTACH_BYTES -> gate
                    else -> error("unexpected request: $method")
                }
            }
            val vm = viewModelWithSession()
            vm.addAttachment(uri = "content://pic", name = "pic.png", mimeType = "image/png", size = 4)

            vm.sendMessage("what is this")
            advanceUntilIdle()

            // Ordering is the point: a fire-and-forget attach raced prompt.submit and the image was
            // dropped (#526). Nothing may be submitted while the attach is still open.
            assertTrue(fakeTransport.sentMessages.isEmpty(), "the prompt waits for the attach")

            gate.complete(mapOf("attached" to true))
            advanceUntilIdle()

            assertEquals("what is this", fakeTransport.sentMessages.single().text)
        }

    @Test
    fun `a file attachment is embedded as a ref ahead of the text`() =
        runTest {
            installAttachmentReader { "QUJD" }
            fakeTransport.onRequest = { _, _, _ ->
                CompletableDeferred<Any?>(mapOf("ref_text" to "@file:report.pdf"))
            }
            val vm = viewModelWithSession()
            vm.addAttachment(uri = "content://doc", name = "report.pdf", mimeType = "application/pdf", size = 4)

            vm.sendMessage("summarise")
            advanceUntilIdle()

            assertEquals("@file:report.pdf\n\nsummarise", fakeTransport.sentMessages.single().text)
        }

    @Test
    fun `an unreadable attachment is skipped and the text still goes`() =
        runTest {
            installAttachmentReader { null }
            val vm = viewModelWithSession()
            vm.addAttachment(uri = "content://gone", name = "gone.bin", mimeType = "application/octet-stream", size = 4)

            vm.sendMessage("still here")
            advanceUntilIdle()

            assertTrue(
                fakeTransport.requests.none { it.method == WsMethods.IMAGE_ATTACH_BYTES },
                "no attach call for an unreadable file",
            )
            assertEquals("still here", fakeTransport.sentMessages.single().text)
        }
}
