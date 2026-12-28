@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.util.HermesLog
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Browser-console evidence for a terminal safeApiCall failure on wasmJs.
 *
 * This is a characterization test of the real path: safeApiCall records one
 * ERROR through HermesLog, the facade hands the rendered line to Kermit, and
 * Kermit's default wasm writer calls `console.error`. Nothing in production is
 * changed to make it pass. The assertion keeps the rendered record honest:
 * operation, error type, and the full diagnostic ID reach the console once,
 * and the raw exception message does not.
 */
class NetworkFailureConsoleTest {
    @BeforeTest
    fun resetRing() {
        HermesLog.ring.clear()
    }

    @AfterTest
    fun clearRing() {
        HermesLog.ring.clear()
    }

    @Test
    fun `serialization failure reaches the browser console once with operation type and full diagnostic id`() =
        runTest {
            HermesLog.ring.clear()
            installConsoleCapture()
            try {
                val result =
                    safeApiCall<String>(operation = "decode plugins") {
                        throw SerializationException("raw payload secret-body token=super-secret")
                    }

                val failure = assertIs<NetworkResult.Failure>(result)
                val report = assertNotNull(failure.report, "a terminal serialization failure needs a report")
                assertTrue(report.diagnosticId.startsWith("pf-"))

                val count = capturedConsoleCount()
                val console = capturedConsoleText()
                assertEquals(1, count, "expected exactly one console.error, got $count: $console")
                assertTrue(console.contains("decode plugins"), "operation missing from console: $console")
                assertTrue(console.contains("SerializationException"), "error type missing from console: $console")
                assertTrue(
                    console.contains("diag=${report.diagnosticId}"),
                    "full diagnostic id missing from console: $console",
                )
                assertFalse(console.contains("super-secret"), "raw exception text leaked to console: $console")
                assertFalse(console.contains("secret-body"), "raw exception text leaked to console: $console")

                val records = HermesLog.records.value
                assertEquals(1, records.size, "expected exactly one recorded failure, got $records")
            } finally {
                restoreConsole()
            }
        }
}

@JsFun(
    """() => {
        const original = console.error;
        const captured = [];
        console.error = function () {
            const parts = [];
            for (let i = 0; i < arguments.length; i++) {
                parts.push(String(arguments[i]));
            }
            captured.push(parts.join(" "));
        };
        globalThis.__pylonNetworkFailureConsole = { original: original, captured: captured };
        return true;
    }""",
)
private external fun installConsoleCapture(): Boolean

@JsFun(
    "() => { const c = globalThis.__pylonNetworkFailureConsole; return c ? c.captured.length : -1; }",
)
private external fun capturedConsoleCount(): Int

@JsFun(
    "() => { const c = globalThis.__pylonNetworkFailureConsole; return c ? c.captured.join(' || ') : ''; }",
)
private external fun capturedConsoleText(): String

@JsFun(
    """() => {
        const c = globalThis.__pylonNetworkFailureConsole;
        if (c) {
            console.error = c.original;
            delete globalThis.__pylonNetworkFailureConsole;
        }
        return true;
    }""",
)
private external fun restoreConsole(): Boolean
