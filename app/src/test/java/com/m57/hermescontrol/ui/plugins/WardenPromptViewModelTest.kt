package com.m57.hermescontrol.ui.plugins

import com.m57.hermescontrol.data.remote.PluginPromptClient
import com.m57.hermescontrol.data.remote.PluginPromptField
import com.m57.hermescontrol.data.remote.PluginPromptPending
import com.m57.hermescontrol.data.remote.PluginPromptSpec
import com.m57.hermescontrol.data.remote.PluginPromptSubmitResult
import com.m57.hermescontrol.data.ws.ConnectionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WardenPromptViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        WardenPollingGate.leavePage()
        Dispatchers.resetMain()
    }

    private fun viewModel(
        client: PluginPromptClient,
        connectionStatus: MutableStateFlow<ConnectionStatus> = MutableStateFlow(ConnectionStatus.CONNECTED),
        pause: WardenPollingPause = FixedPause(false),
    ): WardenPromptViewModel =
        WardenPromptViewModel(
            surfaceId = "desktop-pylon-0123456789abcdef",
            ioDispatcher = testDispatcher,
            clientProvider = { client },
            connectionStatus = connectionStatus,
            pollingPause = pause,
            pollIntervalMillis = 60_000L,
        )

    @Test
    fun `pending prompt is acknowledged shown and answered exactly once`() =
        runBlocking {
            val client = FakePromptClient()
            val vm = viewModel(client)

            vm.start()
            withTimeout(5_000) { vm.uiState.first { it.prompt != null } }

            assertEquals(listOf("prm_1"), client.acked)
            assertEquals("prm_1", vm.uiState.value.prompt?.id)

            vm.answer(mapOf("password" to "secret"))

            withTimeout(5_000) { vm.uiState.first { it.prompt == null && !it.submitting } }
            assertEquals(listOf(mapOf("password" to "secret")), client.answerValues)
            assertEquals(1, client.pendingCalls)
            vm.stop()
        }

    @Test
    fun `unsupported prompt opens warden page and does not acknowledge`() =
        runBlocking {
            val client = FakePromptClient(pending = PluginPromptPending.Unsupported("prm_hardware"))
            val vm = viewModel(client)

            vm.start()
            withTimeout(5_000) { vm.uiState.first { it.openWardenPage } }

            assertTrue(vm.uiState.value.openWardenPage)
            assertNull(vm.uiState.value.prompt)
            assertTrue(client.acked.isEmpty())
            assertEquals(1, client.pendingCalls)
        }

    @Test
    fun `paused gate and disconnected session do not poll`() =
        runBlocking {
            val pausedClient = FakePromptClient()
            val pausedVm = viewModel(pausedClient, pause = FixedPause(true))
            pausedVm.start()
            withTimeout(5_000) { pausedVm.uiState.first { !pausedVm.uiState.value.openWardenPage } }
            assertTrue(pausedClient.pendingCalls == 0)
            pausedVm.stop()

            val offlineClient = FakePromptClient()
            val offlineVm = viewModel(offlineClient, connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED))
            offlineVm.start()
            assertTrue(offlineClient.pendingCalls == 0)
            offlineVm.stop()
        }

    @Test
    fun `retry clears handled id so the prompt can be shown again`() =
        runBlocking {
            val client = FakePromptClient(answerResult = PluginPromptSubmitResult.Retry("Wrong password"))
            val vm = viewModel(client)

            vm.start()
            withTimeout(5_000) { vm.uiState.first { it.prompt != null } }
            vm.answer(mapOf("password" to "wrong"))
            withTimeout(5_000) { vm.uiState.first { it.errorMessage == "Wrong password" } }

            assertFalse(vm.uiState.value.submitting)
            assertEquals("Wrong password", vm.uiState.value.errorMessage)
            vm.stop()
        }
}

private class FixedPause(override val paused: Boolean) : WardenPollingPause

private class FakePromptClient(
    var pending: PluginPromptPending =
        PluginPromptPending.Prompt(
            PluginPromptSpec(
                id = "prm_1",
                kind = "unlock",
                fields = listOf(PluginPromptField("password", "Master password")),
            ),
        ),
    var answerResult: PluginPromptSubmitResult = PluginPromptSubmitResult.Done,
) : PluginPromptClient {
    override val pluginId: String = "hermes-warden"
    var pendingCalls: Int = 0
    val acked = mutableListOf<String>()
    val answerValues = mutableListOf<Map<String, String>>()
    var cancelCalls: Int = 0

    override suspend fun pending(): PluginPromptPending {
        pendingCalls += 1
        return pending
    }

    override suspend fun ack(promptId: String): Boolean {
        acked += promptId
        return true
    }

    override suspend fun answer(
        prompt: PluginPromptSpec,
        values: Map<String, String>,
    ): PluginPromptSubmitResult {
        answerValues += values
        return answerResult
    }

    override suspend fun cancel(prompt: PluginPromptSpec): PluginPromptSubmitResult {
        cancelCalls += 1
        return PluginPromptSubmitResult.Done
    }
}
