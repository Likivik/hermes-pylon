package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.edge.GatewayError
import com.m57.hermescontrol.data.local.AuthSessionState
import com.m57.hermescontrol.util.FailureReport
import com.m57.hermescontrol.util.LogSeverity
import com.m57.hermescontrol.util.reportUnexpectedFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlin.random.Random

/**
 * Outcome of one gateway call, as consumed by view models.
 *
 * Moved here from `:app` and made multiplatform: the only platform-dependent
 * part is [isRetryable]'s exception taxonomy, which is an `expect`/`actual`.
 */
sealed interface NetworkResult<out T> {
    data class Success<out T>(
        val data: T,
    ) : NetworkResult<T>

    data class Failure(
        val error: NetworkError,
        /** Non-null for technical failures that were reported; null for expected refusals. */
        val report: FailureReport? = null,
    ) : NetworkResult<Nothing>
}

sealed interface NetworkError {
    val message: String

    data class Http(
        val code: Int,
        override val message: String,
        /** Set for the login path's 401 ([HttpAuthFailure.WrongPassword]); authenticated 401s are [AuthExpired]. */
        val authFailure: HttpAuthFailure? = null,
    ) : NetworkError

    data class Connection(
        override val message: String,
        val cause: IOException,
    ) : NetworkError

    data class AuthExpired(
        override val message: String = "Authentication token has expired. Please log in again.",
    ) : NetworkError

    data class Unknown(
        override val message: String,
        val cause: Throwable,
    ) : NetworkError
}

fun mapHttpError(
    code: Int,
    errorBody: String? = null,
    context: HttpAuthContext = HttpAuthContext.Authenticated,
): NetworkError = httpGatewayError(code, errorBody).toNetworkError(context)

/**
 * Contract: consulted **only** from the `IOException` branch of [safeApiCall]. HTTP status
 * codes never reach it — 4xx returns a typed failure, 5xx/429 have their own retry rule.
 * `true` means another attempt is worthwhile; `false` means the failure is structural
 * (DNS, TLS) and retrying cannot help.
 */
expect fun isRetryable(e: IOException): Boolean

fun jitteredBackoff(baseMs: Long): Long {
    val jitter = (baseMs * 0.25 * (Random.nextDouble() * 2 - 1)).toLong()
    return baseMs + jitter
}

/**
 * The outcome of an attempt, after policy.
 *
 * `GatewayResponse` says what the server answered; this says what should happen next: success, a typed failure,
 * whether another attempt is worth making, and whether the session is gone. Keeping the two apart is what lets
 * retry and auth-expiry be tested without a network — do not collapse them into one type.
 */
suspend inline fun <reified T> safeApiCall(
    operation: String,
    retries: Int = 2,
    reportAuthExpiry: Boolean = true,
    crossinline call: suspend () -> GatewayResponse<T>,
): NetworkResult<T> {
    var lastException: IOException? = null
    // One renewal per call, not one per attempt: each renewal rotates the credential, so a loop
    // that renews on every 401 could rotate it repeatedly while the gateway keeps refusing.
    var renewed = false
    // The extra slot is reachable only by a renewal: a 401 can arrive on the last budgeted
    // attempt (or with retries = 0), and that credential still deserves its one renewal try.
    for (attempt in 0..retries + 1) {
        try {
            val response = call()
            if (response.isSuccessful) {
                val body = response.body()
                return if (body != null) {
                    NetworkResult.Success(body)
                } else {
                    @Suppress("UNCHECKED_CAST")
                    NetworkResult.Success(null as T)
                }
            } else {
                // Derive the typed refusal from status + body: mocks and adapters both expose the
                // status, and reading the body here keeps older response fakes working.
                val errorBody =
                    try {
                        response.errorBody()
                    } catch (_: Exception) {
                        null
                    }
                val refused = httpGatewayError(response.code, errorBody)
                if (refused.retryable && attempt < retries) {
                    val backoff = jitteredBackoff(500L * (1 shl attempt))
                    delay(backoff)
                    continue
                }
                val error = refused.toNetworkError(HttpAuthContext.Authenticated)
                if (reportAuthExpiry && error is NetworkError.AuthExpired) {
                    // A renewable credential gets one more attempt before the session is
                    // declared over. Without this, a rotated or expired bearer token signs the
                    // user out even though a refresh would have recovered it. The renewal is
                    // granted even when the ordinary retry budget is already spent.
                    if (!renewed && AuthRenewal.renew?.invoke() == true) {
                        renewed = true
                        continue
                    }
                    AuthSessionState.requireSignIn()
                }
                // Expected refusals (4xx other than 429) stay quiet. Only terminal 429/5xx are
                // technical failures: one WARN with operation and numeric status, never the body.
                val report =
                    if (refused.code == 429 || refused.code >= 500) {
                        reportUnexpectedFailure(
                            component = "net",
                            operation = operation,
                            severity = LogSeverity.WARN,
                            attributes = mapOf("status" to refused.code.toString()),
                        )
                    } else {
                        null
                    }
                return NetworkResult.Failure(error, report)
            }
        } catch (e: CancellationException) {
            // Cancellation is control flow, not a failure: never report it.
            throw e
        } catch (e: IOException) {
            lastException = e
            if (attempt >= retries || !isRetryable(e)) {
                val unavailable =
                    e.toGatewayError() as? GatewayError.Unavailable ?: GatewayError.Unavailable(
                        "Unknown connection error",
                    )
                val report =
                    reportUnexpectedFailure(
                        component = "net",
                        operation = operation,
                        error = e,
                        severity = LogSeverity.WARN,
                    )
                return NetworkResult.Failure(
                    unavailable.toNetworkError(HttpAuthContext.Authenticated, e),
                    report,
                )
            }
            val backoff = jitteredBackoff(500L * (1 shl attempt))
            delay(backoff)
        } catch (e: SerializationException) {
            val malformed = e.toGatewayError() as? GatewayError.Malformed ?: GatewayError.Malformed(e.message.orEmpty())
            val report =
                reportUnexpectedFailure(
                    component = "net",
                    operation = operation,
                    error = e,
                    severity = LogSeverity.ERROR,
                )
            return NetworkResult.Failure(
                malformed.toNetworkError(HttpAuthContext.Authenticated, e),
                report,
            )
        } catch (e: Exception) {
            val report =
                reportUnexpectedFailure(
                    component = "net",
                    operation = operation,
                    error = e,
                    severity = LogSeverity.ERROR,
                )
            return NetworkResult.Failure(
                NetworkError.Unknown(
                    "An unexpected error occurred: ${e.message}",
                    e,
                ),
                report,
            )
        }
    }
    val lastError = lastException ?: IOException("Unknown connection error")
    val report =
        reportUnexpectedFailure(
            component = "net",
            operation = operation,
            error = lastError,
            severity = LogSeverity.WARN,
        )
    return NetworkResult.Failure(
        NetworkError.Connection(
            "Network connection failure after $retries attempts: ${lastException?.message}",
            lastError,
        ),
        report,
    )
}
