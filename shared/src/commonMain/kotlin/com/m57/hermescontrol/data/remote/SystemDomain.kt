package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.MemoryResponse
import com.m57.hermescontrol.data.model.Toolset
import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import com.m57.hermescontrol.data.remote.generated.GetMemoryStatusApiMemoryGetRequest
import com.m57.hermescontrol.data.remote.generated.GetToolsetsApiToolsToolsetsGetRequest

/** Status, host stats, and toolset reads migrated to generated wire DTOs. */
internal class SystemDomain(
    private val executor: HttpExecutor,
) {
    suspend fun getToolsets(): GatewayResponse<List<Toolset>> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getToolsetsApiToolsToolsetsGet,
            GetToolsetsApiToolsToolsetsGetRequest(),
        ).mapBody { toolsets -> toolsets.map { it.toToolsetDomain() } }

    suspend fun getMemory(): GatewayResponse<MemoryResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getMemoryStatusApiMemoryGet,
            GetMemoryStatusApiMemoryGetRequest(),
        ).mapBody { it.toMemoryDomain() }
}
