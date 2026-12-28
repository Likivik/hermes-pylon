package com.m57.hermescontrol.util

import kotlin.uuid.Uuid

/**
 * Identity of one structured technical failure.
 *
 * The constructor is internal to `:shared` so a technical failure cannot be
 * manufactured with a made-up ID; it only comes from [reportUnexpectedFailure]
 * or from a typed result that already carries the report of its own record.
 */
class FailureReport internal constructor(
    val diagnosticId: String,
) {
    override fun toString(): String = "FailureReport(diagnosticId=$diagnosticId)"
}

/**
 * Records one technical failure with a fresh diagnostic ID and returns the
 * report that callers carry forward instead of logging the failure again.
 *
 * A thin wrapper over [HermesLog.record]: redaction, ring and platform sinks
 * stay owned by the log facade, and the record never carries the raw
 * exception message or response body — only operation, type, status/attributes
 * and the diagnostic ID.
 */
fun reportUnexpectedFailure(
    component: String,
    operation: String,
    error: Throwable? = null,
    severity: LogSeverity = LogSeverity.ERROR,
    attributes: Map<String, String> = emptyMap(),
    requestId: String? = null,
): FailureReport {
    val diagnosticId = "pf-" + Uuid.random().toString()
    HermesLog.record(
        severity = severity,
        component = component,
        message = operation,
        attributes = attributes,
        error = error,
        requestId = requestId,
        diagnosticId = diagnosticId,
    )
    return FailureReport(diagnosticId)
}
