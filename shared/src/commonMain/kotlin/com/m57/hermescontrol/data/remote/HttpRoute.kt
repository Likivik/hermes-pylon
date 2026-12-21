package com.m57.hermescontrol.data.remote

import kotlinx.serialization.KSerializer

/** Wire verb for a typed HTTP route. Body-carrying verbs arrive with the next domain slice. */
internal enum class HttpVerb { GET, DELETE }

/**
 * One gateway HTTP endpoint, declared once: its verb, path template, typed request builder and
 * typed result serializer.
 *
 * The [pathTemplate] is the gateway-facing shape with `{param}` placeholders and a leading slash,
 * matching the checked-in fixture envelopes. [path] resolves a typed request to the relative wire
 * path (plus encoded query) that [HttpExecutor] joins onto the server base URL. [resultSerializer]
 * is null only for endpoints whose response body is intentionally discarded (`Unit`).
 */
internal class HttpRoute<P, R>(
    val verb: HttpVerb,
    val pathTemplate: String,
    private val pathBuilder: (P) -> String,
    val resultSerializer: KSerializer<R>? = null,
) {
    fun path(request: P): String = pathBuilder(request)
}
