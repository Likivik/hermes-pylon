package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.AuxiliaryModelsResponse
import com.m57.hermescontrol.data.model.ModelInfoResponse
import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import com.m57.hermescontrol.data.remote.generated.GetAuxiliaryModelsApiModelAuxiliaryGetRequest
import com.m57.hermescontrol.data.remote.generated.GetModelInfoApiModelInfoGetRequest

/** Model metadata reads migrated to generated wire DTOs. */
internal class ModelsDomain(
    private val executor: HttpExecutor,
) {
    suspend fun getAuxiliaryModels(): GatewayResponse<AuxiliaryModelsResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getAuxiliaryModelsApiModelAuxiliaryGet,
            GetAuxiliaryModelsApiModelAuxiliaryGetRequest(),
        ).mapBody { it.toAuxiliaryModelsDomain() }

    suspend fun getModelInfo(): GatewayResponse<ModelInfoResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getModelInfoApiModelInfoGet,
            GetModelInfoApiModelInfoGetRequest(),
        ).mapBody { it.toModelInfoDomain() }
}
