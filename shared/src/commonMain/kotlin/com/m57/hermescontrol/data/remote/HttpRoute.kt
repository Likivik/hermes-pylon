package com.m57.hermescontrol.data.remote

import io.ktor.client.request.forms.MultiPartFormDataContent
import kotlinx.serialization.KSerializer
import kotlinx.serialization.encodeToString

/** Wire verb for a typed HTTP route. */
internal enum class HttpVerb { GET, POST, PUT, PATCH, DELETE }

/** How [HttpExecutor] turns a successful response body into the route's result. */
internal enum class HttpResultKind { JSON, BYTES }

/** A typed request body attached to an [HttpRoute]. */
internal sealed interface HttpBody {
    /** JSON body encoded with the supplied serializer, matching the gateway's snake_case codec. */
    class Json<B>(
        private val serializer: KSerializer<B>,
        private val value: B,
    ) : HttpBody {
        fun encode(): String = HermesJson.instance.encodeToString(serializer, value)
    }

    /** Multipart form body, already assembled by the route's request builder. */
    class Multipart(
        val content: MultiPartFormDataContent,
    ) : HttpBody
}

/**
 * One gateway HTTP endpoint, declared once: its verb, path template, typed request builder and
 * typed result serializer.
 *
 * The [pathTemplate] is the gateway-facing shape with `{param}` placeholders and a leading slash,
 * matching the checked-in fixture envelopes. [path] resolves a typed request to the relative wire
 * path (plus encoded query) that [HttpExecutor] joins onto the server base URL. [resultSerializer]
 * is null for endpoints whose response body is intentionally discarded (`Unit`) or returned as raw
 * bytes ([HttpResultKind.BYTES]).
 */
internal class HttpRoute<P, R>(
    val verb: HttpVerb,
    val pathTemplate: String,
    private val pathBuilder: (P) -> String,
    val resultSerializer: KSerializer<R>? = null,
    val resultKind: HttpResultKind = HttpResultKind.JSON,
    private val bodyBuilder: ((P) -> HttpBody)? = null,
) {
    fun path(request: P): String = pathBuilder(request)

    fun body(request: P): HttpBody? = bodyBuilder?.invoke(request)
}
