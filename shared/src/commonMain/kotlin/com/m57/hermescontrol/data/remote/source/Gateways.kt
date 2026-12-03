package com.m57.hermescontrol.data.remote.source

import com.m57.hermescontrol.data.model.StatusResponse
import com.m57.hermescontrol.data.remote.GatewayResponse

/**
 * What Gateway needs from the gateway: 1 calls of the 150 it offers.
 *
 * Declared by the consumer, not by the gateway, so a fake for this screen implements 1 methods instead of
 * 150. `DefaultGateways` is the production adapter; tests pass their own implementation.
 */
interface Gateways {
    suspend fun startGateway(): GatewayResponse<Unit>

    suspend fun stopGateway(interrupt: Boolean = false): GatewayResponse<Unit>

    suspend fun restartGateway(): GatewayResponse<Unit>

    suspend fun getStatus(): GatewayResponse<StatusResponse>
}
