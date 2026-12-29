package com.m57.hermescontrol.ui.process

import com.m57.hermescontrol.data.model.ProcessInfo
import com.m57.hermescontrol.data.session.ActiveSessionHolder
import com.m57.hermescontrol.data.ws.WsMethods
import com.m57.hermescontrol.util.HermesLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProcessesViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        ActiveSessionHolder.set("sess-1")
    }

    @AfterEach
    fun tearDown() {
        ActiveSessionHolder.set(null)
        Dispatchers.resetMain()
    }

    @Test
    fun `process list parses running and exited entries`() {
        val raw =
            mapOf(
                "processes" to
                    listOf(
                        mapOf(
                            "session_id" to "p1",
                            "command" to "python train.py --epochs 10",
                            "pid" to 1234,
                            "status" to "running",
                            "uptime_seconds" to 95,
                            "cwd" to "/work",
                        ),
                        mapOf(
                            "session_id" to "p2",
                            "command" to "echo done",
                            "status" to "exited",
                            "exit_code" to 0,
                        ),
                    ),
            )

        val vm =
            ProcessesViewModel { method, _ ->
                assertEquals(WsMethods.PROCESS_LIST, method)
                CompletableDeferred(raw)
            }
        vm.load()

        val procs = vm.uiState.value.processes
        assertEquals(2, procs.size)

        val running = procs[0]
        assertEquals("p1", running.sessionId)
        assertTrue(running.isRunning)
        assertEquals(1234, running.pid)
        assertEquals("python train.py --epochs 10", running.command)
        assertEquals("python train.py --epochs 10", running.title)

        val exited = procs[1]
        assertEquals("p2", exited.sessionId)
        assertFalse(exited.isRunning)
        assertEquals(0, exited.exitCode)
        assertEquals("echo done", exited.title)
    }

    @Test
    fun `cancelled process load reports nothing`() {
        val pending = CompletableDeferred<Any?>()
        HermesLog.ring.clear()
        val vm = ProcessesViewModel { _, _ -> pending }

        vm.load()
        pending.cancel()

        assertNull(vm.uiState.value.error)
        assertTrue(HermesLog.records.value.isEmpty())
    }

    @Test
    fun `cancelled process kill rethrows without reporting or toast`() {
        val pending = CompletableDeferred<Any?>()
        HermesLog.ring.clear()
        val vm =
            ProcessesViewModel { method, _ ->
                when (method) {
                    WsMethods.PROCESS_KILL -> pending
                    else -> CompletableDeferred(mapOf("processes" to emptyList<Any>()))
                }
            }

        vm.kill("p1")
        pending.cancel()

        assertEquals("p1", vm.uiState.value.killingId)
        assertNull(vm.uiState.value.toastMessage)
        assertTrue(HermesLog.records.value.isEmpty())
    }

    @Test
    fun `failed process kill reports once and shows fixed safe toast`() {
        val failed = CompletableDeferred<Any?>()
        failed.completeExceptionally(IllegalStateException("raw secret failure"))
        HermesLog.ring.clear()
        val vm =
            ProcessesViewModel { method, _ ->
                when (method) {
                    WsMethods.PROCESS_KILL -> failed
                    else -> CompletableDeferred(mapOf("processes" to emptyList<Any>()))
                }
            }

        vm.kill("p1")

        assertNull(vm.uiState.value.killingId)
        assertEquals("Could not kill process", vm.uiState.value.toastMessage)
        val records = HermesLog.records.value
        assertEquals(1, records.size)
        assertEquals("ProcessesViewModel", records.single().component)
        assertEquals("kill process", records.single().message)
        assertEquals("IllegalStateException", records.single().errorType)
        assertTrue(records.single().diagnosticId != null)
        assertFalse(records.single().render().contains("raw secret failure"))
    }

    @Test
    fun `kill issues process kill with session-scoped params then refreshes`() {
        var listCalls = 0
        var killParams: Map<String, Any>? = null

        val vm =
            ProcessesViewModel { method, params ->
                when (method) {
                    WsMethods.PROCESS_KILL -> {
                        killParams = params
                        CompletableDeferred(mapOf("killed" to true))
                    }

                    else -> {
                        listCalls++
                        CompletableDeferred(mapOf("processes" to emptyList<Any>()))
                    }
                }
            }
        vm.kill("p1")

        assertEquals("p1", (killParams?.get("process_id") as? JsonPrimitive)?.content)
        assertEquals("sess-1", (killParams?.get("session_id") as? JsonPrimitive)?.content)
        // list is called once on init (session emitted) + once after kill refresh
        assertTrue(listCalls >= 2)
        assertNull(vm.uiState.value.killingId)
    }

    @Test
    fun `fromMap returns null when session_id missing`() {
        val parsed = ProcessInfo.fromMap(mapOf("command" to "ls"))
        assertNull(parsed)
    }
}
