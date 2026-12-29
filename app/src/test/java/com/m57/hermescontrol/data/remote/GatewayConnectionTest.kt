// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.local.AuthDefaults
import com.m57.hermescontrol.data.local.AuthSessionState
import com.m57.hermescontrol.data.local.InMemoryAuthStore
import com.m57.hermescontrol.data.local.installAuthStore
import io.ktor.http.Url
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Tests for [GatewayConnection] — auth interceptor and BuildConfig.DEBUG logging gate.
 *
 * Uses a real MockWebServer so the interceptor chain is exercised end-to-end. The credential
 * store is an in-memory one installed for the duration of each case, so the transport reads
 * exactly the token, cookie and mode the case set up.
 *
 * TEST-04 (issue #292)
 */
class GatewayConnectionTest {
    private lateinit var mockWebServer: MockWebServer

    /** The store every request is authorised from; each case edits it directly. */
    private lateinit var auth: InMemoryAuthStore

    companion object {
        private val cookieJar = buildFakePersistentCookieJar()
    }

    @BeforeEach
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        AuthSessionState.markAuthenticated()

        // Issue #470: GatewayConnection builds through OkHttpProvider, which resolves
        // the shared CookieManager.cookieJar. Inject a fake jar so the test
        // can build clients without app context.
        cookieJar.clearAll()
        CookieManager.setJarForTest(cookieJar)

        auth =
            InMemoryAuthStore().apply {
                setBaseUrl(mockWebServer.url("/").toString())
                // Token mode, not gated: gated cases switch this per test.
                setWsAuthParam("token")
            }
        installAuthStore(auth)
    }

    @AfterEach
    fun tearDown() {
        installAuthStore(null)
        AuthSessionState.markAuthenticated()
        mockWebServer.shutdown()
    }

    @Test
    fun localConnectionIdentityIsNeverAManagementScope() =
        runTest {
            for (connectionId in listOf("default", "local-connection-id")) {
                auth.setSelectedProfileId(connectionId)
                auth.setProfileToken(connectionId, "test-token")
                GatewayConnection.rebuild()
                mockWebServer.enqueue(
                    MockResponse().setResponseCode(200).setBody("{}"),
                )

                assertTrue(GatewayConnection.hermesApi.getConfig().isSuccessful)

                val request = mockWebServer.takeRequest()
                assertNull(request.requestUrl!!.queryParameter("profile"))
                assertEquals("Bearer test-token", request.getHeader("Authorization"))
            }
        }

    @Test
    fun explicitManagementScopeSurvivesConnectionSelection() =
        runTest {
            auth.setToken("test-token")
            auth.setSelectedProfileId("local-connection-id")
            GatewayConnection.rebuild()
            mockWebServer.enqueue(MockResponse().setResponseCode(204))

            GatewayConnection.hermesApi.getAnalytics(days = 7, profile = "work")

            val url = mockWebServer.takeRequest().requestUrl!!
            assertEquals(listOf("work"), url.queryParameterValues("profile"))
        }

    @Test
    fun unscopedManagementMutationPreservesProxyPrefix() =
        runTest {
            auth.setToken("test-token")
            auth.setSelectedProfileId("default")
            auth.setBaseUrl(mockWebServer.url("/dashboard/").toString())
            GatewayConnection.rebuild()
            mockWebServer.enqueue(MockResponse().setResponseCode(204))

            GatewayConnection.hermesApi.updateConfig(
                com.m57.hermescontrol.data.model.ConfigUpdateRequest(
                    config = emptyMap(),
                ),
            )

            val request = mockWebServer.takeRequest()
            assertEquals("PUT", request.method)
            assertEquals("/dashboard/api/config", request.path)
        }

    @Test
    fun testAuthInterceptor_addsBearerTokenWhenPresent() =
        runTest {
            auth.setToken("test-token-123")
            auth.setSessionCookie(null)

            // Rebuild to pick up the new stored values
            GatewayConnection.rebuild()

            mockWebServer.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"gateway_running":true}"""),
            )

            val response = GatewayConnection.hermesApi.getStatus()
            assertTrue(response.isSuccessful)

            val request = mockWebServer.takeRequest()
            val authHeader = request.getHeader("Authorization")
            assertNotNull(authHeader)
            assertEquals("Bearer test-token-123", authHeader)
        }

    @Test
    fun testAuthInterceptor_omitsBearerWhenTokenBlank() =
        runTest {
            auth.setToken("")
            auth.setSessionCookie(null)

            GatewayConnection.rebuild()

            mockWebServer.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"gateway_running":true}"""),
            )

            val response = GatewayConnection.hermesApi.getStatus()
            assertTrue(response.isSuccessful)

            val request = mockWebServer.takeRequest()
            val authHeader = request.getHeader("Authorization")
            // Should be null — no token means no Authorization header
            assertNull(authHeader)
        }

    @Test
    fun testAuthInterceptor_omitsBearerWhenTokenNull() =
        runTest {
            auth.setToken(null)
            auth.setSessionCookie(null)

            GatewayConnection.rebuild()

            mockWebServer.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"gateway_running":true}"""),
            )

            val response = GatewayConnection.hermesApi.getStatus()
            assertTrue(response.isSuccessful)

            val request = mockWebServer.takeRequest()
            val authHeader = request.getHeader("Authorization")
            assertNull(authHeader)
        }

    @Test
    fun testAuthInterceptor_tokenWithSpecialCharacters() =
        runTest {
            val rawToken = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.test-token"
            auth.setToken(rawToken)
            auth.setSessionCookie(null)

            GatewayConnection.rebuild()

            mockWebServer.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"gateway_running":true}"""),
            )

            val response = GatewayConnection.hermesApi.getStatus()
            assertTrue(response.isSuccessful)

            val request = mockWebServer.takeRequest()
            assertEquals("Bearer $rawToken", request.getHeader("Authorization"))
        }

    @Test
    fun testAuthInterceptor_omitsBearerInGatedModeEvenWithStaleToken() =
        runTest {
            auth.setToken("stale-loopback-token")
            auth.setWsAuthParam("ticket")

            GatewayConnection.rebuild()

            mockWebServer.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"gateway_running":true}"""),
            )

            val response = GatewayConnection.hermesApi.getStatus()

            assertTrue(response.isSuccessful)
            assertNull(mockWebServer.takeRequest().getHeader("Authorization"))
        }

    @Test
    fun managedFileDownloadUsesDirectBearerAuthentication() =
        runTest {
            auth.setToken("media-token")
            auth.setSessionCookie(null)
            GatewayConnection.rebuild()
            mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("media"))

            GatewayConnection.hermesApi.downloadManagedFile("/private/photo.png").body()

            val request = mockWebServer.takeRequest()
            assertEquals("/api/files/download?path=%2Fprivate%2Fphoto.png", request.path)
            assertEquals("Bearer media-token", request.getHeader("Authorization"))
            assertNull(request.getHeader("Cookie"))
        }

    @Test
    fun managedFileDownloadUsesGatedCookieWithoutBearerAuthentication() =
        runTest {
            auth.setToken("stale-token")
            auth.setWsAuthParam("ticket")
            CookieManager.setSessionCookie(
                "cookie-secret",
                ServerEndpoint.parse(
                    mockWebServer.url("/").toString(),
                    CleartextPolicy.ALLOW_WITH_WARNING,
                ),
            )
            assertEquals("cookie-secret", cookieJar.getSessionCookieValue())
            assertEquals(1, cookieJar.loadForRequest(Url(mockWebServer.url("/").toString())).size)
            GatewayConnection.rebuild()
            mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("media"))

            GatewayConnection.hermesApi.downloadManagedFile("/private/photo.png").body()

            val request = mockWebServer.takeRequest()
            assertEquals("/api/files/download?path=%2Fprivate%2Fphoto.png", request.path)
            assertNull(request.getHeader("Authorization"))
            assertEquals("hermes_session_at=cookie-secret", request.getHeader("Cookie"))
        }

    @Test
    fun testGated401_doesNotRetryBearerAndRequiresSignIn() =
        runTest {
            auth.setToken("stale-loopback-token")
            auth.setWsAuthParam("ticket")

            GatewayConnection.rebuild()
            mockWebServer.enqueue(MockResponse().setResponseCode(401))

            val result = safeApiCall(operation = "load sessions") { GatewayConnection.hermesApi.getSessions() }

            assertTrue(result is NetworkResult.Failure)
            assertTrue(AuthSessionState.signInRequired.value)
            // No bearer retry: exactly one API call, and it carried no Authorization header.
            val apiCalls =
                generateSequence { mockWebServer.takeRequest(1, java.util.concurrent.TimeUnit.SECONDS) }
                    .filter { it.path?.contains("/api/") == true }
                    .toList()
            assertEquals(1, apiCalls.size)
            assertNull(apiCalls.single().getHeader("Authorization"))
        }

    @Test
    fun testAuthInterceptor_refreshesExpiredDashboardTokenAndRetries() =
        runTest {
            auth.setToken("expired-token")
            auth.setSessionCookie(null)
            auth.setSelectedProfileId(AuthDefaults.PROFILE_ID)

            GatewayConnection.rebuild()

            mockWebServer.enqueue(MockResponse().setResponseCode(401))
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""<script>window.__HERMES_SESSION_TOKEN__ = "fresh-token";</script>"""),
            )
            mockWebServer.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"sessions":[],"total":0}"""),
            )

            val result = safeApiCall(operation = "load sessions") { GatewayConnection.hermesApi.getSessions() }

            assertTrue(result is NetworkResult.Success)
            assertFalse(AuthSessionState.signInRequired.value)
            // the refresh landed in the store, under the profile that asked for it
            assertEquals("fresh-token", auth.getToken())
            assertEquals("Bearer expired-token", mockWebServer.takeRequest().getHeader("Authorization"))
            assertEquals("/", mockWebServer.takeRequest().path)
            assertEquals("Bearer fresh-token", mockWebServer.takeRequest().getHeader("Authorization"))
        }
}
