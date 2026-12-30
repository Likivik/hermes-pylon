package com.m57.hermescontrol.ui.chat

/**
 * Preference keys that must not leak across profiles.
 *
 * A session id is only meaningful inside the profile that owns it: one global `last_session` key
 * made the chat resume the previous profile's conversation after a switch.
 */
object SessionPreferenceKeys {
    const val LEGACY_LAST_SESSION: String = "last_session"

    /** The remembered session for [profile]; unset profiles fall back to the launch profile. */
    fun lastSession(profile: String?): String = "last_session_" + (profile?.takeIf { it.isNotBlank() } ?: "default")

    /** Per-profile project rail expansion toggles; server data is never persisted here. */
    fun railExpanded(profile: String?): String = "rail_expanded_" + (profile?.takeIf { it.isNotBlank() } ?: "default")

    /** Per-profile rail sort/filter preferences (menu state only; never server data). */
    fun railGroupOrder(profile: String?): String =
        "rail_group_order_" + (profile?.takeIf { it.isNotBlank() } ?: "default")

    fun railSessionOrder(profile: String?): String =
        "rail_session_order_" + (
            profile?.takeIf {
                it.isNotBlank()
            } ?: "default"
        )

    fun railPinnedOnly(profile: String?): String =
        "rail_pinned_only_" + (profile?.takeIf { it.isNotBlank() } ?: "default")

    fun railSource(profile: String?): String = "rail_source_" + (profile?.takeIf { it.isNotBlank() } ?: "default")

    fun railProjects(profile: String?): String = "rail_projects_" + (profile?.takeIf { it.isNotBlank() } ?: "default")

    fun railOldExpanded(profile: String?): String =
        "rail_old_expanded_" + (
            profile?.takeIf {
                it.isNotBlank()
            } ?: "default"
        )
}
