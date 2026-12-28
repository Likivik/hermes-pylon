package com.m57.hermescontrol.util

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The shared outermost fatal reporter records one structured diagnostic and
 * never lets a reporter failure replace the original uncaught error.
 */
class FatalFailureReporterTest {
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
    fun `uncaught failure records one fatal diagnostic with the real error type and full id`() {
        val error = IllegalArgumentException("raw panic detail")

        val report = FatalFailureReporter().report(error)

        assertNotNull(report)
        assertTrue(report.diagnosticId.startsWith("pf-"))
        assertTrue(report.diagnosticId.length > "pf-".length)

        val records = HermesLog.records.value
        assertEquals(1, records.size)
        val record = records.single()
        assertEquals(LogSeverity.ERROR, record.severity)
        assertEquals("fatal", record.component)
        assertEquals("uncaught failure", record.message)
        assertEquals("IllegalArgumentException", record.errorType)
        assertEquals(report.diagnosticId, record.diagnosticId)
        assertTrue(record.render().contains("diag=${report.diagnosticId}"))
        assertFalse(record.render().contains("raw panic detail"))
    }

    @Test
    fun `reporter failure is contained so the fatal error can still be delegated`() {
        val reporter =
            FatalFailureReporter {
                throw IllegalStateException("reporter failed")
            }

        val report = reporter.report(IllegalArgumentException("original"))

        assertNull(report)
        assertTrue(HermesLog.records.value.isEmpty())
    }
}
