package com.m57.hermescontrol.data.edge

import com.m57.hermescontrol.data.ws.rpc.RpcErrorPolicy
import com.m57.hermescontrol.data.ws.rpc.RpcPolicyAction

/**
 * What went wrong at the gateway edge, as a value — for both transports (WS-RPC and HTTP).
 *
 * Refusals are decisions the caller can act on (`code`, `retryable`); transport and decoding
 * failures are not. Callers never catch protocol exceptions to tell them apart.
 */
sealed class GatewayError {
    /** The gateway answered and said no. [code] is the JSON-RPC error code or the HTTP status. */
    data class Refused(
        val code: Int,
        val message: String,
        val detail: String? = null,
        val retryable: Boolean = false,
    ) : GatewayError()

    /** The call never got an answer: socket closed, timeout, no connection. */
    data class Unavailable(val reason: String) : GatewayError()

    /** An answer arrived but could not be decoded as the endpoint's result type. */
    data class Malformed(val text: String) : GatewayError()
}

/** Outcome of one gateway call. `: Unit` failures are returned, never thrown. */
sealed interface GatewayResult<out R> {
    data class Success<R>(val value: R) : GatewayResult<R>

    data class Failure(val error: GatewayError) : GatewayResult<Nothing>
}

/** What the UI (or a retry loop) should do about a refusal. */
enum class GatewayAction {
    /** Resend the parked text as a plain `prompt.submit` (correction verbs only). */
    FallbackPrompt,

    /** Safe to offer a "retry" affordance: the verb is idempotent or already receipt-gated. */
    RetryIdempotent,

    /** Show the refusal to the user. */
    Surface,
}

/**
 * One policy table for both transports. WS refusal codes come from JSON-RPC; HTTP refusals arrive
 * as HTTP status codes in [GatewayError.Refused.code]. The underlying WS table lives in
 * [RpcErrorPolicy] so today's correction rules and tests are the single source.
 */
object GatewayPolicy {
    fun actionFor(
        method: String,
        code: Int?,
    ): GatewayAction =
        when (RpcErrorPolicy.actionFor(method, code)) {
            RpcPolicyAction.FallbackPrompt -> GatewayAction.FallbackPrompt
            RpcPolicyAction.Surface -> GatewayAction.Surface
        }

    fun actionFor(
        method: String,
        error: GatewayError,
    ): GatewayAction =
        when (error) {
            is GatewayError.Refused ->
                if (error.retryable) GatewayAction.RetryIdempotent else actionFor(method, error.code)
            is GatewayError.Unavailable, is GatewayError.Malformed -> GatewayAction.Surface
        }
}
