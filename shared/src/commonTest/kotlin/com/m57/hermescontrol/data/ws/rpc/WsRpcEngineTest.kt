package com.m57.hermescontrol.data.ws.rpc

import com.m57.hermescontrol.data.ws.JsonRpcError
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WsRpcEngineTest {
    private fun engine(scope: kotlinx.coroutines.CoroutineScope): WsRpcEngine =
        WsRpcEngine(scope) { failure -> IllegalStateException(failure) }

    @Test
    fun `request registers a pending call before sending and builds a json-rpc frame`() =
        runTest {
            val engine = engine(backgroundScope)
            var sentId = ""
            var sentFrame = ""

            val deferred =
                engine.request(
                    method = "test.method",
                    params = mapOf("key" to "value"),
                    timeoutMs = 60_000,
                    send = { id, frame ->
                        sentId = id
                        sentFrame = frame
                        true
                    },
                )

            assertEquals("1", sentId)
            val frame = Json.parseToJsonElement(sentFrame).jsonObject
            assertEquals("1", frame["id"]?.jsonPrimitive?.content)
            assertEquals("test.method", frame["method"]?.jsonPrimitive?.content)
            assertEquals("value", frame["params"]?.jsonObject?.get("key")?.jsonPrimitive?.content)
            assertTrue(engine.hasPendingCall(sentId))
            assertEquals(setOf(sentId), engine.pendingCallIds())
            assertNotNull(deferred)
        }

    @Test
    fun `resolve completes once and returns the stored metadata`() =
        runTest {
            val engine = engine(backgroundScope)
            val metadata = "admission"
            val deferred =
                engine.request(
                    method = "test.method",
                    params = emptyMap(),
                    timeoutMs = 60_000,
                    metadata = metadata,
                    send = { _, _ -> true },
                )
            val id = engine.pendingCallIds().single()

            val resolved = engine.resolve(id, mapOf("ok" to true), null)

            assertEquals("test.method", resolved?.method)
            assertEquals(metadata, resolved?.metadata)
            assertEquals(mapOf("ok" to true), deferred.await())
            assertTrue(engine.pendingCallIds().isEmpty())
            assertNull(engine.resolve(id, mapOf("late" to true), null))
        }

    @Test
    fun `rpc errors use the injected failure factory and clear the pending call`() =
        runTest {
            val engine = engine(backgroundScope)
            val deferred =
                engine.request(
                    method = "test.method",
                    params = emptyMap(),
                    timeoutMs = 60_000,
                    send = { _, _ -> true },
                )
            val id = engine.pendingCallIds().single()

            val failure =
                runCatching {
                    engine.resolve(id, null, JsonRpcError(code = -32600, message = "bad request"))
                    deferred.await()
                }.exceptionOrNull()

            assertTrue(failure is IllegalStateException)
            assertEquals("bad request", failure?.message)
            assertTrue(engine.pendingCallIds().isEmpty())
        }

    @Test
    fun `a rejected send clears the pending call and fails the deferred`() =
        runTest {
            val engine = engine(backgroundScope)

            val deferred =
                engine.request(
                    method = "test.method",
                    params = emptyMap(),
                    timeoutMs = 60_000,
                    send = { _, _ -> false },
                )

            val failure = runCatching { deferred.await() }.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
            assertEquals("request was not sent", failure?.message)
            assertTrue(engine.pendingCallIds().isEmpty())
        }

    @Test
    fun `timeout fails the pending call and cancels its timer`() =
        runTest {
            val engine = engine(backgroundScope)
            val deferred =
                engine.request(
                    method = "test.method",
                    params = emptyMap(),
                    timeoutMs = 1_000,
                    send = { _, _ -> true },
                )
            val timeoutJob = engine.pendingTimeoutJobs().single()

            advanceTimeBy(1_001)
            runCurrent()

            val failure = runCatching { deferred.await() }.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
            assertEquals("Request timed out: test.method", failure?.message)
            assertTrue(engine.pendingCallIds().isEmpty())
            assertTrue(timeoutJob.isCancelled)
        }

    @Test
    fun `synchronous response during send wins and leaves no timer`() =
        runTest {
            val engine = engine(backgroundScope)

            val deferred =
                engine.request(
                    method = "test.method",
                    params = emptyMap(),
                    timeoutMs = 60_000,
                    send = { id, _ ->
                        engine.resolve(id, mapOf("ok" to true), null)
                        true
                    },
                )

            assertEquals(mapOf("ok" to true), deferred.await())
            assertTrue(engine.pendingCallIds().isEmpty())
            assertTrue(engine.pendingTimeoutJobs().isEmpty())
        }

    @Test
    fun `cancelling an owned request removes it and cancels its timer`() =
        runTest {
            val engine = engine(backgroundScope)
            val deferred =
                engine.request(
                    method = "test.method",
                    params = emptyMap(),
                    timeoutMs = 60_000,
                    send = { _, _ -> true },
                )
            val timeoutJob = engine.pendingTimeoutJobs().single()

            assertTrue(engine.cancel(deferred))
            assertTrue(engine.pendingCallIds().isEmpty())
            assertTrue(timeoutJob.isCancelled)
            assertTrue(deferred.isCancelled)
            assertFalse(engine.cancel(deferred))
        }

    @Test
    fun `reject all completes every pending call and clears the map`() =
        runTest {
            val engine = engine(backgroundScope)
            val first =
                engine.request("first", emptyMap(), 60_000, send = { _, _ -> true })
            val second =
                engine.request("second", emptyMap(), 60_000, send = { _, _ -> true })
            val jobs = engine.pendingTimeoutJobs()

            engine.rejectAll(IllegalStateException("connection lost"))

            assertTrue(engine.pendingCallIds().isEmpty())
            assertTrue(jobs.all { it.isCancelled })
            assertTrue(runCatching { first.await() }.exceptionOrNull() is IllegalStateException)
            assertTrue(runCatching { second.await() }.exceptionOrNull() is IllegalStateException)
        }

    @Test
    fun `engines have isolated counters and pending-call state`() =
        runTest {
            val first = engine(backgroundScope)
            val second = engine(backgroundScope)
            val firstDeferred = first.request("first", emptyMap(), 60_000, send = { _, _ -> true })

            val secondDeferred = second.request("second", emptyMap(), 60_000, send = { _, _ -> true })

            assertEquals(setOf("1"), first.pendingCallIds())
            assertEquals(setOf("1"), second.pendingCallIds())
            second.resolve("1", mapOf("ok" to true), null)

            assertTrue(first.hasPendingCall("1"))
            assertFalse(second.hasPendingCall("1"))
            assertEquals(mapOf("ok" to true), secondDeferred.await())
            assertNotNull(firstDeferred)
        }

    @Test
    fun `reset request counter restarts ids`() =
        runTest {
            val engine = engine(backgroundScope)
            engine.request("first", emptyMap(), 60_000, send = { _, _ -> true })
            engine.resetRequestCounter()
            var id = ""
            engine.request(
                "second",
                emptyMap(),
                60_000,
                send = { nextId, _ ->
                    id = nextId
                    true
                },
            )

            assertEquals("1", id)
        }

    @Test
    fun `pending timeout jobs are readable for cancellation tests`() =
        runTest {
            val engine = engine(backgroundScope)
            engine.request("test.method", emptyMap(), 60_000, send = { _, _ -> true })

            assertEquals(1, engine.pendingTimeoutJobs().size)
            engine.cancelPendingForTest()
            assertTrue(engine.pendingCallIds().isEmpty())
        }
}
