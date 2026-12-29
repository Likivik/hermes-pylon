package com.m57.hermescontrol.ui.billing

import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.data.ws.HermesWsClient
import com.m57.hermescontrol.data.ws.WsSocket
import com.m57.hermescontrol.util.HermesLog
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BillingViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        HermesWsClient.cancelBackgroundWorkForTest()
        HermesWsClient.resetForTest()
        HermesWsClient.resetRequestCounterForTest(rejectInflight = true)
        val socket = mockk<WsSocket>(relaxed = true)
        every { socket.send(any()) } returns true
        HermesWsClient.installConnection(socket, "profile-a")
    }

    @AfterEach
    fun tearDown() {
        HermesWsClient.cancelBackgroundWorkForTest()
        HermesWsClient.resetForTest()
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun `cancelled billing actions report nothing`() {
        val actions =
            listOf<(BillingViewModel) -> Unit>(
                { it.preview("basic") },
                { it.upgrade("basic") },
                { it.change(subscriptionTypeId = "basic") },
                { it.resume() },
            )
        for (action in actions) {
            HermesWsClient.resetRequestCounterForTest(rejectInflight = true)
            HermesLog.ring.clear()
            val viewModel = BillingViewModel()
            val job = viewModel.viewModelScope.coroutineContext[Job]!!

            action(viewModel)
            viewModel.viewModelScope.cancel()
            runBlocking { job.join() }

            assertNull(viewModel.uiState.value.errorMessage)
            assertTrue(HermesLog.records.value.none { it.component == "ui" })
        }
    }
}
