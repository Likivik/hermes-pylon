package com.m57.hermescontrol.data.gateway

import com.m57.hermescontrol.data.model.ActionStatusResponse
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.HermesApi

/**
 * The four calls a lifecycle action needs, as an interface so a test can drive it.
 *
 * Narrow on purpose: [GatewayLifecycle] must not reach any other part of the API, or its tests
 * start faking the whole client.
 */
interface GatewayControl {
    suspend fun start(profile: String?): GatewayResponse<Unit>

    suspend fun stop(
        profile: String?,
        interrupt: Boolean,
    ): GatewayResponse<Unit>

    suspend fun restart(profile: String?): GatewayResponse<Unit>

    suspend fun actionStatus(name: String): GatewayResponse<ActionStatusResponse>
}

/** Production binding: the dashboard endpoints, unchanged. */
class HermesGatewayControl(private val api: HermesApi) : GatewayControl {
    override suspend fun start(profile: String?): GatewayResponse<Unit> = api.startGateway(profile)

    override suspend fun stop(
        profile: String?,
        interrupt: Boolean,
    ): GatewayResponse<Unit> = api.stopGateway(profile, interrupt)

    override suspend fun restart(profile: String?): GatewayResponse<Unit> = api.restartGateway(profile)

    override suspend fun actionStatus(name: String): GatewayResponse<ActionStatusResponse> = api.getActionStatus(name)
}
