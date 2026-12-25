package com.m57.hermescontrol.data.ws.rpc

import com.m57.hermescontrol.concurrent.atomicInteger
import com.m57.hermescontrol.concurrent.concurrentMutableMap
import com.m57.hermescontrol.concurrent.removeIfValue
import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.data.ws.JsonRpcError
import com.m57.hermescontrol.data.ws.JsonRpcRequest
import com.m57.hermescontrol.data.ws.toJsonElement
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString

/**
 * Internal request/response mechanics shared by every response-expecting WS call.
 *
 * The engine owns frame ids, pending-call registration, timeout/cancellation,
 * close-time rejection, exactly-once completion, and frame encoding. It does not
 * decide whether a frame may queue, whether it is bound to a live socket, or
 * whether replay admission applies; those policies stay at the client facade.
 */
internal class WsRpcEngine(
    private val scope: CoroutineScope,
    private val exceptionFactory: (String) -> Throwable,
) {
    data class Resolution(
        val method: String,
        val metadata: Any?,
    )

    private class PendingCall(
        val method: String,
        val deferred: CompletableDeferred<Any?>,
        val metadata: Any?,
        var timeoutJob: Job? = null,
    )

    private val lock = SynchronizedObject()
    private val requestId = atomicInteger(0)
    private val pendingCalls: MutableMap<String, PendingCall> = concurrentMutableMap()

    fun nextId(): String = requestId.incrementAndGet().toString()

    fun resetRequestCounter() {
        requestId.set(0)
    }

    fun encodeRequest(
        id: String,
        method: String,
        params: Map<String, Any>,
    ): String =
        HermesJson.instance.encodeToString(
            JsonRpcRequest(
                id = id,
                method = method,
                params = params.mapValues { it.value.toJsonElement() },
            ),
        )

    /**
     * Register an awaited request, send its frame through [send], and arm its
     * timeout only if the call is still pending after [send] returns.
     */
    fun request(
        method: String,
        params: Map<String, Any>,
        timeoutMs: Long,
        metadata: Any? = null,
        send: (id: String, frame: String) -> Boolean,
        notSentMessage: String = "request was not sent",
    ): CompletableDeferred<Any?> {
        val id = nextId()
        val frame = encodeRequest(id, method, params)
        val deferred = CompletableDeferred<Any?>()
        val pending = PendingCall(method, deferred, metadata)
        synchronized(lock) { pendingCalls[id] = pending }

        val sent = send(id, frame)
        if (!sent) {
            val removed = synchronized(lock) { pendingCalls.removeIfValue(id, pending) }
            if (removed) deferred.completeExceptionally(exceptionFactory(notSentMessage))
            return deferred
        }

        synchronized(lock) {
            if (pendingCalls[id] === pending) {
                pending.timeoutJob =
                    scope.launch {
                        delay(timeoutMs)
                        resolve(id, null, JsonRpcError(-1, "Request timed out: $method"))
                    }
            }
        }
        return deferred
    }

    fun hasPendingCall(id: String): Boolean = synchronized(lock) { pendingCalls.containsKey(id) }

    fun hasPendingCalls(): Boolean = synchronized(lock) { pendingCalls.isNotEmpty() }

    fun pendingCallIds(): Set<String> = synchronized(lock) { pendingCalls.keys.toSet() }

    fun pendingTimeoutJobs(): List<Job> = synchronized(lock) { pendingCalls.values.mapNotNull { it.timeoutJob } }

    /** Complete (or fail) one pending call and return its policy metadata. */
    fun resolve(
        id: String,
        result: Any?,
        error: JsonRpcError?,
    ): Resolution? {
        val call = synchronized(lock) { pendingCalls.remove(id) } ?: return null
        call.timeoutJob?.cancel()
        if (error != null) {
            call.deferred.completeExceptionally(exceptionFactory(error.message))
        } else {
            call.deferred.complete(result)
        }
        return Resolution(call.method, call.metadata)
    }

    /** Remove a request abandoned by its owning coroutine and cancel its timeout. */
    fun cancel(deferred: CompletableDeferred<Any?>): Boolean {
        val call =
            synchronized(lock) {
                val entry =
                    pendingCalls.entries.firstOrNull { it.value.deferred === deferred }
                        ?: return@synchronized null
                val call = entry.value
                if (pendingCalls.removeIfValue(entry.key, call)) call else null
            } ?: return false
        call.timeoutJob?.cancel()
        deferred.cancel()
        return true
    }

    /** Fail and clear every in-flight call (disconnect/reconnect boundary). */
    fun rejectAll(
        error: Throwable,
        onRejected: (id: String, method: String) -> Unit = { _, _ -> },
    ) {
        val snapshot =
            synchronized(lock) {
                if (pendingCalls.isEmpty()) return
                pendingCalls.toList().also { pendingCalls.clear() }
            }
        for ((id, call) in snapshot) {
            onRejected(id, call.method)
            call.timeoutJob?.cancel()
            call.deferred.completeExceptionally(error)
        }
    }

    /** Teardown hook: cancel timers and detach pending calls without completing them. */
    fun cancelPendingForTest() {
        val snapshot =
            synchronized(lock) {
                if (pendingCalls.isEmpty()) return
                pendingCalls.values.toList().also { pendingCalls.clear() }
            }
        snapshot.forEach { it.timeoutJob?.cancel() }
    }
}
