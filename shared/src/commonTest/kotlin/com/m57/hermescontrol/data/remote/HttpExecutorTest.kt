package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.edge.GatewayError
import com.m57.hermescontrol.data.local.AuthSessionState
import com.m57.hermescontrol.util.HermesLog
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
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
 * The executor is the single HTTP door: these cases pin request routing, status/error typing,
 * decoding and the retry/auth policy that [safeApiCall] runs over its results.
 */
class HttpExecutorTest {
    private val baseUrl = ServerEndpoint.parse("https://gw.example/").baseUrl

    private data class Recorded(
        val method: String,
        val pathAndQuery: String,
        val contentType: String?,
        val body: String?,
    )

    private fun executor(engine: MockEngine) = HttpExecutor(createHermesHttpClient(engine), baseUrl)

    private fun jsonEngine(
        recorded: MutableList<Recorded> = mutableListOf(),
        respond: (Recorded) -> Pair<HttpStatusCode, String> = { HttpStatusCode.OK to "{}" },
    ) = MockEngine { request ->
        val query = request.url.encodedQuery
        val pathAndQuery =
            if (query.isEmpty()) request.url.encodedPath else request.url.encodedPath + "?" + query
        val entry =
            Recorded(
                method = request.method.value,
                pathAndQuery = pathAndQuery,
                contentType = request.body.contentType?.toString(),
                body = request.body.toByteArray().decodeToString().ifEmpty { null },
            )
        recorded += entry
        val (status, body) = respond(entry)
        respond(body, status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
    }

    @BeforeTest
    fun clearRing() {
        HermesLog.ring.clear()
    }

    @AfterTest
    fun tearDown() {
        AuthRenewal.resetForTest()
        AuthSessionState.resetForTest()
        HermesLog.ring.clear()
    }

    @Test
    fun routesGetAndDecodesTheBody() =
        runTest {
            val recorded = mutableListOf<Recorded>()
            val engine =
                jsonEngine(recorded) {
                    HttpStatusCode.OK to """{"name":"weather"}"""
                }

            val response = executor(engine).get<Map<String, String>>("api/skills?q=weather")

            assertEquals(listOf("GET /api/skills?q=weather null null"), recorded.map { it.toStringLike() })
            assertTrue(response.isSuccessful)
            assertEquals("weather", response.body()?.get("name"))
        }

    @Test
    fun routesEveryMethodWithJsonBodies() =
        runTest {
            val recorded = mutableListOf<Recorded>()
            val engine = jsonEngine(recorded) { HttpStatusCode.OK to "{}" }
            val subject = executor(engine)

            subject.post<Map<String, String>, Map<String, String>>("api/post", mapOf("a" to "1"))
            subject.put<Map<String, String>, Map<String, String>>("api/put", mapOf("b" to "2"))
            subject.patch<Map<String, String>, Map<String, String>>("api/patch", mapOf("c" to "3"))
            subject.delete<Map<String, String>, Map<String, String>>("api/delete-body", mapOf("d" to "4"))
            subject.delete<Map<String, String>>("api/delete")

            assertEquals(
                listOf(
                    "POST /api/post application/json {\"a\":\"1\"}",
                    "PUT /api/put application/json {\"b\":\"2\"}",
                    "PATCH /api/patch application/json {\"c\":\"3\"}",
                    "DELETE /api/delete-body application/json {\"d\":\"4\"}",
                    "DELETE /api/delete null null",
                ),
                recorded.map { it.toStringLike() },
            )
        }

    @Test
    fun unitRoutesAcceptEmptyBodiesAndKeepFailureTyping() =
        runTest {
            val recorded = mutableListOf<Recorded>()
            val engine =
                jsonEngine(recorded) {
                    HttpStatusCode.Conflict to """{"detail":"busy"}"""
                }
            val subject = executor(engine)

            val patched = subject.patchUnit("api/tasks/1", mapOf("title" to "x"))
            val posted = subject.postUnit("api/run")
            val deleted = subject.deleteUnit("api/files", mapOf("path" to "a"))

            assertEquals(
                listOf(
                    "PATCH /api/tasks/1 application/json {\"title\":\"x\"}",
                    "POST /api/run null null",
                    "DELETE /api/files application/json {\"path\":\"a\"}",
                ),
                recorded.map { it.toStringLike() },
            )
            assertFalse(patched.isSuccessful)
            assertNull(patched.body())
            assertEquals(GatewayError.Refused(409, "busy", "busy", retryable = false), patched.error)
            assertEquals(409, posted.error?.let { (it as GatewayError.Refused).code })
            assertEquals(409, deleted.error?.let { (it as GatewayError.Refused).code })
        }

    @Test
    fun emptySuccessBodyDecodesToNullWithoutThrowing() =
        runTest {
            val engine =
                MockEngine {
                    respond("", HttpStatusCode.NoContent, headersOf(HttpHeaders.ContentType, "application/json"))
                }

            val response = executor(engine).get<Map<String, String>>("api/empty")

            assertTrue(response.isSuccessful)
            assertEquals(204, response.code)
            assertNull(response.body())
        }

    @Test
    fun malformedSuccessBodyStillThrowsBareSerializationException() =
        runTest {
            val engine =
                MockEngine {
                    respond("[{\"name\":", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }

            assertNotNull(
                runCatching { executor(engine).get<Map<String, String>>("api/broken") }
                    .exceptionOrNull() as? SerializationException,
            )
        }

    @Test
    fun failureStatusParsesFastApiDetailIntoRefused() =
        runTest {
            val engine =
                jsonEngine { HttpStatusCode.NotFound to """{"detail":"unknown profile"}""" }

            val response = executor(engine).get<Map<String, String>>("api/profiles/nope")

            assertFalse(response.isSuccessful)
            assertEquals(404, response.code)
            assertNull(response.body())
            assertEquals("""{"detail":"unknown profile"}""", response.errorBody())
            assertEquals(GatewayError.Refused(404, "unknown profile", "unknown profile"), response.error)
        }

    @Test
    fun retryableStatusesAreFlaggedOnTheTypedError() =
        runTest {
            suspend fun errorFor(status: HttpStatusCode): GatewayError.Refused {
                val engine = jsonEngine { status to """{"detail":"busy"}""" }
                val error = executor(engine).get<Map<String, String>>("api/x").error
                return assertIs<GatewayError.Refused>(error)
            }

            assertTrue(errorFor(HttpStatusCode.TooManyRequests).retryable)
            assertTrue(errorFor(HttpStatusCode.ServiceUnavailable).retryable)
            assertFalse(errorFor(HttpStatusCode.BadRequest).retryable)
        }

    @Test
    fun safeApiCallRetriesExecutorRefusalAndSucceedsOnNextAttempt() =
        runTest {
            var attempts = 0
            val engine =
                MockEngine {
                    attempts++
                    if (attempts == 1) {
                        respond("""{"detail":"busy"}""", HttpStatusCode.ServiceUnavailable)
                    } else {
                        respond("""{"ok":"yes"}""", HttpStatusCode.OK)
                    }
                }
            val subject = executor(engine)

            val result =
                safeApiCall(operation = "load retry", retries = 1) {
                    subject.get<Map<String, String>>("api/retry")
                }

            assertEquals(2, attempts)
            val success = assertIs<NetworkResult.Success<Map<String, String>>>(result)
            assertEquals("yes", success.data["ok"])
        }

    @Test
    fun authenticated401SignsOutWhileLoginContextStaysWrongPassword() =
        runTest {
            val engine = jsonEngine { HttpStatusCode.Unauthorized to """{"detail":"expired"}""" }
            val subject = executor(engine)

            val unauthenticated =
                subject.get<Map<String, String>>("api/status").authFailure(HttpAuthContext.Login)
            assertEquals(HttpAuthFailure.WrongPassword, unauthenticated)

            AuthSessionState.markAuthenticated()
            val result =
                safeApiCall<Map<String, String>>(operation = "load status") {
                    subject.get("api/status")
                }

            val failure = assertIs<NetworkResult.Failure>(result)
            assertIs<NetworkError.AuthExpired>(failure.error)
            assertTrue(AuthSessionState.signInRequired.value)
        }

    @Test
    fun rawBytesPassThroughUnchangedAndFailedDownloadsCarryTypedError() =
        runTest {
            val engine =
                MockEngine { request ->
                    if (request.url.encodedPath.endsWith("/ok")) {
                        respond(
                            byteArrayOf(0, 1, 2, 3),
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/octet-stream"),
                        )
                    } else {
                        respond(
                            """{"detail":"gone"}""",
                            HttpStatusCode.Gone,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }
                }
            val subject = executor(engine)

            val ok = subject.getBytes("api/files/download/ok")
            assertTrue(ok.isSuccessful)
            assertEquals(listOf<Byte>(0, 1, 2, 3), ok.body()?.toList())

            val failed = subject.getBytes("api/files/download/missing")
            assertFalse(failed.isSuccessful)
            assertEquals(GatewayError.Refused(410, "gone", "gone"), failed.error)
        }

    @Test
    fun multipartAndRawLoginBodiesRouteThroughTheExecutor() =
        runTest {
            val recorded = mutableListOf<Recorded>()
            val engine = jsonEngine(recorded) { HttpStatusCode.OK to "{}" }
            val subject = executor(engine)

            subject.postMultipart<Map<String, String>>(
                "api/files/upload-stream",
                MultiPartFormDataContent(
                    formData {
                        append("path", "docs/a.txt")
                        append("overwrite", "true")
                        append(
                            "file",
                            byteArrayOf(65, 66),
                            Headers.build {
                                append(HttpHeaders.ContentType, "text/plain")
                                append(HttpHeaders.ContentDisposition, "filename=\"a.txt\"")
                            },
                        )
                    },
                ),
            )
            subject.postRawJsonUnit("auth/password-login", """{"password":"hunter2"}""", 5_000)

            assertEquals("POST /api/files/upload-stream", recorded[0].let { "${it.method} ${it.pathAndQuery}" })
            assertTrue(recorded[0].contentType!!.startsWith("multipart/form-data"))
            assertTrue(recorded[0].body!!.contains("name=\"path\""))
            assertTrue(recorded[0].body!!.contains("docs/a.txt"))
            assertTrue(recorded[0].body!!.contains("AB"))
            assertEquals("POST /auth/password-login", recorded[1].let { "${it.method} ${it.pathAndQuery}" })
            assertEquals(ContentType.Application.Json.toString(), recorded[1].contentType)
            assertEquals("""{"password":"hunter2"}""", recorded[1].body)
        }

    private fun Recorded.toStringLike(): String = "$method $pathAndQuery $contentType $body"
}
