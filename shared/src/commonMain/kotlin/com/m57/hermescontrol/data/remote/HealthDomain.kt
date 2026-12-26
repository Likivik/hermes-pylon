package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import com.m57.hermescontrol.data.remote.generated.GetHealthApiHealthGetRequest
import com.m57.hermescontrol.data.remote.generated.GetHealthApiHealthGetResponse

/** Explicit wire → domain boundary for the health probe. */
internal fun GetHealthApiHealthGetResponse.toDomain(): HealthResponse =
    HealthResponse(
        ok = ok,
        version = version,
        commit = commit,
        authRequired = authRequired,
    )

/** The health probe, kept off [HermesApi] so the facade stays a thin delegation layer. */
internal class HealthDomain(
    private val executor: HttpExecutor,
) {
    suspend fun getHealth(): GatewayResponse<HealthResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getHealthApiHealthGet,
            GetHealthApiHealthGetRequest(),
        ).mapBody { it.toDomain() }
}
