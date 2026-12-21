package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.edge.GatewayError
import com.m57.hermescontrol.data.edge.GatewayResult
import com.m57.hermescontrol.data.local.AuthSessionState
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * HTTP failures are values in the shared taxonomy, and the 401 fork is decided by the caller's
 * context: an authenticated call signs out, while the login route reports wrong credentials and
 * never touches the session-expiry latch.
 */
class HttpGatewayErrorTest {
    @AfterTest
    fun tearDown() {
        AuthRenewal.resetForTest()
        AuthSessionState.resetForTest()
    }

    @Test
    fun fastApiStringDetailBecomesTheRefusedMessage() {
        val refused = httpGatewayError(404, """{"detail":"unknown profile"}""")

        assertEquals(404, refused.code)
        assertEquals("unknown profile", refused.message)
        assertEquals("unknown profile", refused.detail)
        assertFalse(refused.retryable)
    }

    @Test
    fun fastApiObjectDetailIsKeptAsJsonText() {
        val body = """{"detail":{"code":"revision_conflict","message":"row changed"}}"""
        val refused = httpGatewayError(409, body)

        assertEquals(409, refused.code)
        assertTrue("revision_conflict" in refused.message)
        assertEquals("""{"code":"revision_conflict","message":"row changed"}""", refused.detail)
        assertTrue(
            NetworkError.Http(refused.code, refused.message).asMutationRefusal() is MutationRefusal.StaleRevision,
        )
    }

    @Test
    fun blankAndNonJsonBodiesFallBackToTheStatusCodeMessage() {
        assertEquals(
            "Not Found (HTTP 404): The requested resource could not be found.",
            httpGatewayError(404, null).message,
        )
        assertEquals(
            "Server Error (HTTP 503): The server encountered an error.",
            httpGatewayError(503, "<html>busy</html>").message,
        )
        assertNull(httpGatewayError(503, "{}").detail)
    }

    @Test
    fun retryableMatches429And5xxOnly() {
        assertTrue(httpGatewayError(429, null).retryable)
        assertTrue(httpGatewayError(500, null).retryable)
        assertTrue(httpGatewayError(503, null).retryable)
        assertFalse(httpGatewayError(400, null).retryable)
        assertFalse(httpGatewayError(409, null).retryable)
    }

    @Test
    fun the401ForkDependsOnTheCallerContext() {
        val refused = httpGatewayError(401, """{"detail":"expired"}""")

        assertEquals(HttpAuthFailure.SessionExpired, refused.authFailure(HttpAuthContext.Authenticated))
        assertEquals(HttpAuthFailure.WrongPassword, refused.authFailure(HttpAuthContext.Login))
        assertNull(httpGatewayError(403, null).authFailure(HttpAuthContext.Login))
        assertNull(httpGatewayError(403, null).authFailure(HttpAuthContext.Authenticated))
    }

    @Test
    fun authenticated401StaysAuthExpired() {
        val error = mapHttpError(401, """{"detail":"expired"}""")

        assertIs<NetworkError.AuthExpired>(error)
    }

    @Test
    fun loginContext401IsWrongPasswordAndDoesNotSignOut() {
        val error = mapHttpError(401, """{"detail":"invalid password"}""", HttpAuthContext.Login)

        val http = assertIs<NetworkError.Http>(error)
        assertEquals(401, http.code)
        assertEquals("invalid password", http.message)
        assertEquals(HttpAuthFailure.WrongPassword, http.authFailure)
        assertFalse(AuthSessionState.signInRequired.value)
    }

    @Test
    fun safeApiCallTreats401AsSessionExpiredAndSignsOut() =
        runTest {
            AuthSessionState.markAuthenticated()
            val result =
                safeApiCall<Unit> {
                    GatewayResponse.error(401, """{"detail":"expired"}""")
                }

            val failure = assertIs<NetworkResult.Failure>(result)
            assertIs<NetworkError.AuthExpired>(failure.error)
            assertTrue(AuthSessionState.signInRequired.value)
        }

    @Test
    fun transportFailureMapsToUnavailableAndConnectionError() =
        runTest {
            val result =
                safeApiCall<Unit>(retries = 0) {
                    throw IOException("connection reset")
                }

            val failure = assertIs<NetworkResult.Failure>(result)
            val connection = assertIs<NetworkError.Connection>(failure.error)
            assertTrue(connection.message.contains("connection reset"))
            assertIs<GatewayError.Unavailable>(IOException("connection reset").toGatewayError())
        }

    @Test
    fun malformedBodyMapsToMalformedAndUnexpectedError() =
        runTest {
            val result =
                safeApiCall<String> {
                    throw SerializationException("unexpected token")
                }

            val failure = assertIs<NetworkResult.Failure>(result)
            val unknown = assertIs<NetworkError.Unknown>(failure.error)
            assertTrue(unknown.message.contains("unexpected token"))
            assertIs<GatewayError.Malformed>(SerializationException("bad body").toGatewayError())
        }

    @Test
    fun gatewayResponseCarriesTypedErrorAndAdaptsToGatewayResult() {
        val failed = GatewayResponse<Unit>(503, null, """{"detail":"maintenance"}""")
        val failure = assertIs<GatewayResult.Failure>(failed.toGatewayResult())
        assertEquals(GatewayError.Refused(503, "maintenance", "maintenance", retryable = true), failure.error)

        val success = GatewayResponse.success("ok")
        assertNull(success.error)
        assertEquals(GatewayResult.Success("ok"), success.toGatewayResult())
    }
}
