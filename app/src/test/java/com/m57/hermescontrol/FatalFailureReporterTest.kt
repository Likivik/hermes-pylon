package com.m57.hermescontrol

import com.m57.hermescontrol.ui.common.FatalFailureReporterInstaller
import com.m57.hermescontrol.util.FatalFailureReporter
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.LogSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Android/JVM outermost fatal installation reports once, chains to the previous
 * handler with the exact thread/throwable, and never swallows termination.
 */
class FatalFailureReporterTest {
    private var savedHandler: Thread.UncaughtExceptionHandler? = null

    @BeforeEach
    fun reset() {
        savedHandler = Thread.getDefaultUncaughtExceptionHandler()
        HermesLog.ring.clear()
        HermesLog.clearInstalledSinks()
    }

    @AfterEach
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(savedHandler)
        HermesLog.ring.clear()
        HermesLog.clearInstalledSinks()
    }

    @Test
    fun `fatal report is created once and previous handler gets the identical thread and throwable once`() {
        val seen = mutableListOf<Pair<Thread, Throwable>>()
        Thread.setDefaultUncaughtExceptionHandler { thread, error -> seen += thread to error }
        val installer = FatalFailureReporterInstaller()

        assertTrue(installer.install())
        assertFalse(installer.install(), "installation must be idempotent")

        val crashThread = Thread("fatal-test-thread")
        val crash = IllegalStateException("root crash")
        val handler = Thread.getDefaultUncaughtExceptionHandler()
        assertNotNull(handler)
        handler!!.uncaughtException(crashThread, crash)

        assertEquals(1, seen.size)
        assertSame(crashThread, seen.single().first)
        assertSame(crash, seen.single().second)

        val records = HermesLog.records.value
        assertEquals(1, records.size)
        val record = records.single()
        assertEquals(LogSeverity.ERROR, record.severity)
        assertEquals("fatal", record.component)
        assertEquals("uncaught failure", record.message)
        assertEquals("IllegalStateException", record.errorType)
        assertNotNull(record.diagnosticId)
        assertTrue(record.diagnosticId!!.startsWith("pf-"))
    }

    @Test
    fun `previous handler is still called when the reporter throws`() {
        val seen = mutableListOf<Pair<Thread, Throwable>>()
        Thread.setDefaultUncaughtExceptionHandler { thread, error -> seen += thread to error }
        val throwingReporter =
            FatalFailureReporter {
                throw RuntimeException("reporter failed")
            }
        val installer = FatalFailureReporterInstaller(throwingReporter)

        installer.install()

        val crashThread = Thread("fatal-reporter-failure-thread")
        val crash = IllegalArgumentException("original crash")
        val handler = Thread.getDefaultUncaughtExceptionHandler()
        assertNotNull(handler)
        handler!!.uncaughtException(crashThread, crash)

        assertEquals(1, seen.size)
        assertSame(crashThread, seen.single().first)
        assertSame(crash, seen.single().second)
        assertTrue(HermesLog.records.value.isEmpty())
    }

    @Test
    fun `root coroutine failure is reported once through the outermost handler`() {
        val calls = AtomicInteger(0)
        val latch = CountDownLatch(1)
        Thread.setDefaultUncaughtExceptionHandler { _, _ ->
            calls.incrementAndGet()
            latch.countDown()
        }
        val installer = FatalFailureReporterInstaller()
        installer.install()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch {
            throw IllegalArgumentException("coroutine root crash")
        }

        assertTrue(latch.await(10, TimeUnit.SECONDS), "the uncaught coroutine failure was not delegated")
        // Let the coroutine machinery finish any remaining unwind before counting.
        Thread.sleep(100)

        assertEquals(1, calls.get(), "root coroutine failure must delegate to the previous handler once")
        val records = HermesLog.records.value
        assertEquals(1, records.size, "root coroutine failure must not be double-reported")
        val record = records.single()
        assertEquals("fatal", record.component)
        assertEquals("uncaught failure", record.message)
        assertEquals("IllegalArgumentException", record.errorType)
        assertTrue(record.diagnosticId!!.startsWith("pf-"))
    }
}
