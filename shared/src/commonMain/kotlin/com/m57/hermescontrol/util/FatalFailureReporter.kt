package com.m57.hermescontrol.util

/**
 * Outermost fatal failure reporter shared by platform installers.
 *
 * Builds one structured diagnostic through [reportUnexpectedFailure] with the
 * fatal component/operation pair, so an uncaught failure lands in the same ring
 * and platform sinks as every handled technical failure. The reporter itself
 * never throws: a failure while reporting must not replace or swallow the
 * original crash, and the platform installer still has to delegate to the
 * previous handler.
 */
class FatalFailureReporter(
    private val record: (Throwable) -> FailureReport? = ::recordUncaughtFailure,
) {
    fun report(error: Throwable): FailureReport? =
        try {
            record(error)
        } catch (_: Throwable) {
            // Reporting is best-effort; the original fatal error still has to terminate.
            null
        }

    companion object {
        const val COMPONENT: String = "fatal"
        const val OPERATION: String = "uncaught failure"

        private fun recordUncaughtFailure(error: Throwable): FailureReport =
            reportUnexpectedFailure(
                component = COMPONENT,
                operation = OPERATION,
                error = error,
                severity = LogSeverity.ERROR,
            )
    }
}
