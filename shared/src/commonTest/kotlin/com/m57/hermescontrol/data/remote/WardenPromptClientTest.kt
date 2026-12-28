package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.util.HermesLog
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WardenPromptClientTest {
    private val baseUrl = ServerEndpoint.parse("https://gw.example/").baseUrl
    private val surface = "desktop-pylon-0123456789abcdef"

    private fun MockRequestHandleScope.jsonResponse(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ) = respond(
        content = body,
        status = status,
        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
    )

    private fun client(engine: MockEngine): WardenPromptClient =
        WardenPromptClient(
            PluginApi(createHermesHttpClient(engine), baseUrl, setOf("hermes-warden"), "hermes-warden"),
            surface,
        )

    private fun bodyJson(request: io.ktor.client.request.HttpRequestData): JsonObject =
        Json.parseToJsonElement((request.body as TextContent).text).jsonObject

    @Test
    fun `pending parses unlock prompt and answer sends background flag`() =
        runTest {
            val requests = mutableListOf<io.ktor.client.request.HttpRequestData>()
            val engine =
                MockEngine { request ->
                    requests += request
                    when {
                        request.url.encodedPath.endsWith("/pending") ->
                            jsonResponse(
                                "{\"ok\":true,\"prompts\":[{\"id\":\"prm_1\",\"kind\":\"unlock\"," +
                                    "\"title\":\"Unlock Bitwarden\",\"attempts\":0}],\"tickets\":[]}",
                            )

                        request.url.encodedPath.endsWith("/ack") ->
                            jsonResponse("""{"ok":true,"id":"prm_1","kind":"unlock"}""")

                        else -> jsonResponse("""{"ok":true,"working":true}""")
                    }
                }
            val warden = client(engine)

            val pending = warden.pending()
            val prompt = assertIs<PluginPromptPending.Prompt>(pending).prompt
            assertEquals("prm_1", prompt.id)
            assertEquals("unlock", prompt.kind)
            assertEquals(listOf("Master password"), prompt.fields.map { it.label })
            assertTrue(warden.ack(prompt.id))

            val answer = warden.answer(prompt, mapOf("password" to "secret-master"))
            assertEquals(PluginPromptSubmitResult.Working, answer)

            val pendingRequest = requests[0]
            assertEquals(surface, pendingRequest.url.parameters["surface"])
            val ackBody = bodyJson(requests[1])
            assertEquals(surface, ackBody["surface"]?.jsonPrimitive?.content)
            val answerBody = bodyJson(requests[2])
            assertEquals(surface, answerBody["surface"]?.jsonPrimitive?.content)
            assertEquals("secret-master", answerBody["values"]?.jsonObject?.get("password")?.jsonPrimitive?.content)
            assertTrue(answerBody["background"]?.jsonPrimitive?.content?.toBoolean() == true)
        }

    @Test
    fun `login two factor preserves email and method and cancel has no background`() =
        runTest {
            val requests = mutableListOf<io.ktor.client.request.HttpRequestData>()
            val engine =
                MockEngine { request ->
                    requests += request
                    when {
                        request.url.encodedPath.endsWith("/pending") ->
                            jsonResponse(
                                "{\"ok\":true,\"prompts\":[{\"id\":\"prm_2\",\"kind\":\"login\"," +
                                    "\"need\":\"two_factor\",\"email\":\"me@example.com\"}],\"tickets\":[]}",
                            )

                        else -> jsonResponse("""{"ok":true,"status":"cancelled"}""")
                    }
                }
            val warden = client(engine)
            val prompt = assertIs<PluginPromptPending.Prompt>(warden.pending()).prompt

            assertEquals(listOf("code"), prompt.fields.map { it.key })
            assertEquals("me@example.com", prompt.initialValues["email"])
            assertEquals("0", prompt.initialValues["method"])

            val cancelled = warden.cancel(prompt)
            assertEquals(PluginPromptSubmitResult.Done, cancelled)
            val cancelBody = bodyJson(requests[1])
            assertTrue(cancelBody["cancel"]?.jsonPrimitive?.content?.toBoolean() == true)
            assertEquals(surface, cancelBody["surface"]?.jsonPrimitive?.content)
            assertFalse("background" in cancelBody)
        }

    @Test
    fun `confirm answer sends boolean confirmed value`() =
        runTest {
            val requests = mutableListOf<io.ktor.client.request.HttpRequestData>()
            val engine =
                MockEngine { request ->
                    requests += request
                    when {
                        request.url.encodedPath.endsWith("/pending") ->
                            jsonResponse(
                                "{\"ok\":true,\"prompts\":[{\"id\":\"prm_3\",\"kind\":\"confirm\"," +
                                    "\"message\":\"Run this?\",\"danger\":true}],\"tickets\":[]}",
                            )

                        else -> jsonResponse("""{"ok":true,"status":"done"}""")
                    }
                }
            val warden = client(engine)
            val prompt = assertIs<PluginPromptPending.Prompt>(warden.pending()).prompt
            assertTrue(prompt.danger)
            assertTrue(prompt.fields.isEmpty())

            assertEquals(PluginPromptSubmitResult.Done, warden.answer(prompt, mapOf("confirmed" to "true")))
            val answerBody = bodyJson(requests[1])
            assertEquals(true, answerBody["values"]?.jsonObject?.get("confirmed")?.jsonPrimitive?.content?.toBoolean())
        }

    @Test
    fun `unknown kind is unsupported and never acked`() =
        runTest {
            var calls = 0
            val engine =
                MockEngine {
                    calls += 1
                    jsonResponse(
                        """{"ok":true,"prompts":[{"id":"prm_4","kind":"hardware"}],"tickets":[]}""",
                    )
                }

            val result = client(engine).pending()

            assertEquals(PluginPromptPending.Unsupported("prm_4"), result)
            assertEquals(1, calls)
        }

    @Test
    fun `session expiry and malformed responses fail safely`() =
        runTest {
            val unauthorized =
                MockEngine { jsonResponse("""{"detail":"expired"}""", HttpStatusCode.Unauthorized) }
            val expired = assertIs<PluginPromptPending.Failure>(client(unauthorized).pending())
            assertTrue(expired.sessionExpired)

            val malformed = MockEngine { jsonResponse("""{"ok":true}""") }
            assertIs<PluginPromptPending.Failure>(client(malformed).pending())
        }

    @Test
    fun `secret answer never appears in logs`() =
        runTest {
            val secret = "warden-super-secret-42"
            val engine =
                MockEngine { request ->
                    if (request.url.encodedPath.endsWith("/pending")) {
                        jsonResponse(
                            "{\"ok\":true,\"prompts\":[{\"id\":\"prm_5\",\"kind\":\"secret\"," +
                                "\"label\":\"GitHub token\"}],\"tickets\":[]}",
                        )
                    } else {
                        jsonResponse("""{"ok":true,"status":"done"}""")
                    }
                }
            val warden = client(engine)
            val prompt = assertIs<PluginPromptPending.Prompt>(warden.pending()).prompt
            val before = HermesLog.records.value.size

            warden.answer(prompt, mapOf("value" to secret))

            val logs = HermesLog.records.value.drop(before)
            logs.forEach { record -> assertFalse(record.message.contains(secret)) }
            assertFalse(logs.any { it.attributes.values.any { value -> value.contains(secret) } })
        }
}
