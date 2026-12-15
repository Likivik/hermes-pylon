package com.m57.hermescontrol.ui.profiles

import com.m57.hermescontrol.data.model.ProfileInfo
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the Profiles list shows once the Bots screen's hidden flag moved in. */
class ProfilesVisibilityStateTest {
    private fun hidden(name: String) =
        ProfileInfo(
            name = name,
            ui_meta = mapOf("hermes-bots" to JsonObject(mapOf("hidden" to JsonPrimitive(true)))),
        )

    @Test
    fun hiddenProfilesAreFilteredOut() {
        val state =
            ProfilesUiState(
                profiles = listOf(ProfileInfo(name = "default"), hidden("worker")),
                activeProfileName = "default",
            )
        assertEquals(listOf("default"), state.visibleProfiles.map { it.name })
        assertTrue(state.hasHiddenProfiles)
    }

    @Test
    fun theActiveProfileStaysVisibleWhileHidden() {
        val state =
            ProfilesUiState(
                profiles = listOf(ProfileInfo(name = "default"), hidden("worker")),
                activeProfileName = "worker",
            )
        assertEquals(listOf("default", "worker"), state.visibleProfiles.map { it.name })
    }

    @Test
    fun theEyeRevealsHiddenProfiles() {
        val state =
            ProfilesUiState(
                profiles = listOf(ProfileInfo(name = "default"), hidden("worker")),
                activeProfileName = "default",
                showHidden = true,
            )
        assertEquals(listOf("default", "worker"), state.visibleProfiles.map { it.name })
    }

    @Test
    fun noHiddenFlagMeansNoEye() {
        val state = ProfilesUiState(profiles = listOf(ProfileInfo(name = "default")))
        assertFalse(state.hasHiddenProfiles)
    }
}
