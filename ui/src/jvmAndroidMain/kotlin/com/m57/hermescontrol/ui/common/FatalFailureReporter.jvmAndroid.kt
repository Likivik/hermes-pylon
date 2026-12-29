package com.m57.hermescontrol.ui.common

import com.m57.hermescontrol.util.FatalFailureReporter
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Installs the one outermost JVM/Android default uncaught-exception handler.
 *
 * The handler reports the original throwable once, then always delegates to the
 * handler that was installed before it with the exact thread and throwable.
 * Installation is idempotent per installer instance so Android process/test
 * re-entry or desktop re-entry cannot stack handlers; the process-wide installer
 * below owns the app's single installation.
 */
class FatalFailureReporterInstaller(
    private val reporter: FatalFailureReporter = FatalFailureReporter(),
) {
    private val installed = AtomicBoolean(false)

    /** Returns true when this call installed the handler; false if already installed. */
    fun install(): Boolean {
        if (!installed.compareAndSet(false, true)) return false
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                reporter.report(error)
            } catch (_: Throwable) {
                // A reporter failure must not prevent delegation to the previous handler.
            }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                // No previous handler: preserve the JVM's default stack-trace report
                // instead of swallowing the failure.
                System.err.print("Exception in thread \"${thread.name}\" ")
                error.printStackTrace(System.err)
            }
        }
        return true
    }
}

private val processFatalFailureReporterInstaller = FatalFailureReporterInstaller()

/**
 * Installs the process-wide outermost fatal reporter for Android and JVM.
 * Safe to call repeatedly; only the first call installs a handler.
 */
fun installFatalFailureReporter(): Boolean = processFatalFailureReporterInstaller.install()
