package com.m57.hermescontrol.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.KSerializer
import kotlinx.serialization.decodeFromString

/**
 * The one HTTP execution path for [HermesApi].
 *
 * Every route goes through this class, so request construction, execution, status/error typing and
 * body decoding live in one place. Failures are returned as [GatewayResponse] values carrying a
 * typed [GatewayError][com.m57.hermescontrol.data.edge.GatewayError] via `httpGatewayError`;
 * `safeApiCall` then owns retry/auth policy over that value. Decoding failures still propagate the
 * bare `SerializationException`, matching the Retrofit converter contract that
 * [HermesApiTest] pins.
 */
@Suppress("TooManyFunctions")
internal class HttpExecutor(
    @PublishedApi internal val client: HttpClient,
    private val baseUrl: ServerBaseUrl,
) {
    @PublishedApi
    internal fun url(path: String): String = baseUrl.resolve(path).toString()

    /**
     * Route through a typed descriptor: the descriptor owns the verb, path construction and
     * result serializer, so a route call site never builds a raw path or picks a decoder.
     */
    internal suspend fun <P, R> execute(
        route: HttpRoute<P, R>,
        request: P,
    ): GatewayResponse<R> {
        val path = url(route.path(request))
        val body = route.body(request)
        val response =
            when (route.verb) {
                HttpVerb.GET -> client.get(path)
                HttpVerb.POST -> client.post(path) { attachBody(body) }
                HttpVerb.PUT -> client.put(path) { attachBody(body) }
                HttpVerb.PATCH -> client.patch(path) { attachBody(body) }
                HttpVerb.DELETE -> client.delete(path) { attachBody(body) }
            }
        if (route.resultKind == HttpResultKind.BYTES) {
            @Suppress("UNCHECKED_CAST")
            return bytes(response) as GatewayResponse<R>
        }
        val serializer = route.resultSerializer
        if (serializer == null) {
            @Suppress("UNCHECKED_CAST")
            return empty(response) as GatewayResponse<R>
        }
        return decodeSerialized(response, serializer)
    }

    private fun HttpRequestBuilder.attachBody(body: HttpBody?) {
        when (body) {
            null -> Unit
            is HttpBody.Json<*> -> {
                contentType(ContentType.Application.Json)
                setBody(body.encode())
            }
            is HttpBody.Multipart -> setBody(body.content)
        }
    }

    private suspend fun bytes(response: HttpResponse): GatewayResponse<ByteArray> =
        if (response.status.isSuccess()) {
            GatewayResponse(response.status.value, response.bodyAsBytes(), null)
        } else {
            GatewayResponse(response.status.value, null, response.bodyAsText())
        }

    internal suspend inline fun <reified T> get(path: String): GatewayResponse<T> = decode(client.get(url(path)))

    internal suspend inline fun <reified T> post(path: String): GatewayResponse<T> = decode(client.post(url(path)))

    internal suspend inline fun <reified B, reified T> post(
        path: String,
        body: B,
    ): GatewayResponse<T> =
        decode(
            client.post(url(path)) {
                contentType(ContentType.Application.Json)
                setBody(body)
            },
        )

    internal suspend inline fun <reified B, reified T> put(
        path: String,
        body: B,
    ): GatewayResponse<T> =
        decode(
            client.put(url(path)) {
                contentType(ContentType.Application.Json)
                setBody(body)
            },
        )

    internal suspend inline fun <reified B, reified T> patch(
        path: String,
        body: B,
    ): GatewayResponse<T> =
        decode(
            client.patch(url(path)) {
                contentType(ContentType.Application.Json)
                setBody(body)
            },
        )

    internal suspend inline fun <reified T> delete(path: String): GatewayResponse<T> = decode(client.delete(url(path)))

    internal suspend inline fun <reified B, reified T> delete(
        path: String,
        body: B,
    ): GatewayResponse<T> =
        decode(
            client.delete(url(path)) {
                contentType(ContentType.Application.Json)
                setBody(body)
            },
        )

    internal suspend inline fun <reified T> postMultipart(
        path: String,
        content: MultiPartFormDataContent,
    ): GatewayResponse<T> = decode(client.post(url(path)) { setBody(content) })

    internal suspend fun getUnit(path: String): GatewayResponse<Unit> = empty(client.get(url(path)))

    internal suspend fun postUnit(path: String): GatewayResponse<Unit> = empty(client.post(url(path)))

    internal suspend inline fun <reified B> postUnit(
        path: String,
        body: B,
    ): GatewayResponse<Unit> =
        empty(
            client.post(url(path)) {
                contentType(ContentType.Application.Json)
                setBody(body)
            },
        )

    internal suspend inline fun <reified B> putUnit(
        path: String,
        body: B,
    ): GatewayResponse<Unit> =
        empty(
            client.put(url(path)) {
                contentType(ContentType.Application.Json)
                setBody(body)
            },
        )

    internal suspend inline fun <reified B> patchUnit(
        path: String,
        body: B,
    ): GatewayResponse<Unit> =
        empty(
            client.patch(url(path)) {
                contentType(ContentType.Application.Json)
                setBody(body)
            },
        )

    internal suspend fun deleteUnit(path: String): GatewayResponse<Unit> = empty(client.delete(url(path)))

    internal suspend inline fun <reified B> deleteUnit(
        path: String,
        body: B,
    ): GatewayResponse<Unit> =
        empty(
            client.delete(url(path)) {
                contentType(ContentType.Application.Json)
                setBody(body)
            },
        )

    /**
     * Password login sends a pre-built JSON string and carries its own short timeout.
     *
     * Kept as its own entry point so the caller can classify a 401 as wrong password instead of
     * session expiry ([HttpAuthContext.Login]).
     */
    internal suspend fun postRawJsonUnit(
        path: String,
        jsonBody: String,
        timeoutMillis: Long,
    ): GatewayResponse<Unit> {
        val response =
            client.post(url(path)) {
                contentType(ContentType.Application.Json)
                setBody(jsonBody)
                timeout {
                    requestTimeoutMillis = timeoutMillis
                    connectTimeoutMillis = timeoutMillis
                }
            }
        return empty(response)
    }

    internal suspend fun getBytes(path: String): GatewayResponse<ByteArray> = bytes(client.get(url(path)))

    /**
     * Status codes become values; deserialization failures propagate.
     *
     * The body is decoded from raw text with [HermesJson] rather than through
     * `ContentNegotiation`. Ktor's converter only engages when the response carries a matching
     * `Content-Type`, and throws `NoTransformationFoundException` when it does not; Retrofit's
     * converter never inspected the response content type at all. Decoding the text directly keeps
     * the two transports' behaviour identical and restores the bare `SerializationException` that
     * the app's existing `catch (SerializationException)` sites expect.
     */
    @PublishedApi
    internal suspend inline fun <reified T> decode(response: HttpResponse): GatewayResponse<T> {
        if (!response.status.isSuccess()) {
            return GatewayResponse(response.status.value, null, response.bodyAsText())
        }
        val text = response.bodyAsText()
        if (text.isBlank()) {
            // No content (204/205, or an intentionally empty 200) is a successful
            // response with no value, not a decode failure. Retrofit behaved the
            // same way by leaving `body()` null.
            return GatewayResponse(response.status.value, null, null)
        }
        return GatewayResponse(response.status.value, HermesJson.instance.decodeFromString<T>(text), null)
    }

    /**
     * Same contract as [decode], with the serializer supplied by a typed route descriptor rather
     * than reified at the call site.
     */
    internal suspend fun <T> decodeSerialized(
        response: HttpResponse,
        serializer: KSerializer<T>,
    ): GatewayResponse<T> {
        if (!response.status.isSuccess()) {
            return GatewayResponse(response.status.value, null, response.bodyAsText())
        }
        val text = response.bodyAsText()
        if (text.isBlank()) {
            return GatewayResponse(response.status.value, null, null)
        }
        return GatewayResponse(response.status.value, HermesJson.instance.decodeFromString(serializer, text), null)
    }

    /** For endpoints typed `Response<Unit>`, where the body is not read. */
    internal suspend fun empty(response: HttpResponse): GatewayResponse<Unit> =
        if (response.status.isSuccess()) {
            GatewayResponse(response.status.value, Unit, null)
        } else {
            GatewayResponse(response.status.value, null, response.bodyAsText())
        }
}
