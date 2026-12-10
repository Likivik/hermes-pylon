package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.local.AuthManager
import io.mockk.unmockkAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.coroutines.CoroutineContext

class DashboardSessionTokenRefresherTest {
    // The refresher runs on Ktor now; a probe-shaped client is enough for the
    // extraction and cancellation paths these tests cover.
    private fun ktClient() = createHermesHttpClient(HermesHttpConfig.Probe)

    private lateinit var server: MockWebServer

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
        unmockkAll()
    }

    @Test
    fun fetchExtractsInjectedDashboardToken() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""<script>window.__HERMES_SESSION_TOKEN__ = "new-token";</script>"""),
        )

        val token = runBlocking { DashboardSessionTokenRefresher.fetch(server.url("/").toString(), ktClient()) }

        assertEquals("new-token", token)
        assertEquals("/", server.takeRequest().path)
    }

    @Test
    fun fetchDoesNotSwallowCancellation() {
        val cancelledDispatcher =
            object : CoroutineDispatcher() {
                override fun dispatch(
                    context: CoroutineContext,
                    block: Runnable,
                ) {
                    throw CancellationException("cancelled")
                }
            }

        assertThrows(CancellationException::class.java) {
            runBlocking {
                DashboardSessionTokenRefresher.fetch(
                    server.url("/").toString(),
                    ktClient(),
                    cancelledDispatcher,
                )
            }
        }
    }

    @Test
    fun fetchReturnsNullWhenDashboardDoesNotInjectToken() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html></html>"))

        val token = runBlocking { DashboardSessionTokenRefresher.fetch(server.url("/").toString(), ktClient()) }

        assertNull(token)
    }

    @Test
    fun fetchReturnsNullForFailedResponse() {
        server.enqueue(MockResponse().setResponseCode(500))

        val token = runBlocking { DashboardSessionTokenRefresher.fetch(server.url("/").toString(), ktClient()) }

        assertNull(token)
    }

    @Test
    fun fetchReturnsNullWhenTokenIsBlank() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""<script>window.__HERMES_SESSION_TOKEN__ = "";</script>"""),
        )

        val token = runBlocking { DashboardSessionTokenRefresher.fetch(server.url("/").toString(), ktClient()) }

        assertNull(token)
    }

    @Test
    fun refreshUpdatesAuthManagerOnSuccess() {
        val committed = mutableListOf<Pair<String, String>>()
        val boundary =
            AuthManager.CredentialBoundary(
                profileId = "profile-a",
                profileBacked = true,
                endpoint = ServerEndpoint.parseForBuild(server.url("/").toString()),
                gated = false,
                token = "old-token",
            )
        val boundaryOf = { boundary }
        val commit: (AuthManager.CredentialBoundary, String) -> Boolean = { b, token ->
            committed += b.profileId to token
            true
        }

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""<script>window.__HERMES_SESSION_TOKEN__ = "mocked-token";</script>"""),
        )

        val token = runBlocking { DashboardSessionTokenRefresher.refresh(boundaryOf = boundaryOf, commit = commit) }

        assertEquals("mocked-token", token)
        assertEquals(listOf("profile-a" to "mocked-token"), committed)
    }

    @Test
    fun refreshReturnsNullOnException() {
        val boundaryOf: () -> AuthManager.CredentialBoundary = { throw RuntimeException("Network Error") }

        val token = runBlocking { DashboardSessionTokenRefresher.refresh(boundaryOf = boundaryOf) }

        assertNull(token)
    }

    @Test
    fun refreshReturnsNullWhenFetchReturnsNull() {
        var commits = 0
        val boundaryOf = {
            AuthManager.CredentialBoundary(
                profileId = "profile-a",
                profileBacked = true,
                endpoint = ServerEndpoint.parseForBuild(server.url("/").toString()),
                gated = false,
                token = "old-token",
            )
        }
        // No token returned from fetch
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html></html>"))

        val token =
            runBlocking {
                DashboardSessionTokenRefresher.refresh(
                    boundaryOf = boundaryOf,
                    commit = { _, _ ->
                        commits++
                        true
                    },
                )
            }

        assertNull(token)
        assertEquals(0, commits)
    }
}
