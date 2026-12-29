package com.m57.hermescontrol.ui.common

import com.m57.hermescontrol.data.remote.NetworkError
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.util.FailureReport
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.LogRecord
import com.m57.hermescontrol.util.LogSeverity
import com.m57.hermescontrol.util.reportUnexpectedFailure

/**
 * One failure a screen can show.
 *
 * The constructor is private and the technical flag requires a [FailureReport],
 * so a technical failure cannot exist without the one ring record that describes
 * it. Expected domain refusals use [expected] and stay quiet.
 */
data class UiFailure private constructor(
    val message: String,
    val details: String? = null,
    val report: FailureReport? = null,
    private val technical: Boolean = false,
) {
    init {
        require(!technical || report != null) {
            "Technical UiFailure requires a FailureReport"
        }
    }

    /** Full diagnostic ID, retained for logs and copied details. */
    val diagnosticId: String?
        get() = report?.diagnosticId

    /** First eight ID characters, the short form shown in the UI. */
    val shortDiagnosticId: String?
        get() =
            diagnosticId?.let { id ->
                if (id.startsWith("pf-")) {
                    "pf-" + id.removePrefix("pf-").take(8)
                } else {
                    id.take(8)
                }
            }

    /**
     * Text for the Copy details action: the already-recorded, redacted record
     * for this diagnostic ID. Never logs anything itself.
     */
    fun copyDetails(records: List<LogRecord> = HermesLog.records.value): String? {
        val id = diagnosticId ?: return null
        val record = records.firstOrNull { it.diagnosticId == id }
        return record?.render() ?: "diagnosticId=$id"
    }

    companion object {
        /** Quiet expected domain/validation refusal: no record, no diagnostic ID. */
        fun expected(
            message: String,
            details: String? = null,
        ): UiFailure =
            UiFailure(
                message = message,
                details = details,
                report = null,
                technical = false,
            )

        /**
         * Records one unexpected technical failure through the real reporter and
         * returns the UI failure carrying that report. The caller supplies a
         * user-safe [message]; raw exception text stays out of the UI.
         */
        fun unexpected(
            component: String,
            operation: String,
            error: Throwable,
            message: String,
        ): UiFailure {
            val report =
                reportUnexpectedFailure(
                    component = component,
                    operation = operation,
                    error = error,
                    severity = LogSeverity.ERROR,
                )
            return UiFailure(
                message = message,
                details = null,
                report = report,
                technical = true,
            )
        }

        /**
         * Maps a typed gateway failure to the UI. Technical terminal outcomes
         * must already carry the report recorded by the network boundary; a
         * missing report is an internal contract violation, not a quiet UI state.
         * Expected HTTP/domain refusals keep their safe domain text and add no ID.
         */
        fun fromNetwork(
            result: NetworkResult.Failure,
            message: String,
        ): UiFailure {
            val technical =
                when (val error = result.error) {
                    is NetworkError.Connection, is NetworkError.Unknown -> true
                    is NetworkError.Http -> error.code == 429 || error.code >= 500
                    is NetworkError.AuthExpired -> false
                }
            return if (technical) {
                val report =
                    result.report ?: throw IllegalStateException(
                        "NetworkResult.Failure (${result.error::class.simpleName}) has no FailureReport",
                    )
                UiFailure(
                    message = message,
                    details = null,
                    report = report,
                    technical = true,
                )
            } else {
                UiFailure.expected("$message: ${result.error.message}")
            }
        }
    }
}
