package com.m57.hermescontrol.ui.diagnostics

import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.LogSeverity
import com.m57.hermescontrol.util.reportUnexpectedFailure
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The copied diagnostics bundle is a record export, not a dump of exception
 * state. The operation, severity, error type and full diagnostic ID survive so
 * a support report can be joined to the host log; raw exception text and
 * secret-shaped values never do.
 */
class DiagnosticsBundleTest {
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
    fun `exported record keeps operation severity error type and full id but no raw text or secrets`() {
        val report =
            reportUnexpectedFailure(
                component = "net",
                operation = "decode plugins",
                error =
                    IllegalStateException(
                        "raw payload body password=hunter2 token=super-secret-token",
                    ),
                severity = LogSeverity.ERROR,
                attributes =
                    mapOf(
                        "token" to "super-secret-token",
                        "password" to "hunter2",
                        "status" to "500",
                    ),
            )

        val bundle =
            buildDiagnosticsBundle(
                state = DiagnosticsState(endpoint = "https://gateway.example"),
                records = HermesLog.records.value,
            )

        assertTrue(bundle.contains("--- log (1) ---"), "expected one exported record:\n$bundle")
        assertTrue(bundle.contains("decode plugins"), "operation missing from bundle:\n$bundle")
        assertTrue(bundle.contains("ERROR"), "severity missing from bundle:\n$bundle")
        assertTrue(bundle.contains("error=IllegalStateException"), "error type missing from bundle:\n$bundle")
        assertTrue(
            bundle.contains("diag=${report.diagnosticId}"),
            "full diagnostic id missing from bundle:\n$bundle",
        )
        assertTrue(bundle.contains("status=500"), "safe attribute missing from bundle:\n$bundle")

        assertFalse(bundle.contains("raw payload"), "raw exception text leaked into bundle:\n$bundle")
        assertFalse(bundle.contains("hunter2"), "secret value leaked into bundle:\n$bundle")
        assertFalse(bundle.contains("super-secret-token"), "secret value leaked into bundle:\n$bundle")
    }
}
