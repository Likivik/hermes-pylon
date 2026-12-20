package com.m57.hermescontrol.data.ws

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProjectTreeClientTest {
    private class FakeRpc {
        data class Call(val method: String, val params: Map<String, Any>)

        val calls = mutableListOf<Call>()
        var response: Any? = null

        suspend fun request(
            method: String,
            params: Map<String, Any>,
        ): Any? {
            calls += Call(method, params)
            return response
        }
    }

    @Test
    fun `fetchTree sends per project limit and decodes the tree`() =
        kotlinx.coroutines.test.runTest {
            val rpc = FakeRpc()
            rpc.response =
                mapOf(
                    "projects" to emptyList<Any>(),
                    "active_id" to "p-1",
                    "scoped_session_ids" to listOf("s-1"),
                )
            val client = ProjectTreeClient(rpc::request)

            val tree = client.fetchTree(perProjectLimit = 40)

            assertEquals(listOf(FakeRpc.Call(WsMethods.PROJECTS_TREE, mapOf("per_project_limit" to 40))), rpc.calls)
            assertEquals("p-1", tree.activeId)
            assertEquals(listOf("s-1"), tree.scopedSessionIds)
        }

    @Test
    fun `fetchTree uses the default page size`() =
        kotlinx.coroutines.test.runTest {
            val rpc = FakeRpc()
            rpc.response = mapOf("projects" to emptyList<Any>())
            val client = ProjectTreeClient(rpc::request)

            client.fetchTree()

            assertEquals(ProjectTreeClient.DEFAULT_PAGE_SIZE, rpc.calls.single().params["per_project_limit"])
        }

    @Test
    fun `fetchProjectPage omits cursor on the first page`() =
        kotlinx.coroutines.test.runTest {
            val rpc = FakeRpc()
            rpc.response = mapOf("project" to mapOf("id" to "p-1", "label" to "Hermes"))
            val client = ProjectTreeClient(rpc::request)

            val project = client.fetchProjectPage(projectId = "p-1", limit = 10)

            assertEquals(
                listOf(
                    FakeRpc.Call(
                        WsMethods.PROJECTS_PROJECT_SESSIONS,
                        mapOf("project_id" to "p-1", "limit" to 10),
                    ),
                ),
                rpc.calls,
            )
            assertNotNull(project)
            assertEquals("p-1", project.id)
        }

    @Test
    fun `fetchProjectPage sends an opaque cursor and returns null for an absent project`() =
        kotlinx.coroutines.test.runTest {
            val rpc = FakeRpc()
            rpc.response = mapOf("project" to null)
            val client = ProjectTreeClient(rpc::request)

            val project = client.fetchProjectPage(projectId = "p-1", cursor = "cursor-opaque")

            assertNull(project)
            val call = rpc.calls.single()
            assertEquals(WsMethods.PROJECTS_PROJECT_SESSIONS, call.method)
            assertEquals("p-1", call.params["project_id"])
            assertEquals("cursor-opaque", call.params["cursor"])
            assertEquals(ProjectTreeClient.DEFAULT_PAGE_SIZE, call.params["limit"])
            assertTrue(call.params.keys.containsAll(listOf("project_id", "limit", "cursor")))
        }
}
