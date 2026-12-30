package com.m57.hermescontrol.ui.chat.rail

import com.m57.hermescontrol.data.local.InMemoryPreferencesStore
import com.m57.hermescontrol.ui.chat.SessionPreferenceKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RailPreferencesPersistenceTest {
    @Test
    fun `unset preferences are the defaults`() {
        val store = InMemoryPreferencesStore()

        val prefs = loadRailPreferences(store, "default")

        assertEquals(RailPreferences(), prefs)
        assertTrue(loadRailOldExpanded(store, "default").isEmpty())
    }

    @Test
    fun `sort filter and project selection round trip per profile`() {
        val store = InMemoryPreferencesStore()
        val prefs =
            RailPreferences(
                groupOrder = RailGroupOrder.NAME,
                sessionOrder = RailSessionOrder.CREATED,
                pinnedOnly = true,
                source = "telegram",
                selectedProjects = setOf("p-1", UNGROUPED_PROJECT_ID),
            )

        saveRailPreferences(store, "work", prefs)

        assertEquals(prefs, loadRailPreferences(store, "work"))
        assertEquals(RailPreferences(), loadRailPreferences(store, "personal"))
        assertEquals("telegram", store.getString(SessionPreferenceKeys.railSource("work")))
        assertEquals("true", store.getString(SessionPreferenceKeys.railPinnedOnly("work")))
    }

    @Test
    fun `clearing a filter removes its stored key instead of persisting an empty value`() {
        val store = InMemoryPreferencesStore()
        saveRailPreferences(
            store,
            "default",
            RailPreferences(source = "telegram", selectedProjects = setOf("p-1")),
        )
        saveRailPreferences(store, "default", RailPreferences())

        assertEquals(RailPreferences(), loadRailPreferences(store, "default"))
        assertEquals(null, store.getString(SessionPreferenceKeys.railSource("default")))
        assertTrue(SessionPreferenceKeys.railProjects("default") !in store.allStrings().keys)
    }

    @Test
    fun `malformed stored values fall back to defaults`() {
        val store = InMemoryPreferencesStore()
        store.putString(SessionPreferenceKeys.railGroupOrder("default"), "nonsense")
        store.putString(SessionPreferenceKeys.railSessionOrder("default"), "")
        store.putString(SessionPreferenceKeys.railPinnedOnly("default"), "maybe")

        val prefs = loadRailPreferences(store, "default")

        assertEquals(RailGroupOrder.RECENT, prefs.groupOrder)
        assertEquals(RailSessionOrder.RECENT_ACTIVITY, prefs.sessionOrder)
        assertEquals(false, prefs.pinnedOnly)
    }

    @Test
    fun `old section expansion persists per profile`() {
        val store = InMemoryPreferencesStore()

        saveRailOldExpanded(store, "work", setOf("p-1", "home"))

        assertEquals(setOf("p-1", "home"), loadRailOldExpanded(store, "work"))
        assertTrue(loadRailOldExpanded(store, "personal").isEmpty())
    }
}
