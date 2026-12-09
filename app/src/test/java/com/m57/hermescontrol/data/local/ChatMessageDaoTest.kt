package com.m57.hermescontrol.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * Tests for [ChatMessageDao] against a real in-memory Room database.
 *
 * These used to run against a mocked DAO that answered with whatever the test had just
 * stubbed, so they asserted mockk rather than SQL. A real database means the ordering, the
 * upsert-replaces-on-conflict behaviour and the nullable columns are the ones Room actually
 * produces — and nothing here touches the process-wide singleton.
 */
@ExtendWith(RobolectricExtension::class)
class ChatMessageDaoTest {
    private lateinit var db: HermesDatabase
    private lateinit var dao: ChatMessageDao

    @BeforeEach
    fun setUp() {
        db =
            Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                HermesDatabase::class.java,
            ).allowMainThreadQueries().build()
        dao = db.chatMessageDao()
    }

    @AfterEach
    fun tearDown() {
        db.close()
    }

    private fun message(
        id: String,
        sessionId: String = "session-a",
        role: String = "user",
        content: String = "Hello",
        timestamp: Long = 1000L,
        toolName: String? = null,
        toolStatus: String? = null,
        isStreaming: Boolean = false,
    ) = ChatMessageEntity(
        id = id,
        sessionId = sessionId,
        role = role,
        content = content,
        timestamp = timestamp,
        toolName = toolName,
        toolStatus = toolStatus,
        isStreaming = isStreaming,
    )

    @Test
    fun `upsert then read returns the stored row`() =
        runTest {
            dao.upsert(message("msg-1"))

            val stored = dao.getMessagesForSession("session-a")
            assertEquals(1, stored.size)
            assertEquals("msg-1", stored[0].id)
            assertEquals("user", stored[0].role)
            assertEquals("Hello", stored[0].content)
        }

    @Test
    fun `upsert with an existing id replaces the row`() =
        runTest {
            dao.upsert(message("msg-1"))
            dao.upsert(message("msg-1", role = "assistant", content = "Hello World!", timestamp = 2000L))

            val stored = dao.getMessagesForSession("session-a")
            assertEquals(1, stored.size)
            assertEquals("assistant", stored[0].role)
            assertEquals("Hello World!", stored[0].content)
        }

    @Test
    fun `session without rows is empty`() =
        runTest {
            assertTrue(dao.getMessagesForSession("nonexistent-session").isEmpty())
        }

    @Test
    fun `messages come back ordered by timestamp`() =
        runTest {
            dao.upsert(message("msg-1", role = "assistant", content = "Third", timestamp = 3000L))
            dao.upsert(message("msg-2", content = "First", timestamp = 1000L))
            dao.upsert(message("msg-3", role = "assistant", content = "Second", timestamp = 2000L))

            val stored = dao.getMessagesForSession("session-a")
            assertEquals(listOf("First", "Second", "Third"), stored.map { it.content })
        }

    @Test
    fun `sessions do not see each other`() =
        runTest {
            dao.upsert(message("a-1", sessionId = "session-a", content = "Hello from A"))
            dao.upsert(message("b-1", sessionId = "session-b", content = "Hello from B", timestamp = 2000L))

            assertEquals(listOf("Hello from A"), dao.getMessagesForSession("session-a").map { it.content })
            assertEquals(listOf("Hello from B"), dao.getMessagesForSession("session-b").map { it.content })
        }

    @Test
    fun `tool columns survive a round trip`() =
        runTest {
            dao.upsert(
                message(
                    id = "msg-tool-1",
                    role = "tool",
                    content = """{"result": "42"}""",
                    timestamp = 5000L,
                    toolName = "calculator",
                    toolStatus = "completed",
                ),
            )

            val stored = dao.getMessagesForSession("session-a").single()
            assertEquals("calculator", stored.toolName)
            assertEquals("completed", stored.toolStatus)
        }

    @Test
    fun `absent tool columns read back as null`() =
        runTest {
            dao.upsert(message("msg-no-tool", content = "plain message", timestamp = 6000L))

            val stored = dao.getMessagesForSession("session-a").single()
            assertNull(stored.toolName)
            assertNull(stored.toolStatus)
        }

    @Test
    fun `streaming flag survives a round trip`() =
        runTest {
            dao.upsert(
                message(
                    "msg-streaming",
                    role = "assistant",
                    content = "partial...",
                    timestamp = 7000L,
                    isStreaming = true,
                ),
            )

            assertTrue(dao.getMessagesForSession("session-a").single().isStreaming)
        }

    @Test
    fun `upsertAll stores the whole batch in timestamp order`() =
        runTest {
            val batch =
                (1..10).map { i ->
                    message(
                        id = "batch-msg-$i",
                        sessionId = "session-batch",
                        role = if (i % 2 == 0) "assistant" else "user",
                        content = "Message $i",
                        timestamp = i * 1000L,
                    )
                }
            dao.upsertAll(batch)

            val stored = dao.getMessagesForSession("session-batch")
            assertEquals(10, stored.size)
            assertEquals("Message 1", stored[0].content)
            assertEquals("Message 10", stored[9].content)
        }
}
