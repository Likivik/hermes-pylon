package com.m57.hermescontrol.ui.chat.fakes

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FixtureChatApiTest {
    private val api = FixtureChatApi.load()

    @Test
    fun `session list is sorted by last activity and paged`() =
        runBlocking {
            val first = requireNotNull(api.getSessions(limit = 100, offset = 0, order = "recent").body())
            assertEquals(55, first.total)
            assertEquals(55, first.sessions.size)
            assertTrue(
                first.sessions.zipWithNext().all { (a, b) ->
                    (a.last_active ?: a.started_at ?: 0.0) >= (b.last_active ?: b.started_at ?: 0.0)
                },
            )
            val second = requireNotNull(api.getSessions(limit = 10, offset = 10, order = "recent").body())
            assertEquals(10, second.sessions.size)
            assertEquals(10, second.offset)
            assertEquals(55, second.total)
            assertEquals(first.sessions[10].id, second.sessions.first().id)
        }

    @Test
    fun `session filters honour source and excludeSources`() =
        runBlocking {
            val all = requireNotNull(api.getSessions(limit = 100).body())
            val cronCount = all.sessions.count { it.source == "cron" }
            val noCron = requireNotNull(api.getSessions(limit = 100, excludeSources = "cron").body())
            assertEquals(55 - cronCount, noCron.total)
            assertTrue(noCron.sessions.none { it.source == "cron" })
            val telegram = requireNotNull(api.getSessions(limit = 100, source = "telegram").body())
            assertTrue(telegram.sessions.isNotEmpty())
            assertTrue(telegram.sessions.all { it.source == "telegram" })
        }

    @Test
    fun `single session lookup mirrors the snapshot and misses with 404`() =
        runBlocking {
            val listed = requireNotNull(api.getSessions(limit = 100).body()).sessions.first()
            val single = requireNotNull(api.getSession(listed.id).body())
            assertEquals(listed.id, single.id)
            assertEquals(listed.title, single.title)
            assertEquals(listed.message_count, single.message_count)
            assertEquals(listed.model, single.model)
            assertEquals(listed.last_active, single.last_active)
            val missing = api.getSession("no-such-session")
            assertEquals(404, missing.code)
            assertNull(missing.body())
        }

    @Test
    fun `latest paging returns the newest window and walks backwards without overlap`() =
        runBlocking {
            val session = requireNotNull(api.getSessions(limit = 100).body()).sessions.maxBy { it.message_count ?: 0 }
            val total = session.message_count!!
            val first =
                requireNotNull(api.getSessionMessages(session.id, limit = 10, offset = 0, order = "latest").body())
            assertEquals(total, first.pagination?.total)
            assertEquals(0, first.pagination?.offset)
            assertEquals(10, first.messages.size)
            assertEquals(total, first.messages.last().id)
            val second =
                requireNotNull(api.getSessionMessages(session.id, limit = 10, offset = 10, order = "latest").body())
            assertEquals(total - 10, second.messages.last().id)
            assertTrue(second.messages.all { it.id!! < first.messages.first().id!! })
            assertEquals(10, second.pagination?.offset)
        }

    @Test
    fun `default order pages from the oldest message`() =
        runBlocking {
            val session = requireNotNull(api.getSessions(limit = 100).body()).sessions.maxBy { it.message_count ?: 0 }
            val page = requireNotNull(api.getSessionMessages(session.id, limit = 5, offset = 0, order = null).body())
            assertEquals(listOf(1, 2, 3, 4, 5), page.messages.map { it.id })
        }

    @Test
    fun `synthetic transcript is real-shaped`() =
        runBlocking {
            val session =
                requireNotNull(api.getSessions(limit = 100).body()).sessions
                    .first { (it.message_count ?: 0) >= 100 && it.source == "telegram" }
            val body = requireNotNull(api.getSessionMessages(session.id, limit = 1000, offset = 0).body())
            val messages = body.messages
            assertEquals(session.message_count, messages.size)
            assertEquals("user", messages.first().role)
            assertEquals(setOf("user", "assistant", "tool"), messages.mapNotNull { it.role }.toSet())
            assertTrue(messages.filter { it.role == "tool" }.all { it.toolName != null && it.toolCallId != null })
            assertTrue(messages.filter { it.role == "assistant" }.any { it.reasoningText.isNotBlank() })
            assertTrue(messages.all { it.contentText.isNotBlank() })
            assertTrue(messages.all { it.messageUid != null })
            assertEquals(messages.size, messages.mapNotNull { it.messageUid }.toSet().size)
            val timestamps = messages.map { it.timestampText!!.toLong() }
            assertTrue(timestamps.zipWithNext().all { (a, b) -> a <= b })
        }

    @Test
    fun `tiny sessions still get a user prompt and a reply`() =
        runBlocking {
            val session = requireNotNull(api.getSessions(limit = 100).body()).sessions.minBy { it.message_count ?: 0 }
            val messages = requireNotNull(api.getSessionMessages(session.id).body()).messages
            assertEquals(session.message_count, messages.size)
            assertEquals(listOf("user", "assistant"), messages.map { it.role })
        }

    @Test
    fun `model info and options derive from the snapshot`() =
        runBlocking {
            val info = requireNotNull(api.getModelInfo().body())
            requireNotNull(info.model)
            val options = requireNotNull(api.getModelOptions().body())
            val models = options.providers.flatMap { it.models.orEmpty() }
            assertTrue(models.isNotEmpty())
            assertEquals(models.size, models.toSet().size)
        }
}
