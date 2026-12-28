package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.diag.NetworkLog
import com.m57.hermescontrol.util.nowMillis
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.plugin
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlin.random.Random

/**
 * Transport policy for a gateway [HttpClient], mirrored from the values baked
 * into `OkHttpProvider` so the two stacks behave the same during migration.
 *
 * [OkHttpProvider] sets connect 15s / read 30s / write 15s on every client, 5s
 * for probes, and an unbounded read timeout on the WebSocket client.
 */
data class HermesHttpConfig(
    val connectTimeoutMillis: Long = 15_000,
    val requestTimeoutMillis: Long = 30_000,
    val socketTimeoutMillis: Long = 30_000,
    /**
     * Connection-level retries. Deliberately mirrors OkHttp's
     * `retryOnConnectionFailure(true)` and NOT a 5xx/TIMEOUT retry loop: the app
     * already backs off for 5xx, 429 and timeouts in `safeApiCall`, and retrying
     * those here too would multiply every retry by this count.
     */
    val maxRetries: Int = 2,
    val logLevel: LogLevel = LogLevel.NONE,
    /**
     * Follow HTTP redirects. Probes keep this off so a 302 to `/login` is seen
     * as "this is the web UI, not the gateway" instead of being followed into a
     * 200 HTML page (the pre-CIO OkHttp probe clients had `followRedirects(false)`).
     */
    val followRedirects: Boolean = true,
    /**
     * Profile every request of this client is scoped to.
     *
     * Part of the client configuration on purpose: the parameter is appended by the
     * client, so no call site can forget it. `null` leaves the gateway on its own
     * profile (the state before the app has learned one).
     */
    val profile: String? = null,
) {
    companion object {
        val Default = HermesHttpConfig()

        /** Probe / ticket-minting client: short timeouts, like OkHttpProvider.probe. */
        val Probe =
            HermesHttpConfig(
                connectTimeoutMillis = 5_000,
                requestTimeoutMillis = 5_000,
                socketTimeoutMillis = 5_000,
                followRedirects = false,
            )

        /** Streaming client (WebSocket, long poll): no request timeout. */
        fun streaming() =
            Default.copy(
                requestTimeoutMillis = Long.MAX_VALUE,
                socketTimeoutMillis = Long.MAX_VALUE,
            )
    }
}

/**
 * Builds a gateway client on the platform's default Ktor engine.
 *
 * Not yet used by :app — `HermesApiService` and `OkHttpProvider` still own the
 * Android transport, and its tests pin Retrofit's types. This is the floor the
 * console target and future platforms consume.
 */

fun createHermesHttpClient(config: HermesHttpConfig = HermesHttpConfig.Default): HttpClient =
    HttpClient { installHermesPlugins(config) }.withNetworkLog()

/** Variant for tests ([io.ktor.client.engine.mock.MockEngine]) and for engines supplied by DI. */
fun createHermesHttpClient(
    engine: HttpClientEngine,
    config: HermesHttpConfig = HermesHttpConfig.Default,
): HttpClient = HttpClient(engine) { installHermesPlugins(config) }.withNetworkLog()

/**
 * Records every request this client makes into [NetworkLog], including the ones
 * that never produce a response.
 *
 * Interception rather than per-call instrumentation on purpose: a diagnostic
 * that only sees the calls someone remembered to wrap is exactly as blind as
 * the log it replaces. The URL is stored without its query string, because
 * gateway URLs can carry tickets and tokens.
 */
internal fun HttpClient.withNetworkLog(): HttpClient =
    apply {
        plugin(HttpSend).intercept { request ->
            val requestId = newRequestId()
            request.headers[REQUEST_ID_HEADER] = requestId
            val mark = NetworkLog.start()
            val url = request.headers[PluginApi.ROUTE_TEMPLATE_HEADER] ?: request.url.toString()
            val method = request.method.value
            try {
                val call = execute(request)
                NetworkLog.record(method, url, "HTTP ${call.response.status.value}", mark, requestId)
                call
            } catch (t: Throwable) {
                NetworkLog.record(method, url, t::class.simpleName ?: "failure", mark, requestId, t)
                throw t
            }
        }
    }

/**
 * Correlates a client request with the host's access log: the client mints it,
 * the host records and echoes it. One short string per request buys the ability
 * to join the two sides with a single grep.
 */
const val REQUEST_ID_HEADER: String = "X-Pylon-Request-Id"

/** `px-<random hex>-<millis>`: unique enough to grep, short enough to read out loud. */
private fun newRequestId(): String = "px-" + Random.nextLong().toULong().toString(16) + "-" + nowMillis()

/**
 * Installs the shared plugin set.
 *
 * Two deliberate omissions/orderings:
 * - `HttpRequestRetry` is installed *before* `HttpTimeout`, so retries can cover
 *   timeouts (Ktor documents that order requirement).
 * - `HttpCookies` is NOT installed. On Android the OkHttp engine owns cookies
 *   through OkHttpProvider's `PersistentCookieJar`, and Ktor's store would be a
 *   second, diverging jar.
 */
fun HttpClientConfig<*>.installHermesPlugins(config: HermesHttpConfig) {
    // Callers inspect status codes themselves (the Retrofit side returns
    // Response<T> and never throws), so a 4xx/5xx is a value, not an exception.
    expectSuccess = false

    followRedirects = config.followRedirects

    // Appended here, on the request that actually goes out.
    //
    // `DefaultRequest` is not enough: the app builds absolute URLs, and a default-request
    // URL is only merged into *relative* request paths — the parameter silently vanished
    // (proved by ProfileScopeTest). An onRequest hook edits the real URL.
    config.profile?.takeIf { it.isNotBlank() }?.let { profile ->
        install(
            createClientPlugin("ProfileScope") {
                onRequest { request, _ -> request.url.parameters.append("profile", profile) }
            },
        )
    }

    install(HttpRequestRetry) {
        retryOnException(maxRetries = config.maxRetries)
        exponentialDelay()
    }

    install(HttpTimeout) {
        connectTimeoutMillis = config.connectTimeoutMillis
        requestTimeoutMillis = config.requestTimeoutMillis
        socketTimeoutMillis = config.socketTimeoutMillis
    }

    install(ContentNegotiation) {
        // Byte-identical serialization with the Retrofit converter.
        json(HermesJson.instance)
    }

    install(Logging) {
        level = config.logLevel
        // Never log credentials, even at LogLevel.ALL.
        sanitizeHeader { header ->
            header.equals(HttpHeaders.Authorization, ignoreCase = true) ||
                header.equals(HttpHeaders.Cookie, ignoreCase = true) ||
                header.equals(HttpHeaders.SetCookie, ignoreCase = true)
        }
    }
}
