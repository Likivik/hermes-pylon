package com.m57.hermescontrol.data.ws

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The rail outage regression: a real JSON-RPC frame carries integer counts as JSON integers;
 * the client's result bridge turns every number into a Double before the decoder sees it, so
 * the tree decode must normalize integral values back to integers instead of failing with
 * "Failed to parse literal '2.0' as an int value".
 */
class ProjectTreeWireNumberTest {
    @Test
    fun `projects tree survives a real json-rpc frame with integer counts`() =
        runTest {
            HermesWsClient.cancelBackgroundWorkForTest()
            HermesWsClient.resetForTest()
            HermesWsClient.resetRequestCounterForTest(rejectInflight = true)
            val socket = RecordingWsSocket()
            val listener = HermesWsClient.installConnection(socket, "tree-number-test")

            try {
                val call =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        ProjectTreeClient(HermesWsClient.edge).fetchTree(perProjectLimit = 25)
                    }
                val frame = Json.parseToJsonElement(socket.sent.single()).jsonObject
                val id = frame["id"]!!.jsonPrimitive.content

                val response =
                    """{"jsonrpc":"2.0","id":"$id","result":{"projects":[{"id":"p-1","label":"Hermes","sessionCount":2,"lastActive":1.0,"totalTokens":700,"totalCostUsd":0.0,"previewSessions":[{"id":"s-1","message_count":12,"pinned":true,"first_branch_message":"seed"}],"sessionIds":["s-1"]}],"active_id":"p-1","scoped_session_ids":["s-1"]}}"""
                listener.onText(socket, response)

                val tree = call.await()
                val project = tree.projects.single()
                assertEquals(2, project.sessionCount)
                assertEquals(700, project.totalTokens)
                val session = project.previewSessions.single()
                assertEquals(12, session.messageCount)
                assertEquals("seed", session.firstBranchMessage)
            } finally {
                HermesWsClient.cancelBackgroundWorkForTest()
                HermesWsClient.resetForTest()
            }
        }
}
