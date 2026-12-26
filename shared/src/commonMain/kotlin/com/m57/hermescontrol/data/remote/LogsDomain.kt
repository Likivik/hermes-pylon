package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.LogResponse
import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import com.m57.hermescontrol.data.remote.generated.GetLogsApiLogsGetRequest
import com.m57.hermescontrol.data.remote.generated.GetLogsApiLogsGetResponse

/** Explicit wire → domain boundary for log responses. */
internal fun GetLogsApiLogsGetResponse.toDomain(): LogResponse = LogResponse(lines = lines)

/** The log methods, kept off [HermesApi] so the facade stays a thin delegation layer. */
internal class LogsDomain(
    private val executor: HttpExecutor,
) {
    suspend fun getLogs(
        file: String,
        lines: Int,
        level: String,
        component: String,
    ): GatewayResponse<LogResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getLogsApiLogsGet,
            GetLogsApiLogsGetRequest(
                _file = file,
                lines = lines.toLong(),
                level = level,
                component = component,
            ),
        ).mapBody { it.toDomain() }
}
