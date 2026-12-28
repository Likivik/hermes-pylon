package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.edge.GatewayError
import com.m57.hermescontrol.util.HermesLog
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PluginApiTest {
    private val baseUrl = ServerEndpoint.parse("https://gw.example/").baseUrl

    private fun api(
        engine: MockEngine,
        installedPluginIds: Set<String> = setOf("hermes-warden"),
        serverBaseUrl: ServerBaseUrl = baseUrl,
    ): PluginApi = PluginApi(createHermesHttpClient(engine), serverBaseUrl, installedPluginIds, "hermes-warden")

    private fun MockRequestHandleScope.jsonResponse(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ) = respond(
        content = body,
        status = status,
        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
    )

    @Test
    fun pluginApiEncodesPathAndQueryUnderPluginNamespace() =
        runTest {
            var seenPath = ""
            var seenQuery = ""
            val engine =
                MockEngine { request ->
                    seenPath = request.url.encodedPath
                    seenQuery = request.url.encodedQuery
                    jsonResponse("""{"ok":true}""")
                }

            val response =
                api(engine).get(
                    "pending",
                    "a b",
                    query = mapOf("surface" to "desktop pylon"),
                )

            assertTrue(response.isSuccessful)
            assertEquals("/api/plugins/hermes-warden/pending/a%20b", seenPath)
            assertEquals("surface=desktop%20pylon", seenQuery)
        }

    @Test
    fun pluginApiRejectsTraversalAndUninstalledPlugins() =
        runTest {
            var calls = 0
            val engine =
                MockEngine {
                    calls += 1
                    jsonResponse("""{}""")
                }
            val pluginApi = api(engine)

            assertFailsWith<IllegalArgumentException> { pluginApi.get("..") }
            assertFailsWith<IllegalArgumentException> { pluginApi.get("a/b") }
            assertFailsWith<IllegalArgumentException> {
                pluginApi.get("pending", query = mapOf("a?b" to "value"))
            }
            assertFailsWith<IllegalArgumentException> {
                PluginApi(createHermesHttpClient(engine), baseUrl, setOf("dropvault"), "hermes-warden")
            }
            assertEquals(0, calls)
        }

    @Test
    fun pluginApiMaps401ToSessionExpiry() =
        runTest {
            val engine = MockEngine { jsonResponse("""{"detail":"expired"}""", HttpStatusCode.Unauthorized) }

            val response = api(engine).get("pending")

            assertEquals(401, response.code)
            assertEquals(HttpAuthFailure.SessionExpired, response.authFailure(HttpAuthContext.Authenticated))
        }

    @Test
    fun pluginApiKeepsNonJsonErrorBodyTyped() =
        runTest {
            val engine =
                MockEngine {
                    respond(
                        content = "upstream boom",
                        status = HttpStatusCode.BadGateway,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Plain.toString()),
                    )
                }

            val response = api(engine).get("pending")

            assertEquals(502, response.code)
            assertEquals("upstream boom", response.errorBody())
            val error = response.error
            assertTrue(error is GatewayError.Refused)
            assertEquals(502, error.code)
            assertTrue(error.retryable)
        }

    @Test
    fun pluginApiRejectsOversizedResponse() =
        runTest {
            val engine = MockEngine { jsonResponse("x".repeat(1_048_577)) }

            assertFailsWith<SerializationException> { api(engine).get("pending") }
        }

    @Test
    fun pluginApiDoesNotFollowRedirects() =
        runTest {
            var calls = 0
            val engine =
                MockEngine {
                    calls += 1
                    respond(
                        content = "",
                        status = HttpStatusCode.Found,
                        headers = headersOf(HttpHeaders.Location, "https://evil.example/steal"),
                    )
                }

            val response = api(engine).get("pending")

            assertEquals(302, response.code)
            assertEquals(1, calls)
        }

    @Test
    fun pluginApiRejectsPlainHttpSecretsOffLoopback() =
        runTest {
            val httpRemote =
                ServerEndpoint.parse(
                    "http://192.168.1.50:9119/",
                    CleartextPolicy.ALLOW_WITH_WARNING,
                ).baseUrl
            val engine = MockEngine { jsonResponse("""{}""") }

            assertFailsWith<IllegalStateException> {
                api(engine, serverBaseUrl = httpRemote).post(
                    "prompts",
                    "id",
                    "answer",
                    body = buildJsonObject { put("value", "secret") },
                    secretBearing = true,
                )
            }
        }

    @Test
    fun pluginApiAllowsLoopbackHttpSecretsInDevelopment() =
        runTest {
            val loopback =
                ServerEndpoint.parse(
                    "http://127.0.0.1:9119/",
                    CleartextPolicy.ALLOW_WITH_WARNING,
                ).baseUrl
            val engine = MockEngine { jsonResponse("""{}""") }

            val response =
                api(engine, serverBaseUrl = loopback).post(
                    "prompts",
                    "id",
                    "answer",
                    body = buildJsonObject { put("value", "loopback-secret") },
                    secretBearing = true,
                )

            assertTrue(response.isSuccessful)
        }

    @Test
    fun pluginApiLogsOnlyMethodAndRouteTemplate() =
        runTest {
            val engine = MockEngine { jsonResponse("""{"ok":true}""") }
            val before = HermesLog.records.value.size
            val secret = "top-secret-value-123"

            api(engine).post(
                "prompts",
                "abc123",
                "answer",
                query = mapOf("surface" to secret),
                body = buildJsonObject { put("value", secret) },
                secretBearing = true,
            )

            val pluginLogs = HermesLog.records.value.drop(before).filter { it.component == "net" }
            assertTrue(pluginLogs.isNotEmpty())
            pluginLogs.forEach { record ->
                assertTrue(record.message.contains("/api/plugins/hermes-warden/{path}"))
                assertFalse(record.message.contains("prompts"))
                assertFalse(record.message.contains("abc123"))
                assertFalse(record.message.contains(secret))
                assertNotNull(record.attributes["duration_ms"])
            }
        }
}
