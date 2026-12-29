package com.m57.hermescontrol.data.ws

import com.m57.hermescontrol.data.ws.rpc.WsContracts
import com.m57.hermescontrol.data.ws.rpc.generated.BillingPendingChangeResult
import com.m57.hermescontrol.data.ws.rpc.generated.ProfileParams
import com.m57.hermescontrol.data.ws.rpc.generated.SubscriptionChangeParams
import com.m57.hermescontrol.data.ws.rpc.generated.SubscriptionPreviewParams
import com.m57.hermescontrol.data.ws.rpc.generated.SubscriptionPreviewResult
import com.m57.hermescontrol.data.ws.rpc.generated.SubscriptionStateResult
import com.m57.hermescontrol.data.ws.rpc.generated.SubscriptionUpgradeParams
import com.m57.hermescontrol.data.ws.rpc.generated.SubscriptionUpgradeResult
import com.m57.hermescontrol.data.ws.rpc.generated.UsageModel

/**
 * Client for the billing/subscription WebSocket RPC surface (issue #628).
 *
 * Every call goes through the typed [WsContracts] endpoint: params are encoded from the generated
 * wire models, never hand-built maps. A gateway refusal throws [HermesWsClient.HermesRpcException]
 * on an RPC error (e.g. `-32601 unknown method`); the ViewModel maps that to a clean
 * "feature unavailable" state rather than a crash.
 */
object BillingRepository {
    private val profile get() = ProfileParams()

    suspend fun getSubscriptionState(): SubscriptionStateResult? =
        HermesWsClient.callEndpoint(WsContracts.subscriptionState, profile)

    suspend fun getUsageBars(): UsageModel? = HermesWsClient.callEndpoint(WsContracts.usageBars, profile)

    suspend fun previewSubscription(subscriptionTypeId: String): SubscriptionPreviewResult? =
        HermesWsClient.callEndpoint(
            WsContracts.subscriptionPreview,
            SubscriptionPreviewParams(subscriptionTypeId = subscriptionTypeId),
        )

    suspend fun changeSubscription(
        subscriptionTypeId: String?,
        cancel: Boolean?,
    ): BillingPendingChangeResult? =
        HermesWsClient.callEndpoint(
            WsContracts.subscriptionChange,
            SubscriptionChangeParams(
                subscriptionTypeId = subscriptionTypeId,
                cancel = cancel ?: false,
            ),
        )

    suspend fun resumeSubscription(): BillingPendingChangeResult? =
        HermesWsClient.callEndpoint(WsContracts.subscriptionResume, profile)

    suspend fun upgradeSubscription(subscriptionTypeId: String): SubscriptionUpgradeResult? =
        HermesWsClient.callEndpoint(
            WsContracts.subscriptionUpgrade,
            SubscriptionUpgradeParams(subscriptionTypeId = subscriptionTypeId),
        )
}
