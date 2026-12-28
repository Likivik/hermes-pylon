package com.m57.hermescontrol

import com.m57.hermescontrol.ui.common.FatalFailureReporterInstaller
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.LogSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess

/**
 * Subprocess probe for the root-coroutine fatal path.
 *
 * Runs the intentionally crashing coroutine in a disposable JVM so the
 * uncaught exception cannot leak into the shared JUnit worker's default
 * handler or into kotlinx-coroutines-test. Asserts internally and exits
 * nonzero on any mismatch; prints [OK_MARKER] only after every check passes.
 */
object FatalCoroutineCrashProbe {
    const val OK_MARKER: String = "fatal-coroutine-probe: ok"

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            runProbe()
            println(OK_MARKER)
        } catch (error: Throwable) {
            System.err.println("fatal-coroutine-probe: failed: $error")
            error.printStackTrace(System.err)
            exitProcess(1)
        }
        exitProcess(0)
    }

    private fun runProbe() {
        HermesLog.ring.clear()
        HermesLog.clearInstalledSinks()

        val calls = AtomicInteger(0)
        val latch = CountDownLatch(1)
        Thread.setDefaultUncaughtExceptionHandler { _, _ ->
            calls.incrementAndGet()
            latch.countDown()
        }
        val installer = FatalFailureReporterInstaller()
        check(installer.install()) { "installer did not install the handler" }
        check(!installer.install()) { "installation must be idempotent" }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch {
            throw IllegalArgumentException("coroutine root crash")
        }

        check(latch.await(10, TimeUnit.SECONDS)) {
            "the uncaught coroutine failure was not delegated"
        }
        // Let the coroutine machinery finish any remaining unwind before counting.
        Thread.sleep(100)

        check(calls.get() == 1) {
            "root coroutine failure must delegate to the previous handler once, got ${calls.get()}"
        }
        val records = HermesLog.records.value
        check(records.size == 1) {
            "root coroutine failure must not be double-reported, got ${records.size}"
        }
        val record = records.single()
        check(record.severity == LogSeverity.ERROR) {
            "expected ERROR severity, got ${record.severity}"
        }
        check(record.component == "fatal") {
            "expected fatal component, got ${record.component}"
        }
        check(record.message == "uncaught failure") {
            "expected uncaught failure message, got ${record.message}"
        }
        check(record.errorType == "IllegalArgumentException") {
            "expected IllegalArgumentException, got ${record.errorType}"
        }
        check(record.diagnosticId != null && record.diagnosticId!!.startsWith("pf-")) {
            "expected pf- diagnostic id, got ${record.diagnosticId}"
        }
    }
}
