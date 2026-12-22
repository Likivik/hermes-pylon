package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.local.InMemoryAuthStore
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.ui.chat.fakes.FakeChatGateway
import com.m57.hermescontrol.ui.chat.fakes.FakeChatPersistenceRepository
import com.m57.hermescontrol.ui.chat.fakes.FakeChatTransport
import com.m57.hermescontrol.ui.chat.fakes.FakeSlashUsageStore
import com.m57.hermescontrol.ui.chat.fakes.testChatEnvironment
import com.m57.hermescontrol.ui.common.FakeStringResolver
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Guards the construction-time invariant: `ChatViewModel` construction assigns fields only, and
 * all startup work runs from [ChatViewModel.start] once the object exists.
 *
 * The web boot crash that motivated this test: on wasmJs the main dispatcher ran the collector
 * launched from `init` inline, while the lazily-declared project-tree repository was still an
 * uninitialised delegate, so the first read trapped with `dereferencing null pointer`. An
 * unconfined Main reproduces that inline execution on the JVM.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelColdConstructionTest {
    private val unconfined = UnconfinedTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(unconfined)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newViewModel(): ChatViewModel {
        val transport =
            FakeChatTransport().forTests().apply { status.value = ConnectionStatus.DISCONNECTED }
        val store =
            InMemoryAuthStore().apply {
                setSelectedProfileId("profile-a")
                setToken("test-token")
                setAutoReconnect(false)
            }
        val slashUsageStore = FakeSlashUsageStore()
        val gateway = FakeChatGateway(mockk(relaxed = true)).apply { selectedProfileId = "profile-a" }
        return ChatViewModel(
            environment = testChatEnvironment(slashUsageStore),
            resolver = FakeStringResolver(),
            startCleanup = false,
            repo = FakeChatPersistenceRepository(),
            slashUsageStore = slashUsageStore,
            searchDispatcher = unconfined,
            io = unconfined,
            mainDispatcher = unconfined,
            wsClient = transport,
            api = gateway,
            store = store,
        )
    }

    @Test
    fun `construction on an eager main does not touch collaborators before they exist`() {
        // Must not throw: every property is initialised before start() runs any collector.
        val viewModel = newViewModel()
        assertTrue(viewModel.uiState.value.messages.isEmpty())
    }

    @Test
    fun `start runs the startup collectors and is idempotent`() {
        val viewModel = newViewModel()
        viewModel.start()
        // A second call is harmless - the factory and a preview host can both call it.
        viewModel.start()
        assertTrue(viewModel.uiState.value.messages.isEmpty())
    }
}
