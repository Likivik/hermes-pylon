package com.m57.hermescontrol.ui.common

import com.m57.hermescontrol.data.remote.NetworkError
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.LogSeverity
import com.m57.hermescontrol.util.reportUnexpectedFailure
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Typed UI failures make a technical failure impossible to show without the
 * report of the single record that describes it. Expected failures stay quiet.
 */
class UiFailureTest {
    @BeforeTest
    fun reset() {
        HermesLog.ring.clear()
        HermesLog.clearInstalledSinks()
    }

    @AfterTest
    fun tearDown() {
        HermesLog.ring.clear()
        HermesLog.clearInstalledSinks()
    }

    @Test
    fun `expected is quiet and has no diagnostic id`() {
        val failure = UiFailure.expected("Invalid plugin name", details = "HTTP 400")

        assertEquals("Invalid plugin name", failure.message)
        assertEquals("HTTP 400", failure.details)
        assertNull(failure.diagnosticId)
        assertNull(failure.shortDiagnosticId)
        assertNull(failure.report)
        assertTrue(HermesLog.records.value.isEmpty())
    }

    @Test
    fun `unexpected records once and returns the matching diagnostic id`() {
        val failure =
            UiFailure.unexpected(
                component = "ui",
                operation = "load plugins",
                error = IllegalArgumentException("raw input"),
                message = "Failed to load plugins",
            )

        assertEquals("Failed to load plugins", failure.message)
        val report = assertNotNull(failure.report)
        assertTrue(report.diagnosticId.startsWith("pf-"))
        assertEquals(report.diagnosticId, failure.diagnosticId)

        val records = HermesLog.records.value
        assertEquals(1, records.size)
        val record = records.single()
        assertEquals(LogSeverity.ERROR, record.severity)
        assertEquals("ui", record.component)
        assertEquals("load plugins", record.message)
        assertEquals("IllegalArgumentException", record.errorType)
        assertEquals(report.diagnosticId, record.diagnosticId)
        assertFalse(record.render().contains("raw input"))
    }

    @Test
    fun `fromNetwork carries the existing report without adding a record`() {
        val report =
            reportUnexpectedFailure(
                component = "net",
                operation = "load plugins",
                error = IllegalArgumentException("Failed to parse literal '4…'"),
                severity = LogSeverity.ERROR,
            )
        val failure =
            UiFailure.fromNetwork(
                NetworkResult.Failure(
                    error = NetworkError.Unknown("An unexpected error occurred", IllegalArgumentException("raw")),
                    report = report,
                ),
                message = "Failed to load plugins",
            )

        assertEquals("Failed to load plugins", failure.message)
        assertEquals(report.diagnosticId, failure.diagnosticId)
        assertTrue(failure.report === report)
        assertEquals(1, HermesLog.records.value.size)
    }

    @Test
    fun `fromNetwork rejects technical failures without a report`() {
        val technicalErrors =
            listOf(
                NetworkError.Unknown("boom", IllegalStateException("boom")),
                NetworkError.Connection("offline", kotlinx.io.IOException("offline")),
                NetworkError.Http(code = 429, message = "Too many requests"),
                NetworkError.Http(code = 503, message = "Service unavailable"),
            )
        technicalErrors.forEach { error ->
            assertFailsWith<IllegalStateException> {
                UiFailure.fromNetwork(NetworkResult.Failure(error, report = null), "Failed to load plugins")
            }
        }
        assertTrue(HermesLog.records.value.isEmpty())
    }

    @Test
    fun `fromNetwork keeps expected domain refusal text quiet`() {
        val failure =
            UiFailure.fromNetwork(
                NetworkResult.Failure(
                    error = NetworkError.Http(code = 404, message = "Plugin not found"),
                    report = null,
                ),
                message = "Failed to load plugins",
            )

        assertEquals("Failed to load plugins: Plugin not found", failure.message)
        assertNull(failure.diagnosticId)
        assertNull(failure.report)
        assertTrue(HermesLog.records.value.isEmpty())
    }

    @Test
    fun `copy details renders the full redacted record without logging again`() {
        val report =
            reportUnexpectedFailure(
                component = "net",
                operation = "load plugins",
                error = IllegalArgumentException("Failed to parse literal '4…'"),
                severity = LogSeverity.ERROR,
                attributes = mapOf("authorization" to "Bearer super-secret-token"),
            )
        val failure =
            UiFailure.fromNetwork(
                NetworkResult.Failure(
                    error = NetworkError.Unknown("raw", IllegalArgumentException("Failed to parse literal '4…'")),
                    report = report,
                ),
                message = "Failed to load plugins",
            )

        val first = assertNotNull(failure.copyDetails())
        val second = assertNotNull(failure.copyDetails())

        assertEquals(first, second)
        assertEquals(report.diagnosticId, failure.diagnosticId)
        assertTrue(first.contains(report.diagnosticId), "full diagnostic id missing: $first")
        assertTrue(first.contains("load plugins"), "operation missing: $first")
        assertTrue(first.contains("ERROR"), "severity missing: $first")
        assertTrue(first.contains("IllegalArgumentException"), "error type missing: $first")
        assertFalse(first.contains("Failed to parse literal"), "raw exception text leaked: $first")
        assertFalse(first.contains("super-secret-token"), "secret leaked: $first")
        assertTrue(first.contains("<redacted"), "redaction marker missing: $first")
        assertEquals(1, HermesLog.records.value.size)
    }

    @Test
    fun `short diagnostic id is the pf prefix plus eight id characters`() {
        val failure =
            UiFailure.unexpected(
                component = "ui",
                operation = "load plugins",
                error = IllegalStateException("boom"),
                message = "Failed to load plugins",
            )

        val full = assertNotNull(failure.diagnosticId)
        assertEquals("pf-" + full.removePrefix("pf-").take(8), failure.shortDiagnosticId)
        assertTrue(failure.shortDiagnosticId!!.length < full.length)
    }
}
