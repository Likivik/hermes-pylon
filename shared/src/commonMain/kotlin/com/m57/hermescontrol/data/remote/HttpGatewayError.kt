package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.edge.GatewayError
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Which caller is interpreting an HTTP 401: a call made with the session credential, or the
 * password-login route made before any session exists.
 *
 * The status alone cannot tell the two apart, so the caller supplies the context (decision 11).
 */
enum class HttpAuthContext {
    /** A call made with the session's credential: 401 means the session is gone. */
    Authenticated,

    /** The password-login route: 401 means the password was wrong. */
    Login,
}

/** The 401 fork. The same status means different things to the two callers. */
enum class HttpAuthFailure {
    /** The session credential was rejected: refresh it once, then sign out. */
    SessionExpired,

    /** The password-login route rejected the password: surface wrong credentials, never sign out. */
    WrongPassword,
}

/**
 * Parse an HTTP failure into the shared [GatewayError] taxonomy.
 *
 * FastAPI's `{"detail": str | {...}}` becomes [GatewayError.Refused]: a string detail is kept
 * verbatim, an object/array detail is kept as its JSON text (so callers matching refusal codes in
 * the detail still see them), and an empty/non-JSON body falls back to a status-code message.
 * 429 and 5xx are marked [GatewayError.Refused.retryable], matching `safeApiCall`'s retry rule.
 */
fun httpGatewayError(
    code: Int,
    errorBody: String?,
): GatewayError.Refused {
    val detail = parseDetail(errorBody)
    return GatewayError.Refused(
        code = code,
        message = detail ?: defaultHttpMessage(code),
        detail = detail,
        retryable = code == 429 || code in 500..599,
    )
}

/** The 401 fork for a refusal; null when the status is not 401. */
fun GatewayError.Refused.authFailure(context: HttpAuthContext): HttpAuthFailure? {
    if (code != 401) return null
    return when (context) {
        HttpAuthContext.Authenticated -> HttpAuthFailure.SessionExpired
        HttpAuthContext.Login -> HttpAuthFailure.WrongPassword
    }
}

/** The 401 fork for a response, classified by the caller's context. */
fun GatewayResponse<*>.authFailure(context: HttpAuthContext): HttpAuthFailure? =
    (error as? GatewayError.Refused)?.authFailure(context)

/**
 * Map a thrown transport or decoding failure onto the shared taxonomy.
 *
 * Call it only for the exceptions that leave the HTTP layer: a socket/timeout failure is
 * [GatewayError.Unavailable], a body/schema decode failure is [GatewayError.Malformed].
 */
fun Throwable.toGatewayError(): GatewayError =
    when (this) {
        is SerializationException -> GatewayError.Malformed(message ?: this::class.simpleName.orEmpty())
        is IOException -> GatewayError.Unavailable(message ?: "Unknown connection error")
        else -> GatewayError.Unavailable(message ?: this::class.simpleName ?: "transport failure")
    }

/**
 * Translate the shared taxonomy into the UI-facing [NetworkError] compatibility type.
 *
 * The 401 fork lives here: in [HttpAuthContext.Authenticated] a 401 is [NetworkError.AuthExpired]
 * (the sign-out/refresh path); in [HttpAuthContext.Login] it stays a typed [NetworkError.Http]
 * with [NetworkError.Http.authFailure] = [HttpAuthFailure.WrongPassword].
 */
fun GatewayError.toNetworkError(
    context: HttpAuthContext,
    cause: Throwable? = null,
): NetworkError =
    when (this) {
        is GatewayError.Refused -> {
            val authFailure = authFailure(context)
            if (authFailure == HttpAuthFailure.SessionExpired) {
                NetworkError.AuthExpired()
            } else {
                NetworkError.Http(code, message, authFailure)
            }
        }

        is GatewayError.Unavailable ->
            NetworkError.Connection(
                "Network connection failure: $reason",
                cause as? IOException ?: IOException(reason),
            )

        is GatewayError.Malformed ->
            NetworkError.Unknown(
                "An unexpected error occurred: $text",
                cause ?: SerializationException(text),
            )
    }

private fun parseDetail(errorBody: String?): String? {
    if (errorBody.isNullOrBlank()) return null
    return try {
        val detail = HermesJson.instance.parseToJsonElement(errorBody).jsonObject["detail"] ?: return null
        when (detail) {
            JsonNull -> null
            is JsonPrimitive -> detail.content
            else -> detail.toString()
        }
    } catch (_: Exception) {
        null
    }
}

private fun defaultHttpMessage(code: Int): String =
    when (code) {
        400 -> "Bad Request (HTTP 400): The server could not understand the request."
        401 -> "Unauthorized (HTTP 401): Authentication is required."
        403 -> "Forbidden (HTTP 403): You do not have permission to access this resource."
        404 -> "Not Found (HTTP 404): The requested resource could not be found."
        405 -> "Method Not Allowed (HTTP 405)."
        408 -> "Request Timeout (HTTP 408): The server timed out waiting for the request."
        409 -> "Conflict (HTTP 409): The request conflicts with current server state."
        429 -> "Too Many Requests (HTTP 429): Rate limit exceeded."
        in 500..599 -> "Server Error (HTTP $code): The server encountered an error."
        else -> "HTTP Error $code: Unexpected server response."
    }
