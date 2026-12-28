package com.m57.hermescontrol.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement

enum class PluginHttpMethod {
    GET,
    POST,
    PUT,
    PATCH,
    DELETE,
}

/**
 * Scoped, authenticated client for one installed plugin's REST routes.
 *
 * The path is built from validated segments and always resolved below the configured gateway
 * base URL. Redirects are disabled so a plugin route cannot bounce the session cookie to another
 * origin. Response bodies are capped and requests carry a short timeout because plugin UI polling
 * must not pin a connection indefinitely.
 */
class PluginApi internal constructor(
    private val client: HttpClient,
    private val baseUrl: ServerBaseUrl,
    installedPluginIds: Set<String>,
    pluginId: String,
) {
    private val pluginId: String = PluginApiPath.requirePluginId(pluginId)
    private val requestClient: HttpClient = client.config { followRedirects = false }.withNetworkLog()

    init {
        require(this.pluginId in installedPluginIds) { "Plugin is not installed" }
    }

    suspend fun get(
        vararg segments: String,
        query: Map<String, String?> = emptyMap(),
        secretBearing: Boolean = false,
    ): GatewayResponse<JsonElement> = request(PluginHttpMethod.GET, segments.toList(), query, null, secretBearing)

    suspend fun post(
        vararg segments: String,
        query: Map<String, String?> = emptyMap(),
        body: JsonElement? = null,
        secretBearing: Boolean = false,
    ): GatewayResponse<JsonElement> = request(PluginHttpMethod.POST, segments.toList(), query, body, secretBearing)

    suspend fun put(
        vararg segments: String,
        query: Map<String, String?> = emptyMap(),
        body: JsonElement? = null,
        secretBearing: Boolean = false,
    ): GatewayResponse<JsonElement> = request(PluginHttpMethod.PUT, segments.toList(), query, body, secretBearing)

    suspend fun patch(
        vararg segments: String,
        query: Map<String, String?> = emptyMap(),
        body: JsonElement? = null,
        secretBearing: Boolean = false,
    ): GatewayResponse<JsonElement> = request(PluginHttpMethod.PATCH, segments.toList(), query, body, secretBearing)

    suspend fun delete(
        vararg segments: String,
        query: Map<String, String?> = emptyMap(),
        secretBearing: Boolean = false,
    ): GatewayResponse<JsonElement> = request(PluginHttpMethod.DELETE, segments.toList(), query, null, secretBearing)

    suspend fun request(
        method: PluginHttpMethod,
        segments: List<String>,
        query: Map<String, String?> = emptyMap(),
        body: JsonElement? = null,
        secretBearing: Boolean = false,
    ): GatewayResponse<JsonElement> {
        requireSecureTransportForSecrets(secretBearing)
        val encodedQuery = query.map { (key, value) -> requireQueryKey(key) to value }
        val apiPath = PluginApiPath.apiPath(pluginId, *segments.toTypedArray())
        val relativePath =
            queryPath(
                apiPath,
                *encodedQuery.toTypedArray(),
            )
        val response =
            requestClient.request(baseUrl.resolve(relativePath).toString()) {
                this.method = method.toKtor()
                header(ROUTE_TEMPLATE_HEADER, "/api/plugins/$pluginId/{path}")
                timeout {
                    connectTimeoutMillis = PLUGIN_CONNECT_TIMEOUT_MILLIS
                    requestTimeoutMillis = PLUGIN_REQUEST_TIMEOUT_MILLIS
                    socketTimeoutMillis = PLUGIN_SOCKET_TIMEOUT_MILLIS
                }
                if (body != null) {
                    setBody(TextContent(body.toString(), ContentType.Application.Json))
                }
            }
        val text = readBoundedBody(response)
        if (!response.status.isSuccess()) {
            return GatewayResponse.error(response.status.value, text)
        }
        if (text.isBlank()) return GatewayResponse(response.status.value, null, null)
        return GatewayResponse(response.status.value, HermesJson.instance.parseToJsonElement(text), null)
    }

    private fun requireSecureTransportForSecrets(secretBearing: Boolean) {
        if (!secretBearing || baseUrl.isHttps || baseUrl.host.isLoopbackHost()) return
        throw IllegalStateException("HTTPS is required for secret-bearing plugin API calls")
    }

    private suspend fun readBoundedBody(response: io.ktor.client.statement.HttpResponse): String {
        response.headers[HttpHeaders.ContentLength]?.toLongOrNull()?.let { length ->
            if (length > MAX_RESPONSE_BYTES) throw SerializationException("Plugin API response is too large")
        }
        val bytes = response.bodyAsChannel().readRemaining(MAX_RESPONSE_BYTES + 1).readByteArray()
        if (bytes.size > MAX_RESPONSE_BYTES) throw SerializationException("Plugin API response is too large")
        return bytes.decodeToString()
    }

    private fun requireQueryKey(key: String): String {
        require(key.isNotEmpty() && key.all { it.isLetterOrDigit() || it in "_.-" }) { "Invalid plugin query key" }
        return key
    }

    private fun PluginHttpMethod.toKtor(): HttpMethod =
        when (this) {
            PluginHttpMethod.GET -> HttpMethod.Get
            PluginHttpMethod.POST -> HttpMethod.Post
            PluginHttpMethod.PUT -> HttpMethod.Put
            PluginHttpMethod.PATCH -> HttpMethod.Patch
            PluginHttpMethod.DELETE -> HttpMethod.Delete
        }

    companion object {
        const val ROUTE_TEMPLATE_HEADER: String = "X-Pylon-Route-Template"

        private const val MAX_RESPONSE_BYTES: Long = 1_048_576L
        private const val PLUGIN_CONNECT_TIMEOUT_MILLIS: Long = 5_000L
        private const val PLUGIN_REQUEST_TIMEOUT_MILLIS: Long = 10_000L
        private const val PLUGIN_SOCKET_TIMEOUT_MILLIS: Long = 10_000L
    }
}

private fun String.isLoopbackHost(): Boolean =
    equals("localhost", ignoreCase = true) ||
        this == "::1" ||
        startsWith("127.")
