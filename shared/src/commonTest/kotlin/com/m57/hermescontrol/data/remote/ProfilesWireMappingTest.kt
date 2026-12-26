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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ProfilesWireMappingTest {
    @Test
    fun active_profile_wire_response_maps_to_domain() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetActiveProfileEndpointApiProfilesActiveGetResponse.serializer(),
                """{"active":"default","current":"work"}""",
            )

        val domain = wire.toDomain()

        assertEquals(ActiveProfileResponse(active = "default", current = "work"), domain)
    }

    @Test
    fun active_profile_missing_required_active_throws_serialization_exception() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetActiveProfileEndpointApiProfilesActiveGetResponse.serializer(),
                """{"current":"work"}""",
            )

        assertFailsWith<SerializationException> { wire.toDomain() }
    }

    @Test
    fun profile_soul_wire_response_maps_to_domain() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetProfileSoulApiProfilesNameSoulGetResponse.serializer(),
                """{"content":"hello","exists":true}""",
            )

        val domain = wire.toDomain()

        assertEquals(ProfileSoulResponse(content = "hello"), domain)
    }

    @Test
    fun profile_soul_missing_required_content_throws_serialization_exception() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetProfileSoulApiProfilesNameSoulGetResponse.serializer(),
                """{"exists":false}""",
            )

        assertFailsWith<SerializationException> { wire.toDomain() }
    }

    @Test
    fun update_profile_soul_request_maps_to_generated_wire_body() {
        val wire = UpdateProfileSoulRequest(content = "v2").toWire()

        assertEquals(ProfileSoulUpdate(content = "v2"), wire)
        assertEquals(
            """{"content":"v2"}""",
            HermesJson.instance.encodeToString(ProfileSoulUpdate.serializer(), wire),
        )
    }

    @Test
    fun set_active_profile_request_maps_to_generated_wire_body() {
        val wire = SetActiveProfileRequest(name = "work").toWire()

        assertEquals(ProfileActiveUpdate(name = "work"), wire)
        assertEquals(
            """{"name":"work"}""",
            HermesJson.instance.encodeToString(ProfileActiveUpdate.serializer(), wire),
        )
    }

    @Test
    fun profile_wire_response_ignores_unknown_keys() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetActiveProfileEndpointApiProfilesActiveGetResponse.serializer(),
                """{"active":"default","future_field":true}""",
            )

        assertEquals(ActiveProfileResponse(active = "default", current = null), wire.toDomain())
        assertNull(wire.current)
    }
}
