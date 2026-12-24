package com.m57.hermescontrol.data.ws

import com.m57.hermescontrol.data.ws.rpc.CorrectionAck
import com.m57.hermescontrol.data.ws.rpc.CorrectionParams
import com.m57.hermescontrol.data.ws.rpc.WsContracts
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class HermesWsClientTypedCallTest {
    @Test
    fun `typed endpoint adapter decodes a json-rpc result through the request engine`() =
        runTest {
            HermesWsClient.cancelBackgroundWorkForTest()
            HermesWsClient.resetForTest()
            HermesWsClient.resetRequestCounterForTest(rejectInflight = true)
            val socket = RecordingWsSocket()
            val listener = HermesWsClient.installConnection(socket, "typed-call-test")

            try {
                val call =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        HermesWsClient.callEndpoint(
                            endpoint = WsContracts.sessionRedirect,
                            params = CorrectionParams("session-1", "hello", 1),
                            timeoutMs = 60_000,
                        )
                    }
                val frame = Json.parseToJsonElement(socket.sent.single()).jsonObject
                val id = frame["id"]!!.jsonPrimitive.content

                val response =
                    """{"jsonrpc":"2.0","id":"$id","result":""" +
                        """{"status":"redirected","text":"hello","execution_generation":1}}"""
                listener.onText(socket, response)

                assertEquals(
                    CorrectionAck(status = "redirected", text = "hello", executionGeneration = 1),
                    call.await(),
                )
            } finally {
                HermesWsClient.cancelBackgroundWorkForTest()
                HermesWsClient.resetForTest()
            }
        }
}
