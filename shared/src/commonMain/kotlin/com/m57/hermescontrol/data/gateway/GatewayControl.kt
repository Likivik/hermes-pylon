package com.m57.hermescontrol.data.gateway

import com.m57.hermescontrol.data.model.ActionStatusResponse
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.HermesApi

/**
 * The four calls a lifecycle action needs, as an interface so a test can drive it.
 *
 * Narrow on purpose: [GatewayLifecycle] must not reach any other part of the API, or its tests
 * start faking the whole client.
 *
 * None of these take a profile. The HTTP client already appends the active profile to every
 * request through its ProfileScope plugin, and adding a second `profile` parameter to the URL put
 * `?profile=default&profile=default` on the wire — one owner for that decision, not two.
 */
interface GatewayControl {
    suspend fun start(): GatewayResponse<Unit>

    suspend fun stop(interrupt: Boolean): GatewayResponse<Unit>

    suspend fun restart(): GatewayResponse<Unit>

    suspend fun actionStatus(name: String): GatewayResponse<ActionStatusResponse>
}

/** Production binding: the dashboard endpoints, unchanged. */
class HermesGatewayControl(private val api: HermesApi) : GatewayControl {
    override suspend fun start(): GatewayResponse<Unit> = api.startGateway()

    override suspend fun stop(interrupt: Boolean): GatewayResponse<Unit> = api.stopGateway(interrupt)

    override suspend fun restart(): GatewayResponse<Unit> = api.restartGateway()

    override suspend fun actionStatus(name: String): GatewayResponse<ActionStatusResponse> = api.getActionStatus(name)
}
