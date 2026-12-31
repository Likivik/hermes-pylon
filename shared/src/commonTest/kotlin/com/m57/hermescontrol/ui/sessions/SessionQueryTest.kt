package com.m57.hermescontrol.ui.sessions

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SessionQueryTest {
    private val filters =
        SessionFilters(
            profile = " work ",
            cwdPrefix = " /repo ",
            minMessages = 3,
            sources = listOf("telegram", "web"),
            excludedSources = listOf("cli"),
        )

    @Test
    fun `sessions default excludes archived and cron`() {
        val query = buildSessionListQuery(HistorySection.CONVERSATIONS, SessionSort.RECENT, SessionFilters(), 50, 0)
        assertEquals(
            SessionListQuery(
                limit = 50,
                offset = 0,
                order = "recent",
                source = null,
                sources = null,
                excludeSources = "cron",
                archived = "exclude",
                minMessages = null,
                cwdPrefix = null,
                profile = null,
            ),
            query,
        )
    }

    @Test
    fun `created sort and every filter reach the query`() {
        val query = buildSessionListQuery(HistorySection.CONVERSATIONS, SessionSort.CREATED, filters, 20, 40)
        assertEquals("created", query.order)
        assertNull(query.source)
        assertEquals("telegram,web", query.sources)
        assertEquals("cli,cron", query.excludeSources)
        assertEquals("exclude", query.archived)
        assertEquals(3, query.minMessages)
        assertEquals("/repo", query.cwdPrefix)
        assertEquals("work", query.profile)
        assertEquals(40, query.offset)
    }

    @Test
    fun `cron tab fixes source and ignores user source filters`() {
        val query = buildSessionListQuery(HistorySection.AUTOMATIONS, SessionSort.RECENT, filters, 50, 0)
        assertEquals("cron", query.source)
        assertNull(query.sources)
        assertNull(query.excludeSources)
        assertEquals("exclude", query.archived)
        assertEquals("/repo", query.cwdPrefix)
        assertEquals(3, query.minMessages)
    }

    @Test
    fun `archived tab asks only for archived rows and allows source filters`() {
        val query = buildSessionListQuery(HistorySection.ARCHIVED, SessionSort.CREATED, filters, 50, 0)
        assertEquals("only", query.archived)
        assertEquals("telegram,web", query.sources)
        assertEquals("cli", query.excludeSources)
    }

    @Test
    fun `active chips omit tab baselines and hide source chips on cron`() {
        assertTrue(activeFilterChips(HistorySection.CONVERSATIONS, SessionFilters()).isEmpty())
        val chips = activeFilterChips(HistorySection.CONVERSATIONS, filters)
        assertEquals(
            listOf(
                SessionFilterKind.SOURCE to "telegram",
                SessionFilterKind.SOURCE to "web",
                SessionFilterKind.EXCLUDED_SOURCE to "cli",
                SessionFilterKind.PROFILE to "work",
                SessionFilterKind.CWD_PREFIX to "/repo",
                SessionFilterKind.MIN_MESSAGES to "3",
            ),
            chips.map { it.kind to it.value },
        )
        assertEquals(
            listOf(SessionFilterKind.PROFILE, SessionFilterKind.CWD_PREFIX, SessionFilterKind.MIN_MESSAGES),
            activeFilterChips(HistorySection.AUTOMATIONS, filters).map { it.kind },
        )
    }

    @Test
    fun `view preferences round trip and keys are profile scoped`() {
        val prefs = SessionViewPreferences(HistorySection.ARCHIVED, SessionSort.CREATED, filters)
        assertEquals(prefs, decodeSessionViewPreferences(encodeSessionViewPreferences(prefs)))
        assertEquals("sessions.view.profile-a", sessionViewPreferencesKey(" profile-a "))
        assertEquals("sessions.view.default", sessionViewPreferencesKey(null))
        assertNull(decodeSessionViewPreferences("garbage"))
    }
}
