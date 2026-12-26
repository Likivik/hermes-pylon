package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.CredentialPoolResponse
import com.m57.hermescontrol.data.model.CuratorResponse
import com.m57.hermescontrol.data.model.PortalResponse
import com.m57.hermescontrol.data.model.UpdateCheckResponse
import com.m57.hermescontrol.data.model.WebhooksResponse
import com.m57.hermescontrol.data.remote.generated.CheckHermesUpdateApiHermesUpdateCheckGetRequest
import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import com.m57.hermescontrol.data.remote.generated.GetCuratorStatusApiCuratorGetRequest
import com.m57.hermescontrol.data.remote.generated.GetPortalStatusApiPortalGetRequest
import com.m57.hermescontrol.data.remote.generated.ListCredentialPoolApiCredentialsPoolGetRequest
import com.m57.hermescontrol.data.remote.generated.ListWebhooksApiWebhooksGetRequest

/** Operations and platform reads migrated to generated wire DTOs. */
internal class OperationsDomain(
    private val executor: HttpExecutor,
) {
    suspend fun getCurator(): GatewayResponse<CuratorResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getCuratorStatusApiCuratorGet,
            GetCuratorStatusApiCuratorGetRequest(),
        ).mapBody { it.toCuratorDomain() }

    suspend fun getCredentialPool(): GatewayResponse<CredentialPoolResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.listCredentialPoolApiCredentialsPoolGet,
            ListCredentialPoolApiCredentialsPoolGetRequest(),
        ).mapBody { it.toCredentialPoolDomain() }

    suspend fun checkHermesUpdate(force: Boolean): GatewayResponse<UpdateCheckResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.checkHermesUpdateApiHermesUpdateCheckGet,
            CheckHermesUpdateApiHermesUpdateCheckGetRequest(force = force),
        ).mapBody { it.toUpdateCheckDomain() }

    suspend fun getPortal(): GatewayResponse<PortalResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getPortalStatusApiPortalGet,
            GetPortalStatusApiPortalGetRequest(),
        ).mapBody { it.toPortalDomain() }

    suspend fun getWebhooks(): GatewayResponse<WebhooksResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.listWebhooksApiWebhooksGet,
            ListWebhooksApiWebhooksGetRequest(),
        ).mapBody { it.toWebhooksDomain() }
}
