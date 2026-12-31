package com.m57.hermescontrol.ui.connectors

import com.m57.hermescontrol.data.remote.toJsonObject
import com.m57.hermescontrol.util.AppClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Connectors screen state machine: open, catalog, connect polling, rename, remove.
 *
 * Every test uses an injected request seam and an injected coroutine scope, so no live gateway,
 * no OAuth browser and no Android Main dispatcher are involved.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectorsViewModelTest {
    private class Clock(
        start: Long,
        private val current: () -> Long,
    ) : AppClock {
        private val origin = start

        override fun nowMillis(): Long = origin + current()

        override fun monotonicMillis(): Long = origin + current()
    }

    private fun TestScope.scope() = CoroutineScope(StandardTestDispatcher(testScheduler))

    private fun TestScope.clock() = Clock(start = 1_000L, current = { testScheduler.currentTime })

    private fun connectorRow(
        slug: String,
        connected: Boolean,
        enabled: Boolean = true,
    ): Map<String, Any?> =
        mapOf(
            "connector" to slug,
            "enabled" to enabled,
            "connected" to connected,
            "gateway_disabled_tools" to emptyList<String>(),
        )

    private fun accountRow(
        connectionId: String,
        alias: String? = null,
    ): Map<String, Any?> =
        mapOf(
            "connection_id" to connectionId,
            "connector" to "gmail",
            "status" to "active",
            "label" to "Work Gmail",
            "alias" to alias,
            "active" to true,
            "created_at" to "2026-01-01T00:00:00Z",
            "updated_at" to "2026-01-01T00:00:00Z",
        )

    private fun target(
        name: String,
        state: String,
        detail: String? = null,
        connectUrl: String? = null,
    ): Map<String, Any?> =
        buildMap {
            put("name", name)
            put("kind", "connector")
            put("action", "authorize")
            put("state", state)
            when {
                detail != null -> put("detail", detail)
            }
            when {
                connectUrl != null -> put("connect_url", connectUrl)
            }
        }

    private fun listResult(
        available: Boolean,
        connectors: List<Map<String, Any?>>,
    ): Map<String, Any?> = mapOf("available" to available, "connectors" to connectors)

    private fun accountsResult(accounts: List<Map<String, Any?>>): Map<String, Any?> = mapOf("accounts" to accounts)

    private fun catalogResult(): Map<String, Any?> =
        mapOf(
            "connectors" to
                listOf(
                    mapOf(
                        "slug" to "gmail",
                        "name" to "Gmail",
                        "description" to "Mail connector",
                        "category" to "productivity",
                    ),
                ),
        )

    private fun connectResult(
        opId: String,
        deadlineAt: Double,
        settled: Boolean,
        targets: List<Map<String, Any?>>,
    ): Map<String, Any?> =
        mapOf(
            "op_id" to opId,
            "seq" to 1L,
            "deadline_at" to deadlineAt,
            "settled" to settled,
            "targets" to targets,
        )

    private fun operationStatus(
        opId: String,
        deadlineAt: Double,
        settled: Boolean,
        targets: List<Map<String, Any?>>,
    ): Map<String, Any?> =
        mapOf(
            "op_id" to opId,
            "seq" to 2L,
            "deadline_at" to deadlineAt,
            "settled" to settled,
            "targets" to targets,
        )

    @Test
    fun `unavailable gateway shows the single row and calls nothing else`() =
        runTest {
            val methods = mutableListOf<String>()
            val vm =
                ConnectorsViewModel(
                    request = { method, _ ->
                        methods += method
                        when (method) {
                            "connectors.accounts" -> CompletableDeferred(accountsResult(emptyList()))
                            "connectors.list" -> CompletableDeferred(listResult(false, emptyList()))
                            else -> error("unexpected call $method")
                        }
                    },
                    scope = scope(),
                    clock = clock(),
                )

            vm.open()
            advanceUntilIdle()

            assertTrue(vm.uiState.value.unavailable)
            assertEquals(listOf("connectors.accounts", "connectors.list"), methods)
            assertTrue(vm.uiState.value.accounts.isEmpty())
            vm.selectTab(ConnectorsTab.CATALOG)
            advanceUntilIdle()
            assertEquals(listOf("connectors.accounts", "connectors.list"), methods)
        }

    @Test
    fun `open sends the account owner when listing connectors`() =
        runTest {
            var listParams: JsonObject? = null
            val vm =
                ConnectorsViewModel(
                    request = { method, params ->
                        when (method) {
                            "connectors.accounts" -> CompletableDeferred(accountsResult(emptyList()))
                            "connectors.list" -> {
                                listParams = params.toJsonObject()
                                CompletableDeferred(listResult(true, emptyList()))
                            }
                            else -> error("unexpected call $method")
                        }
                    },
                    scope = scope(),
                    clock = clock(),
                )

            vm.open()
            advanceUntilIdle()

            val owner = listParams?.get("owner") as? JsonObject
            assertEquals(JsonPrimitive("account"), owner?.get("type"))
        }

    @Test
    fun `available gateway with no accounts or catalog rows is an empty screen`() =
        runTest {
            val methods = mutableListOf<String>()
            val vm =
                ConnectorsViewModel(
                    request = { method, _ ->
                        methods += method
                        when (method) {
                            "connectors.accounts" -> CompletableDeferred(accountsResult(emptyList()))
                            "connectors.list" -> CompletableDeferred(listResult(true, emptyList()))
                            "connectors.catalog" -> CompletableDeferred(catalogResult())
                            else -> error("unexpected call $method")
                        }
                    },
                    scope = scope(),
                    clock = clock(),
                )

            vm.open()
            advanceUntilIdle()
            vm.selectTab(ConnectorsTab.CATALOG)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.unavailable)
            assertTrue(vm.uiState.value.accounts.isEmpty())
            assertTrue(vm.uiState.value.connectors.isEmpty())
            assertEquals("gmail", vm.uiState.value.catalog.single().slug)
            assertEquals(listOf("connectors.accounts", "connectors.list", "connectors.catalog"), methods)
        }

    @Test
    fun `connect sends the account owner and exposes the connect url per target`() =
        runTest {
            var connectParams: JsonObject? = null
            var statusCalls = 0
            val vm =
                ConnectorsViewModel(
                    request = { method, params ->
                        when (method) {
                            "connectors.accounts" ->
                                CompletableDeferred(accountsResult(emptyList()))
                            "connectors.list" -> CompletableDeferred(listResult(true, emptyList()))
                            "connectors.catalog" -> CompletableDeferred(catalogResult())
                            "connectors.connect" -> {
                                connectParams = params.toJsonObject()
                                CompletableDeferred(
                                    connectResult(
                                        opId = "op-1",
                                        deadlineAt = 9_000.0,
                                        settled = false,
                                        targets =
                                            listOf(
                                                target("gmail", "initiated", connectUrl = "https://auth.example/gmail"),
                                            ),
                                    ),
                                )
                            }
                            "connectors.operation.status" -> {
                                statusCalls += 1
                                CompletableDeferred(
                                    operationStatus(
                                        opId = "op-1",
                                        deadlineAt = 9_000.0,
                                        settled = true,
                                        targets =
                                            listOf(
                                                target("gmail", "connected", detail = "Connected as me@example.com"),
                                            ),
                                    ),
                                )
                            }
                            else -> error("unexpected call $method")
                        }
                    },
                    scope = scope(),
                    clock = clock(),
                )

            vm.open()
            advanceUntilIdle()
            vm.selectTab(ConnectorsTab.CATALOG)
            advanceUntilIdle()
            vm.connect("gmail")
            runCurrent()

            val owner = connectParams?.get("owner") as? JsonObject
            assertEquals(JsonPrimitive("account"), owner?.get("type"))
            assertEquals(
                listOf(JsonPrimitive("gmail")),
                (connectParams?.get("connectors") as? kotlinx.serialization.json.JsonArray)?.toList(),
            )
            val pending = vm.uiState.value.targets.single()
            assertEquals("https://auth.example/gmail", pending.connectUrl)
            assertEquals(0, statusCalls, "no poll before the interval elapses")

            advanceTimeBy(2_000)
            advanceUntilIdle()

            assertEquals(1, statusCalls)
            assertTrue(vm.uiState.value.operationSettled)
            val settled = vm.uiState.value.targets.single()
            assertEquals("connected", settled.state.name.lowercase())
            assertEquals("Connected as me@example.com", settled.detail)
        }

    @Test
    fun `connect that settles immediately does not poll`() =
        runTest {
            var statusCalls = 0
            val vm =
                ConnectorsViewModel(
                    request = { method, _ ->
                        when (method) {
                            "connectors.accounts" ->
                                CompletableDeferred(accountsResult(emptyList()))
                            "connectors.list" -> CompletableDeferred(listResult(true, emptyList()))
                            "connectors.catalog" -> CompletableDeferred(catalogResult())
                            "connectors.connect" ->
                                CompletableDeferred(
                                    connectResult(
                                        opId = "op-settled",
                                        deadlineAt = 9_000.0,
                                        settled = true,
                                        targets = listOf(target("gmail", "connected", detail = "all good")),
                                    ),
                                )
                            "connectors.operation.status" -> {
                                statusCalls += 1
                                error("must not poll a settled operation")
                            }
                            else -> error("unexpected call $method")
                        }
                    },
                    scope = scope(),
                    clock = clock(),
                )

            vm.open()
            advanceUntilIdle()
            vm.selectTab(ConnectorsTab.CATALOG)
            advanceUntilIdle()
            vm.connect("gmail")
            advanceTimeBy(10_000)
            advanceUntilIdle()

            assertEquals(0, statusCalls)
            assertTrue(vm.uiState.value.operationSettled)
            assertEquals("connected", vm.uiState.value.targets.single().state.name.lowercase())
            assertEquals("all good", vm.uiState.value.targets.single().detail)
        }

    @Test
    fun `polling stops at the deadline and keeps the last target state`() =
        runTest {
            var statusCalls = 0
            val vm =
                ConnectorsViewModel(
                    request = { method, _ ->
                        when (method) {
                            "connectors.accounts" ->
                                CompletableDeferred(accountsResult(emptyList()))
                            "connectors.list" -> CompletableDeferred(listResult(true, emptyList()))
                            "connectors.catalog" -> CompletableDeferred(catalogResult())
                            "connectors.connect" ->
                                CompletableDeferred(
                                    connectResult(
                                        opId = "op-deadline",
                                        deadlineAt = 4_000.0,
                                        settled = false,
                                        targets = listOf(target("gmail", "initiated")),
                                    ),
                                )
                            "connectors.operation.status" -> {
                                statusCalls += 1
                                CompletableDeferred(
                                    operationStatus(
                                        opId = "op-deadline",
                                        deadlineAt = 4_000.0,
                                        settled = false,
                                        targets =
                                            listOf(
                                                target(
                                                    "gmail",
                                                    "pending",
                                                    detail = "Waiting for authorization",
                                                    connectUrl = "https://auth.example/gmail",
                                                ),
                                            ),
                                    ),
                                )
                            }
                            else -> error("unexpected call $method")
                        }
                    },
                    scope = scope(),
                    clock = clock(),
                )

            vm.open()
            advanceUntilIdle()
            vm.selectTab(ConnectorsTab.CATALOG)
            advanceUntilIdle()
            vm.connect("gmail")
            advanceTimeBy(2_000)
            advanceUntilIdle()
            assertEquals(1, statusCalls)
            val interim = vm.uiState.value.targets.single()
            assertEquals("https://auth.example/gmail", interim.connectUrl)
            assertEquals("Waiting for authorization", interim.detail)

            advanceTimeBy(10_000)
            advanceUntilIdle()

            assertEquals(1, statusCalls, "no polls after the deadline")
            assertTrue(vm.uiState.value.deadlineExpired)
            assertEquals("pending", vm.uiState.value.targets.single().state.name.lowercase())
            assertEquals("Waiting for authorization", vm.uiState.value.targets.single().detail)
        }

    @Test
    fun `rename sends the alias then refreshes accounts once`() =
        runTest {
            val methods = mutableListOf<String>()
            var renameParams: JsonObject? = null
            val vm =
                ConnectorsViewModel(
                    request = { method, params ->
                        methods += method
                        when (method) {
                            "connectors.accounts" -> {
                                val refreshed = methods.count { it == "connectors.accounts" } > 1
                                CompletableDeferred(
                                    accountsResult(
                                        listOf(accountRow("c-1", alias = if (refreshed) "new-name" else null)),
                                    ),
                                )
                            }
                            "connectors.list" ->
                                CompletableDeferred(listResult(true, listOf(connectorRow("gmail", connected = true))))
                            "connectors.accounts.rename" -> {
                                renameParams = params.toJsonObject()
                                CompletableDeferred(accountRow("c-1", alias = "new-name"))
                            }
                            else -> error("unexpected call $method")
                        }
                    },
                    scope = scope(),
                    clock = clock(),
                )

            vm.open()
            advanceUntilIdle()
            vm.renameAccount("c-1", "new-name")
            advanceUntilIdle()

            assertEquals("c-1", (renameParams?.get("connection_id") as? JsonPrimitive)?.content)
            assertEquals("new-name", (renameParams?.get("alias") as? JsonPrimitive)?.content)
            assertEquals(2, methods.count { it == "connectors.accounts" })
            assertEquals(1, methods.count { it == "connectors.list" })
            assertEquals("new-name", vm.uiState.value.accounts.single().alias)
        }

    @Test
    fun `invalid aliases are refused locally without renaming or refreshing`() =
        runTest {
            val methods = mutableListOf<String>()
            val vm =
                ConnectorsViewModel(
                    request = { method, _ ->
                        methods += method
                        when (method) {
                            "connectors.accounts" -> CompletableDeferred(accountsResult(emptyList()))
                            "connectors.list" -> CompletableDeferred(listResult(true, emptyList()))
                            "connectors.accounts.rename" -> CompletableDeferred(emptyMap<String, Any?>())
                            else -> error("unexpected call $method")
                        }
                    },
                    scope = scope(),
                    clock = clock(),
                )

            vm.open()
            advanceUntilIdle()
            listOf("", "New name", "bad_alias", "a".repeat(33)).forEach { alias ->
                vm.renameAccount("c-1", alias)
                advanceUntilIdle()
            }

            assertEquals(0, methods.count { it == "connectors.accounts.rename" })
            assertEquals(1, methods.count { it == "connectors.accounts" })
            assertEquals(
                "Use 1-32 lowercase letters, digits, or hyphens; start with a letter or digit",
                vm.uiState.value.toastMessage,
            )
        }

    @Test
    fun `remove sends the connection id then refreshes accounts once`() =
        runTest {
            val methods = mutableListOf<String>()
            var removeParams: JsonObject? = null
            val vm =
                ConnectorsViewModel(
                    request = { method, params ->
                        methods += method
                        when (method) {
                            "connectors.accounts" -> {
                                val refreshed = methods.count { it == "connectors.accounts" } > 1
                                CompletableDeferred(
                                    accountsResult(if (refreshed) emptyList() else listOf(accountRow("c-1"))),
                                )
                            }
                            "connectors.list" ->
                                CompletableDeferred(listResult(true, listOf(connectorRow("gmail", connected = true))))
                            "connectors.accounts.remove" -> {
                                removeParams = params.toJsonObject()
                                CompletableDeferred(
                                    mapOf(
                                        "connection_id" to "c-1",
                                        "connector" to "gmail",
                                        "status" to "removed",
                                    ),
                                )
                            }
                            else -> error("unexpected call $method")
                        }
                    },
                    scope = scope(),
                    clock = clock(),
                )

            vm.open()
            advanceUntilIdle()
            vm.removeAccount("c-1")
            advanceUntilIdle()

            assertEquals("c-1", (removeParams?.get("connection_id") as? JsonPrimitive)?.content)
            assertEquals(2, methods.count { it == "connectors.accounts" })
            assertEquals(1, methods.count { it == "connectors.list" })
            assertTrue(vm.uiState.value.accounts.isEmpty())
        }

    @Test
    fun `a refused remove shows a snackbar and leaves the list unchanged`() =
        runTest {
            val methods = mutableListOf<String>()
            val vm =
                ConnectorsViewModel(
                    request = { method, _ ->
                        methods += method
                        when (method) {
                            "connectors.accounts" ->
                                CompletableDeferred(accountsResult(listOf(accountRow("c-1"))))
                            "connectors.list" ->
                                CompletableDeferred(listResult(true, listOf(connectorRow("gmail", connected = true))))
                            "connectors.accounts.remove" -> {
                                CompletableDeferred<Any?>().apply {
                                    completeExceptionally(IllegalStateException("refused"))
                                }
                            }
                            else -> error("unexpected call $method")
                        }
                    },
                    scope = scope(),
                    clock = clock(),
                )

            vm.open()
            advanceUntilIdle()
            vm.removeAccount("c-1")
            advanceUntilIdle()

            assertNotNull(vm.uiState.value.toastMessage)
            assertEquals(listOf("c-1"), vm.uiState.value.accounts.map { it.connectionId })
            assertEquals(1, methods.count { it == "connectors.accounts" })
        }

    @Test
    fun `leaving the screen cancels polling`() =
        runTest {
            var statusCalls = 0
            val vm =
                ConnectorsViewModel(
                    request = { method, _ ->
                        when (method) {
                            "connectors.accounts" ->
                                CompletableDeferred(accountsResult(emptyList()))
                            "connectors.list" -> CompletableDeferred(listResult(true, emptyList()))
                            "connectors.catalog" -> CompletableDeferred(catalogResult())
                            "connectors.connect" ->
                                CompletableDeferred(
                                    connectResult(
                                        opId = "op-leave",
                                        deadlineAt = 60_000.0,
                                        settled = false,
                                        targets = listOf(target("gmail", "initiated")),
                                    ),
                                )
                            "connectors.operation.status" -> {
                                statusCalls += 1
                                CompletableDeferred(
                                    operationStatus(
                                        opId = "op-leave",
                                        deadlineAt = 60_000.0,
                                        settled = false,
                                        targets = listOf(target("gmail", "pending")),
                                    ),
                                )
                            }
                            else -> error("unexpected call $method")
                        }
                    },
                    scope = scope(),
                    clock = clock(),
                )

            vm.open()
            advanceUntilIdle()
            vm.selectTab(ConnectorsTab.CATALOG)
            advanceUntilIdle()
            vm.connect("gmail")
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(1, statusCalls)

            vm.onLeave()
            advanceTimeBy(20_000)
            runCurrent()

            assertEquals(1, statusCalls, "polling must stop when the screen leaves")
            assertNull(vm.uiState.value.toastMessage)
        }
}
