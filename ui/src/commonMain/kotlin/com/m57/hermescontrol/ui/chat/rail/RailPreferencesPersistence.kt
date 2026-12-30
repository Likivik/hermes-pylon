package com.m57.hermescontrol.ui.chat.rail

import com.m57.hermescontrol.data.local.PreferencesStore
import com.m57.hermescontrol.ui.chat.SessionPreferenceKeys

/**
 * Loads and saves the rail menu state per profile.
 *
 * Unset or malformed values fall back to defaults; a cleared filter removes its key instead of
 * persisting an empty string that would later read as a real value.
 */
fun loadRailPreferences(
    store: PreferencesStore,
    profile: String?,
): RailPreferences =
    RailPreferences(
        groupOrder =
            RailGroupOrder.fromWire(
                store.getString(SessionPreferenceKeys.railGroupOrder(profile)),
            ) ?: RailGroupOrder.RECENT,
        sessionOrder =
            RailSessionOrder.fromWire(store.getString(SessionPreferenceKeys.railSessionOrder(profile)))
                ?: RailSessionOrder.RECENT_ACTIVITY,
        pinnedOnly = store.getString(SessionPreferenceKeys.railPinnedOnly(profile)) == "true",
        source = store.getString(SessionPreferenceKeys.railSource(profile))?.takeIf { it.isNotBlank() },
        selectedProjects = store.getStringSet(SessionPreferenceKeys.railProjects(profile)).takeIf { it.isNotEmpty() },
    )

fun saveRailPreferences(
    store: PreferencesStore,
    profile: String?,
    preferences: RailPreferences,
) {
    store.putString(SessionPreferenceKeys.railGroupOrder(profile), preferences.groupOrder.wire)
    store.putString(SessionPreferenceKeys.railSessionOrder(profile), preferences.sessionOrder.wire)
    store.putString(SessionPreferenceKeys.railPinnedOnly(profile), preferences.pinnedOnly.toString())
    val sourceKey = SessionPreferenceKeys.railSource(profile)
    val source = preferences.source
    if (source == null) store.remove(sourceKey) else store.putString(sourceKey, source)
    val projectsKey = SessionPreferenceKeys.railProjects(profile)
    val selected = preferences.selectedProjects?.takeIf { it.isNotEmpty() }
    if (selected == null) store.remove(projectsKey) else store.putStringSet(projectsKey, selected)
}

fun loadRailOldExpanded(
    store: PreferencesStore,
    profile: String?,
): Set<String> = store.getStringSet(SessionPreferenceKeys.railOldExpanded(profile))

fun saveRailOldExpanded(
    store: PreferencesStore,
    profile: String?,
    projectIds: Set<String>,
) {
    val key = SessionPreferenceKeys.railOldExpanded(profile)
    if (projectIds.isEmpty()) store.remove(key) else store.putStringSet(key, projectIds)
}
