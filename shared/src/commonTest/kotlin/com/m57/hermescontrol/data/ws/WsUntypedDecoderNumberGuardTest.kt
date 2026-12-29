package com.m57.hermescontrol.data.ws

import com.m57.hermescontrol.data.model.SessionLiveStatus
import com.m57.hermescontrol.data.ws.rpc.WsContracts
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Class-killer guard for the WS number boundary (PR2 of docs/plans/2026-12-28-ws-number-boundary.md).
 *
 * The RPC result bridge (`toAny()`) widens every JSON number to a Double. Each still-untyped
 * decoder edge must normalize through `toContractElement()` before typed decoding, so a
 * whole-number result field arrives intact after a real frame -> resolve -> decode round trip.
 * A future regression here fails in CI instead of on a phone.
 */
class WsUntypedDecoderNumberGuardTest {
    private fun frameId(socket: RecordingWsSocket): String =
        Json
            .parseToJsonElement(socket.sent.single())
            .jsonObject["id"]!!
            .jsonPrimitive.content

    private fun respond(
        listener: WsListener,
        socket: RecordingWsSocket,
        resultJson: String,
    ) {
        val id = frameId(socket)
        listener.onText(socket, """{"jsonrpc":"2.0","id":"$id","result":$resultJson}""")
    }

    @Test
    fun `billing usage bars decodes after a frame resolve round trip`() =
        runTest {
            HermesWsClient.cancelBackgroundWorkForTest()
            HermesWsClient.resetForTest()
            HermesWsClient.resetRequestCounterForTest(rejectInflight = true)
            val socket = RecordingWsSocket()
            val listener = HermesWsClient.installConnection(socket, "number-guard-billing")

            try {
                val call =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        BillingRepository.getUsageBars()
                    }
                respond(
                    listener,
                    socket,
                    """{"ok":true,"available":true,"status":"active",""" +
                        """"plan_bar":{"kind":"plan","remaining_display":"$5","total_display":"$10",""" +
                        """"spent_display":"$5","pct_used":2,"fill_fraction":1},"topup_count":2}""",
                )

                val bars = assertNotNull(call.await())
                assertTrue(bars.ok == true)
                assertEquals("active", bars.status)
                assertEquals(2L, bars.planBar?.pctUsed)
                assertEquals(1.0, bars.planBar?.fillFraction)
            } finally {
                HermesWsClient.cancelBackgroundWorkForTest()
                HermesWsClient.resetForTest()
            }
        }

    @Test
    fun `billing subscription state decodes after a frame resolve round trip`() =
        runTest {
            HermesWsClient.cancelBackgroundWorkForTest()
            HermesWsClient.resetForTest()
            HermesWsClient.resetRequestCounterForTest(rejectInflight = true)
            val socket = RecordingWsSocket()
            val listener = HermesWsClient.installConnection(socket, "number-guard-subscription")

            try {
                val call =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        BillingRepository.getSubscriptionState()
                    }
                respond(
                    listener,
                    socket,
                    """{"ok":true,"logged_in":true,""" +
                        """"current":{"tier_id":"pro","tier_name":"Pro","cancel_at_period_end":false},""" +
                        """"tiers":[{"tier_id":"pro","name":"Pro","tier_order":5,""" +
                        """"dollars_per_month_display":"$20","is_current":true,"is_enabled":true}]}""",
                )

                val state = assertNotNull(call.await())
                assertEquals("pro", state.current?.tierId)
                val tier = assertNotNull(state.tiers?.singleOrNull())
                assertEquals(5L, tier.tierOrder)
            } finally {
                HermesWsClient.cancelBackgroundWorkForTest()
                HermesWsClient.resetForTest()
            }
        }

    @Test
    fun `session active list survives frame resolve endpoint decode and snapshot decode`() =
        runTest {
            HermesWsClient.cancelBackgroundWorkForTest()
            HermesWsClient.resetForTest()
            HermesWsClient.resetRequestCounterForTest(rejectInflight = true)
            val socket = RecordingWsSocket()
            val listener = HermesWsClient.installConnection(socket, "number-guard-active-list")

            try {
                val call =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        HermesWsClient.request(WsMethods.SESSION_ACTIVE_LIST, timeoutMs = 60_000).await()
                    }
                respond(
                    listener,
                    socket,
                    """{"sessions":[{"id":"rt-1","session_key":"st-1","status":"working",""" +
                        """"last_active":1700000000,"message_count":2,"started_at":1}]}""",
                )

                val raw = assertNotNull(call.await())
                // The bridge widened the wire integers; pin that premise so the guard is real.
                val bridged = (raw as Map<*, *>)["sessions"] as List<*>
                val bridgedItem = bridged.single() as Map<*, *>
                assertEquals(2.0, bridgedItem["message_count"])

                val element = assertNotNull(WsContracts.sessionActiveList.decodeResult(raw))
                val normalizedItem =
                    element.jsonObject["sessions"]!!.jsonArray.single().jsonObject
                assertEquals("2", normalizedItem["message_count"]!!.jsonPrimitive.content)

                val snapshot = assertNotNull(SessionLiveStatusDecoder.decodeSnapshot(element))
                assertEquals(SessionLiveStatus.WORKING, snapshot.statusByStoredId["st-1"])
                assertEquals("st-1", snapshot.storedIdByRuntimeId["rt-1"])
            } finally {
                HermesWsClient.cancelBackgroundWorkForTest()
                HermesWsClient.resetForTest()
            }
        }

    @Test
    fun `commands catalog decodes after a frame resolve round trip`() =
        runTest {
            HermesWsClient.cancelBackgroundWorkForTest()
            HermesWsClient.resetForTest()
            HermesWsClient.resetRequestCounterForTest(rejectInflight = true)
            val socket = RecordingWsSocket()
            val listener = HermesWsClient.installConnection(socket, "number-guard-catalog")

            try {
                val call =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        HermesWsClient.request(WsMethods.COMMANDS_CATALOG, timeoutMs = 60_000).await()
                    }
                respond(
                    listener,
                    socket,
                    """{"pairs":[["/help","Show help"]],"skill_count":2,""" +
                        """"categories":[{"name":"core","pairs":[["/help","Show help"]]}]}""",
                )

                val raw = assertNotNull(call.await())
                val catalog = assertNotNull(parseCommandCatalogResult(raw))
                assertEquals(2.0, catalog.skillCount)
                assertEquals(listOf("/help", "Show help"), catalog.pairs.single())
                assertEquals("core", catalog.categories.single().name)
            } finally {
                HermesWsClient.cancelBackgroundWorkForTest()
                HermesWsClient.resetForTest()
            }
        }
}
