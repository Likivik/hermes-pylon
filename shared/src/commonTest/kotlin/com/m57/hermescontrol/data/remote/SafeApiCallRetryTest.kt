package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.local.AuthSessionState
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.LogSeverity
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The retry taxonomy, locked on both platforms.
 *
 * This exists because the contract checker flagged the web `isRetryable` and I called it
 * a defect — "a 404 retries until backoff caps". That was wrong: HTTP status handling
 * happens before the exception branch, and a 4xx returns a typed failure. These tests
 * hold that reading in place so the claim cannot drift again, and so the platform split
 * (5xx/429 retried by status; IOExceptions decided by `isRetryable`) is exercised on the
 * JVM and in the browser by the same file.
 */
class SafeApiCallRetryTest {
    @BeforeTest
    fun resetState() {
        AuthRenewal.resetForTest()
        AuthSessionState.resetForTest()
        HermesLog.ring.clear()
        HermesLog.clearInstalledSinks()
    }

    @AfterTest
    fun tearDown() {
        AuthRenewal.resetForTest()
        AuthSessionState.resetForTest()
        HermesLog.ring.clear()
        HermesLog.clearInstalledSinks()
    }

    private fun response(code: Int) = GatewayResponse<Unit>(code, null, "status $code")

    private fun expired() = GatewayResponse<String>(401, null, """{"detail":"expired"}""")

    private fun ok(body: String) = GatewayResponse(200, body, null)

    @Test
    fun `a 404 is not retried`() =
        runTest {
            var calls = 0
            val result =
                safeApiCall<Unit>(operation = "load resource", retries = 2) {
                    calls++
                    response(404)
                }

            assertEquals(1, calls, "a 4xx must be reported, not retried")
            assertTrue(result is NetworkResult.Failure, "a 404 is a failure")
            val error = (result as NetworkResult.Failure).error
            assertTrue(error is NetworkError.Http, "expected a typed HTTP error, got $error")
            assertEquals(404, (error as NetworkError.Http).code)
        }

    @Test
    fun `a 503 is retried`() =
        runTest {
            var calls = 0
            safeApiCall<Unit>(operation = "load resource", retries = 1) {
                calls++
                response(503)
            }

            assertEquals(2, calls, "5xx is retried up to the retry budget")
        }

    @Test
    fun `a 429 is retried`() =
        runTest {
            var calls = 0
            safeApiCall<Unit>(operation = "load resource", retries = 1) {
                calls++
                response(429)
            }

            assertEquals(2, calls, "429 is retried up to the retry budget")
        }

    /**
     * Platform contract: a generic IOException is retryable on both the JVM and web.
     * The platform-specific cases (UnknownHostException, SSLException) cannot be
     * constructed in common code and stay in the JVM suite.
     */
    @Test
    fun `a generic transport failure is retried`() =
        runTest {
            var calls = 0
            val result =
                safeApiCall<Unit>(operation = "load resource", retries = 1) {
                    calls++
                    throw IOException("connection reset")
                }

            assertEquals(2, calls, "an opaque transport failure is worth one retry")
            assertTrue(result is NetworkResult.Failure, "exhausted retries are a failure")
        }

    @Test
    fun `a final 401 after the retry budget is renewed once and recovers`() =
        runTest {
            var renewals = 0
            var calls = 0
            AuthRenewal.renew = {
                renewals += 1
                true
            }
            val statuses = listOf(503, 503, 401)

            val result =
                safeApiCall<String>(operation = "load resource", retries = 2) {
                    val code = statuses.getOrNull(calls) ?: 200
                    calls += 1
                    if (code == 200) ok("recovered") else GatewayResponse(code, null, "status $code")
                }

            assertEquals("recovered", assertIs<NetworkResult.Success<String>>(result).data)
            assertEquals(1, renewals, "a 401 on the last budgeted attempt still gets one renewal")
            assertEquals(4, calls, "the renewal attempt is granted on top of the retry budget")
            assertFalse(AuthSessionState.signInRequired.value, "a recovered call must not sign the user out")
            assertTrue(HermesLog.records.value.isEmpty(), "a recovered call reports nothing")
        }

    @Test
    fun `retries zero still renews once after a 401`() =
        runTest {
            var renewals = 0
            var calls = 0
            AuthRenewal.renew = {
                renewals += 1
                true
            }

            val result =
                safeApiCall<String>(operation = "load resource", retries = 0) {
                    calls += 1
                    if (calls == 1) expired() else ok("recovered")
                }

            assertEquals("recovered", assertIs<NetworkResult.Success<String>>(result).data)
            assertEquals(1, renewals, "the renewal is independent of the ordinary retry budget")
            assertEquals(2, calls, "one renewal attempt, then success")
            assertFalse(AuthSessionState.signInRequired.value)
        }

    @Test
    fun `renewal happens at most once when the renewed credential is still rejected`() =
        runTest {
            var renewals = 0
            var calls = 0
            AuthRenewal.renew = {
                renewals += 1
                true
            }

            val result =
                safeApiCall<String>(operation = "load resource", retries = 0) {
                    calls += 1
                    expired()
                }

            assertIs<NetworkError.AuthExpired>(assertIs<NetworkResult.Failure>(result).error)
            assertEquals(1, renewals, "a second rejection must not rotate the credential again")
            assertEquals(2, calls, "only one extra attempt is granted for a renewal")
            assertTrue(AuthSessionState.signInRequired.value)
        }

    @Test
    fun `a failed renewal still requires sign-in with retries exhausted`() =
        runTest {
            var renewals = 0
            var calls = 0
            AuthRenewal.renew = {
                renewals += 1
                false
            }

            val result =
                safeApiCall<String>(operation = "load resource", retries = 0) {
                    calls += 1
                    expired()
                }

            val failure = assertIs<NetworkResult.Failure>(result)
            assertIs<NetworkError.AuthExpired>(failure.error)
            assertNull(failure.report, "an expected 401 refusal stays quiet")
            assertEquals(1, renewals)
            assertEquals(1, calls)
            assertTrue(AuthSessionState.signInRequired.value)
        }

    @Test
    fun `terminal failure after a renewal is reported once with its operation`() =
        runTest {
            AuthRenewal.renew = { true }
            val statuses = listOf(503, 503, 401, 503)
            var calls = 0

            val result =
                safeApiCall<String>(operation = "load resource", retries = 2) {
                    val code = statuses.getOrNull(calls) ?: 500
                    calls += 1
                    GatewayResponse(code, null, "status $code")
                }

            val failure = assertIs<NetworkResult.Failure>(result)
            val report = assertNotNull(failure.report, "a terminal 503 is a technical failure")
            val record = HermesLog.records.value.single()
            assertEquals(LogSeverity.WARN, record.severity)
            assertEquals("load resource", record.message)
            assertEquals("503", record.attributes["status"])
            assertEquals(report.diagnosticId, record.diagnosticId)
            assertEquals(4, calls, "retry budget, one renewal, then terminal 503")
        }
}
