package com.m57.hermescontrol.data.ws

import com.m57.hermescontrol.data.edge.EdgeTransport
import com.m57.hermescontrol.data.edge.GatewayEdge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProjectTreeClientTest {
    private class FakeTransport : EdgeTransport {
        data class Call(val method: String, val params: Map<String, Any>)

        val calls = mutableListOf<Call>()
        var response: Any? = null

        override fun edgeSend(
            method: String,
            params: Map<String, Any>,
            onSent: ((String) -> Unit)?,
        ): String = error("unused")

        override fun edgeRequest(
            method: String,
            params: Map<String, Any>,
            timeoutMs: Long,
        ): CompletableDeferred<Any?> {
            calls += Call(method, params)
            return CompletableDeferred(response)
        }

        override fun edgeRequestForConnection(
            binding: ConnectionBinding,
            method: String,
            params: Map<String, Any>,
            timeoutMs: Long,
        ): CompletableDeferred<Any?> = error("unused")

        override fun edgeRespondToServerRequest(
            binding: ServerRequestBinding,
            result: JsonElement,
        ): Boolean = error("unused")

        override fun edgeConnectionBinding(expectedProfileId: String): ConnectionBinding? = error("unused")
    }

    @Test
    fun `fetchTree sends per project limit and decodes the tree`() =
        runTest {
            val transport = FakeTransport()
            transport.response =
                mapOf(
                    "projects" to emptyList<Any>(),
                    "active_id" to "p-1",
                    "scoped_session_ids" to listOf("s-1"),
                )
            val client = ProjectTreeClient(GatewayEdge(transport))

            val tree = client.fetchTree(perProjectLimit = 40)

            assertEquals(
                listOf(
                    FakeTransport.Call(
                        WsMethods.PROJECTS_TREE,
                        mapOf("per_project_limit" to Json.parseToJsonElement("40")),
                    ),
                ),
                transport.calls,
            )
            assertEquals("p-1", tree.activeId)
            assertEquals(listOf("s-1"), tree.scopedSessionIds)
        }

    @Test
    fun `fetchTree uses the default page size`() =
        runTest {
            val transport = FakeTransport()
            transport.response = mapOf("projects" to emptyList<Any>())
            val client = ProjectTreeClient(GatewayEdge(transport))

            client.fetchTree()

            val emitted = transport.calls.single().params["per_project_limit"] as JsonElement
            assertEquals(ProjectTreeClient.DEFAULT_PAGE_SIZE.toString(), emitted.toString())
        }

    @Test
    fun `fetchProjectPage omits cursor on the first page`() =
        runTest {
            val transport = FakeTransport()
            transport.response = mapOf("project" to mapOf("id" to "p-1", "label" to "Hermes"))
            val client = ProjectTreeClient(GatewayEdge(transport))

            val project = client.fetchProjectPage(projectId = "p-1", limit = 10)

            assertEquals(
                listOf(
                    FakeTransport.Call(
                        WsMethods.PROJECTS_PROJECT_SESSIONS,
                        mapOf(
                            "project_id" to Json.parseToJsonElement("\"p-1\""),
                            "limit" to Json.parseToJsonElement("10"),
                        ),
                    ),
                ),
                transport.calls,
            )
            assertNotNull(project)
            assertEquals("p-1", project.id)
        }

    @Test
    fun `fetchProjectPage sends an opaque cursor and returns null for an absent project`() =
        runTest {
            val transport = FakeTransport()
            transport.response = mapOf("project" to null)
            val client = ProjectTreeClient(GatewayEdge(transport))

            val project = client.fetchProjectPage(projectId = "p-1", cursor = "cursor-opaque")

            assertNull(project)
            val call = transport.calls.single()
            assertEquals(WsMethods.PROJECTS_PROJECT_SESSIONS, call.method)
            assertEquals("\"p-1\"", call.params["project_id"].toString())
            assertEquals("\"cursor-opaque\"", call.params["cursor"].toString())
            assertEquals(ProjectTreeClient.DEFAULT_PAGE_SIZE.toString(), call.params["limit"].toString())
            assertTrue(call.params.keys.containsAll(listOf("project_id", "limit", "cursor")))
        }
}
