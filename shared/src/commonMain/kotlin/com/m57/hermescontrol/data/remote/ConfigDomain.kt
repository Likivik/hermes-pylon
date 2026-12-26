package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.ConfigSchemaResponse
import com.m57.hermescontrol.data.model.EnvVarConfig
import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import com.m57.hermescontrol.data.remote.generated.GetDefaultsApiConfigDefaultsGetRequest
import com.m57.hermescontrol.data.remote.generated.GetEnvVarsApiEnvGetRequest
import com.m57.hermescontrol.data.remote.generated.GetSchemaApiConfigSchemaGetRequest
import kotlinx.serialization.json.JsonElement

/** Config and environment reads migrated to generated wire DTOs. */
internal class ConfigDomain(
    private val executor: HttpExecutor,
) {
    suspend fun getConfigDefaults(): GatewayResponse<Map<String, JsonElement>> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getDefaultsApiConfigDefaultsGet,
            GetDefaultsApiConfigDefaultsGetRequest(),
        ).mapBody { it }

    suspend fun getConfigSchema(): GatewayResponse<ConfigSchemaResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getSchemaApiConfigSchemaGet,
            GetSchemaApiConfigSchemaGetRequest(),
        ).mapBody { it.toConfigSchemaDomain() }

    suspend fun getEnvVars(): GatewayResponse<Map<String, EnvVarConfig>> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getEnvVarsApiEnvGet,
            GetEnvVarsApiEnvGetRequest(),
        ).mapBody { values -> values.mapValues { (_, value) -> value.toEnvVarConfigDomain() } }
}
