package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.ActiveProfileResponse
import com.m57.hermescontrol.data.model.ProfileSoulResponse
import com.m57.hermescontrol.data.model.SetActiveProfileRequest
import com.m57.hermescontrol.data.model.UpdateProfileSoulRequest
import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import com.m57.hermescontrol.data.remote.generated.GetActiveProfileEndpointApiProfilesActiveGetRequest
import com.m57.hermescontrol.data.remote.generated.GetProfileSoulApiProfilesNameSoulGetRequest
import com.m57.hermescontrol.data.remote.generated.SetActiveProfileEndpointApiProfilesActivePostRequest
import com.m57.hermescontrol.data.remote.generated.UpdateProfileSoulApiProfilesNameSoulPutRequest

/** Empty-body writes still expose the pre-migration `Unit` acknowledgement. */
private fun <T> GatewayResponse<T>.toEmptyAcknowledgement(): GatewayResponse<Unit> =
    if (isSuccessful) {
        GatewayResponse(code, Unit, null)
    } else {
        GatewayResponse.error(code, errorBody())
    }

/** The profile methods migrated so far, kept off [HermesApi] so the facade stays a thin delegation layer. */
internal class ProfilesDomain(
    private val executor: HttpExecutor,
) {
    suspend fun getActiveProfile(): GatewayResponse<ActiveProfileResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getActiveProfileEndpointApiProfilesActiveGet,
            GetActiveProfileEndpointApiProfilesActiveGetRequest(),
        ).mapBody { it.toDomain() }

    suspend fun setActiveProfile(body: SetActiveProfileRequest): GatewayResponse<Unit> =
        executor.execute(
            GeneratedHttpRouteDescriptors.setActiveProfileEndpointApiProfilesActivePost,
            SetActiveProfileEndpointApiProfilesActivePostRequest(body = body.toWire()),
        ).toEmptyAcknowledgement()

    suspend fun getProfileSoul(name: String): GatewayResponse<ProfileSoulResponse> =
        executor.execute(
            GeneratedHttpRouteDescriptors.getProfileSoulApiProfilesNameSoulGet,
            GetProfileSoulApiProfilesNameSoulGetRequest(name),
        ).mapBody { it.toDomain() }

    suspend fun updateProfileSoul(
        name: String,
        body: UpdateProfileSoulRequest,
    ): GatewayResponse<Unit> =
        executor.execute(
            GeneratedHttpRouteDescriptors.updateProfileSoulApiProfilesNameSoulPut,
            UpdateProfileSoulApiProfilesNameSoulPutRequest(name = name, body = body.toWire()),
        ).toEmptyAcknowledgement()
}
