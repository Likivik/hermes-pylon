package com.m57.hermescontrol.data.edge

import com.m57.hermescontrol.data.ws.ConnectionBinding
import com.m57.hermescontrol.data.ws.ServerRequestBinding
import com.m57.hermescontrol.data.ws.rpc.RpcEndpoint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonElement

/**
 * The four ways this app has always talked to the gateway, named once as a transport seam:
 *
 * - [edgeSend] — fire-and-forget, queued and retried across reconnects (never for answers).
 * - [edgeRequest] — awaited request.
 * - [edgeRequestForConnection] — awaited request bound to one live socket; fails closed when the
 *   socket, profile or connection generation changes.
 * - [edgeRespondToServerRequest] — answer a gateway-initiated request frame.
 *
 * Implementations exist for the real socket (`HermesWsClient`) and for tests (`FakeChatTransport`).
 */
interface EdgeTransport {
    fun edgeSend(
        method: String,
        params: Map<String, Any>,
        onSent: ((String) -> Unit)? = null,
    ): String

    fun edgeRequest(
        method: String,
        params: Map<String, Any>,
        timeoutMs: Long,
    ): CompletableDeferred<Any?>

    fun edgeRequestForConnection(
        binding: ConnectionBinding,
        method: String,
        params: Map<String, Any>,
        timeoutMs: Long,
    ): CompletableDeferred<Any?>

    fun edgeRespondToServerRequest(
        binding: ServerRequestBinding,
        result: JsonElement,
    ): Boolean

    fun edgeConnectionBinding(expectedProfileId: String): ConnectionBinding?
}

/**
 * The one door typed verbs go through. Each method takes an [RpcEndpoint] and its typed params,
 * so a call site never builds a raw params map or a bare method string.
 */
class GatewayEdge(
    private val transport: EdgeTransport,
) {
    fun <P, R> fireAndForget(
        endpoint: RpcEndpoint<P, R>,
        params: P,
        onSent: ((String) -> Unit)? = null,
    ): String = transport.edgeSend(endpoint.method, endpoint.encodeParams(params), onSent)

    fun <P, R> request(
        endpoint: RpcEndpoint<P, R>,
        params: P,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): CompletableDeferred<Any?> = transport.edgeRequest(endpoint.method, endpoint.encodeParams(params), timeoutMs)

    fun <P, R> bound(
        endpoint: RpcEndpoint<P, R>,
        connection: ConnectionBinding,
        params: P,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): CompletableDeferred<Any?> =
        transport.edgeRequestForConnection(connection, endpoint.method, endpoint.encodeParams(params), timeoutMs)

    fun answer(
        binding: ServerRequestBinding,
        result: JsonElement,
    ): Boolean = transport.edgeRespondToServerRequest(binding, result)

    fun connectionBinding(expectedProfileId: String): ConnectionBinding? =
        transport.edgeConnectionBinding(expectedProfileId)

    companion object {
        const val DEFAULT_TIMEOUT_MS: Long = 120_000L
    }
}
