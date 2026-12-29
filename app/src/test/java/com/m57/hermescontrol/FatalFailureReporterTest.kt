package com.m57.hermescontrol

import com.m57.hermescontrol.ui.common.FatalFailureReporterInstaller
import com.m57.hermescontrol.util.FatalFailureReporter
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.LogSeverity
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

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
        val java = File(System.getProperty("java.home"), "bin/java").path
        val classpath = System.getProperty("java.class.path")
        assertNotNull(classpath, "test JVM did not expose java.class.path")

        // The Android unit-test classpath is too large for the argv limit, so
        // hand java the same classpath through an @argfile.
        val argFile = Files.createTempFile("fatal-coroutine-probe", ".args")
        val process =
            try {
                argFile.toFile().writeText("-cp\n$classpath\n${FatalCoroutineCrashProbe::class.java.name}\n")
                ProcessBuilder(java, "@${argFile.toAbsolutePath()}")
                    .redirectErrorStream(true)
                    .start()
            } catch (error: Throwable) {
                Files.deleteIfExists(argFile)
                throw error
            }
        val finished: Boolean
        val output: String
        try {
            finished = process.waitFor(30, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
            }
            output = process.inputStream.bufferedReader().use { it.readText() }
        } finally {
            Files.deleteIfExists(argFile)
        }

        assertTrue(finished, "fatal coroutine probe timed out:\n$output")
        assertEquals(0, process.exitValue(), "fatal coroutine probe failed:\n$output")
        assertTrue(
            output.contains(FatalCoroutineCrashProbe.OK_MARKER),
            "fatal coroutine probe did not report success:\n$output",
        )
    }
}
