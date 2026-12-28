package com.m57.hermescontrol.util

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The reporter is the single owner of a structured technical failure: one
 * diagnostic ID, one ring record, no raw exception text.
 */
class FailureReporterTest {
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
    fun `reportUnexpectedFailure records once and returns the matching diagnostic id`() {
        val report =
            reportUnexpectedFailure(
                component = "net",
                operation = "load plugins",
                error = IllegalArgumentException("raw input"),
                severity = LogSeverity.ERROR,
            )

        assertTrue(report.diagnosticId.startsWith("pf-"), "expected a pf- id, got ${report.diagnosticId}")
        assertTrue(report.diagnosticId.length > 3)
        val records = HermesLog.records.value
        assertEquals(1, records.size)
        val record = records.single()
        assertEquals(LogSeverity.ERROR, record.severity)
        assertEquals("net", record.component)
        assertEquals("load plugins", record.message)
        assertEquals("IllegalArgumentException", record.errorType)
        assertEquals(report.diagnosticId, record.diagnosticId)
        assertTrue(record.render().contains("diag=${report.diagnosticId}"))
        assertFalse(record.render().contains("raw input"))
    }

    @Test
    fun `attributes and request id pass through hermes log redaction`() {
        val report =
            reportUnexpectedFailure(
                component = "net",
                operation = "save plugin providers",
                error = IllegalStateException("boom"),
                severity = LogSeverity.WARN,
                attributes = mapOf("authorization" to "Bearer secret-token", "status" to "503"),
                requestId = "req-123",
            )

        val record = HermesLog.records.value.single()
        assertEquals(LogSeverity.WARN, record.severity)
        assertEquals("req-123", record.requestId)
        assertEquals("503", record.attributes["status"])
        assertTrue(record.attributes.getValue("authorization").startsWith("<redacted"))
        assertFalse(record.render().contains("secret-token"))
        assertEquals(report.diagnosticId, record.diagnosticId)
    }

    @Test
    fun `hermes log record defaults diagnostic id to null`() {
        HermesLog.record(LogSeverity.INFO, "test", "plain")

        val record = HermesLog.records.value.single()
        assertNull(record.diagnosticId)
        assertFalse(record.render().contains("diag="))
    }
}
