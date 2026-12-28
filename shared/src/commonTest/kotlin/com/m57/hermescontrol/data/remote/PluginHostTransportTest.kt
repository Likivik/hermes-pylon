package com.m57.hermescontrol.data.remote

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PluginHostTransportTest {
    private val baseUrl = ServerEndpoint.parse("https://gw.example/").baseUrl

    @Test
    fun pluginApiPathBuildsScopedEncodedSegments() {
        assertEquals(
            "api/plugins/hermes-warden/pending",
            PluginApiPath.apiPath("hermes-warden", "pending"),
        )
        assertEquals(
            "api/plugins/hermes-warden/a%20b",
            PluginApiPath.apiPath("hermes-warden", "a b"),
        )
        assertEquals(
            "api/plugins/hermes-warden",
            PluginApiPath.apiPath("hermes-warden"),
        )
    }

    @Test
    fun pluginApiPathRejectsEscapesAndForeignTargets() {
        listOf("", "../x", "x/y", "x\\y", "x%2fy", ".hidden", "x".repeat(129)).forEach { pluginId ->
            assertFailsWith<IllegalArgumentException>("plugin id should be rejected: $pluginId") {
                PluginApiPath.requirePluginId(pluginId)
            }
        }
        listOf("", ".", "..", "../x", "a/b", "a\\b", "a?b", "a#b", "a%2fb", "http://evil").forEach { segment ->
            assertFailsWith<IllegalArgumentException>("segment should be rejected: $segment") {
                PluginApiPath.apiPath("hermes-warden", segment)
            }
        }
    }

    @Test
    fun pluginSocketTicketMintIsPluginScoped() =
        runTest {
            val seen = mutableListOf<String>()
            val engine =
                MockEngine { request ->
                    val query = request.url.encodedQuery
                    val path = request.url.encodedPath + if (query.isEmpty()) "" else "?$query"
                    seen += "${request.method.value} $path"
                    respond(
                        content = """{"ticket":"one-use-ticket","ttl_seconds":30,"plugin":"hermes-warden"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
            val api = HermesApi(createHermesHttpClient(engine), baseUrl)

            val response = api.mintPluginSocketTicket("hermes-warden", profile = "default")

            assertTrue(response.isSuccessful)
            assertEquals("one-use-ticket", response.body()?.ticket)
            assertEquals(30, response.body()?.ttlSeconds)
            assertEquals("hermes-warden", response.body()?.plugin)
            assertEquals(
                listOf("POST /api/webapp/socket-ticket?socket=plugin&profile=default&plugin=hermes-warden"),
                seen,
            )
        }

    @Test
    fun pluginSocketTicketRejectsForeignResponseScope() =
        runTest {
            val engine =
                MockEngine {
                    respond(
                        content = """{"ticket":"one-use-ticket","ttl_seconds":30,"plugin":"dropvault"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
            val api = HermesApi(createHermesHttpClient(engine), baseUrl)

            assertFailsWith<kotlinx.serialization.SerializationException> {
                api.mintPluginSocketTicket("hermes-warden")
            }
        }
}
