package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.ActiveProfileResponse
import com.m57.hermescontrol.data.model.ProfileSoulResponse
import com.m57.hermescontrol.data.model.SetActiveProfileRequest
import com.m57.hermescontrol.data.model.UpdateProfileSoulRequest
import com.m57.hermescontrol.data.remote.generated.GetActiveProfileEndpointApiProfilesActiveGetResponse
import com.m57.hermescontrol.data.remote.generated.GetProfileSoulApiProfilesNameSoulGetResponse
import com.m57.hermescontrol.data.remote.generated.ProfileActiveUpdate
import com.m57.hermescontrol.data.remote.generated.ProfileSoulUpdate
import kotlinx.serialization.SerializationException

/** Explicit wire → domain boundary for profile responses. */
internal fun GetActiveProfileEndpointApiProfilesActiveGetResponse.toDomain(): ActiveProfileResponse =
    ActiveProfileResponse(
        active =
            active
                ?: throw SerializationException("active profile response is missing required field 'active'"),
        current = current,
    )

internal fun GetProfileSoulApiProfilesNameSoulGetResponse.toDomain(): ProfileSoulResponse =
    ProfileSoulResponse(
        content =
            content
                ?: throw SerializationException("profile soul response is missing required field 'content'"),
    )

/** Explicit domain → wire boundary for profile requests. */
internal fun SetActiveProfileRequest.toWire(): ProfileActiveUpdate = ProfileActiveUpdate(name = name)

internal fun UpdateProfileSoulRequest.toWire(): ProfileSoulUpdate = ProfileSoulUpdate(content = content)
