package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.remote.generated.GetSessionDetailApiSessionsSessionIdGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionLatestDescendantApiSessionsSessionIdLatestDescendantGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionMessagesApiSessionsSessionIdMessagesGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionMutationSnapshotApiSessionsSessionIdMutationSnapshotGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionStatsApiSessionsStatsGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionsApiSessionsGetResponse
import com.m57.hermescontrol.data.remote.generated.SearchSessionsApiSessionsSearchGetResponse
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SessionsWireMappingTest {
    @Test
    fun list_response_maps_lenient_row_fields() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetSessionsApiSessionsGetResponse.serializer(),
                """
                {
                  "sessions": [{
                    "id": "session-1", "title": "Notes", "created_at": "2026-01-01T00:00:00Z",
                    "status": "active", "message_count": 4, "preview": "hello",
                    "started_at": 10.0, "last_active": 20.0, "source": "local",
                    "parent_session_id": "parent-1", "display_name": "Notes", "model": "m",
                    "_lineage_root_id": "root-1", "terminal_backend": "local",
                    "pinned": 1, "archived": 0, "auto_archived": 0, "hidden": 0,
                    "runtime_revision": 7, "runtime_generation": 2,
                    "unread": true, "is_active": true, "is_default_profile": true
                  }],
                  "total": 1, "limit": 20, "offset": 0, "storage": {"kind": "sqlite"}
                }
                """.trimIndent(),
            )

        val domain = wire.toDomain()

        assertEquals(1, domain.total)
        val row = domain.sessions.single()
        assertEquals("session-1", row.id)
        assertEquals("Notes", row.title)
        assertEquals("2026-01-01T00:00:00Z", row.created_at)
        assertEquals("active", row.status)
        assertEquals(4, row.message_count)
        assertEquals("root-1", row._lineage_root_id)
        assertEquals("local", row.terminal_backend)
        assertEquals("Notes", row.display_name)
        assertEquals("parent-1", row.parent_session_id)
        assertEquals(7, row.runtimeRevision)
        assertEquals(2, row.runtimeGeneration)
        assertEquals(true, row.pinned)
        assertEquals(JsonPrimitive(0), row.archived)
        assertEquals("sqlite", domain.storage?.jsonObject?.get("kind")?.let { (it as? JsonPrimitive)?.content })
    }

    @Test
    fun detail_response_maps_lenient_boolean_and_numeric_fields() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetSessionDetailApiSessionsSessionIdGetResponse.serializer(),
                """
                {"id":"session-2","title":"Detail","created_at":"2026-01-01T00:00:00Z","status":"active",
                 "message_count":9,"pinned":0,"archived":1,"runtime_revision":3,"runtime_generation":4,
                 "project_id":"proj-1","profile":"default","is_default_profile":true}
                """.trimIndent(),
            )

        val domain = wire.toDomain()

        assertEquals("session-2", domain.id)
        assertEquals("Detail", domain.title)
        assertEquals("2026-01-01T00:00:00Z", domain.created_at)
        assertEquals("active", domain.status)
        assertEquals(9, domain.message_count)
        assertEquals(false, domain.pinned)
        assertEquals(JsonPrimitive(1), domain.archived)
        assertEquals(3, domain.runtimeRevision)
        assertEquals(4, domain.runtimeGeneration)
        assertEquals("proj-1", domain.project_id)
    }

    @Test
    fun messages_response_maps_json_content_and_extra_fields() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetSessionMessagesApiSessionsSessionIdMessagesGetResponse.serializer(),
                """
                {"session_id":"s","profile":"default",
                 "messages":[{"id":5,"role":"assistant","content":{"text":"structured"},
                  "timestamp":"2026-01-01T00:00:00Z","reasoning":"because",
                  "reasoning_text":"legacy","display_kind":"thought",
                  "display_metadata":{"display_text":"Background Process Finished: verify"},"type":"message",
                  "tool_call_id":"c1","tool_name":"shell","message_uid":"uid-1"}],
                 "pagination":{"limit":50,"offset":0,"order":"latest","returned":1,
                  "total":10,"has_more":true,"next_cursor":"cursor-1"}}
                """.trimIndent(),
            )

        val domain = wire.toDomain()

        assertEquals("s", domain.session_id)
        val message = domain.messages.single()
        assertEquals(5, message.id)
        assertEquals("{\"text\":\"structured\"}", message.content)
        assertEquals("because", message.reasoning)
        assertEquals("legacy", message.legacyReasoningText)
        assertEquals("because", message.reasoningText)
        assertEquals("thought", message.displayKind)
        assertEquals(
            "Background Process Finished: verify",
            message.displayMetadata?.jsonObject?.get("display_text")?.jsonPrimitive?.content,
        )
        assertEquals("message", message.type)
        assertEquals("c1", message.toolCallId)
        assertEquals("shell", message.toolName)
        assertEquals("uid-1", message.messageUid)
        assertEquals("2026-01-01T00:00:00Z", message.timestampText)
        assertEquals(10, domain.pagination?.total)
        assertEquals(true, domain.pagination?.has_more)
        assertEquals("cursor-1", domain.pagination?.next_cursor)
    }

    @Test
    fun search_stats_latest_and_snapshot_map() {
        val search =
            HermesJson.instance.decodeFromString(
                SearchSessionsApiSessionsSearchGetResponse.serializer(),
                """
                {"results":[{"session_id":"s1","snippet":"hello","role":"user","source":"local",
                 "model":"m","session_started":12.5,"lineage_root":"root-1"}]}
                """.trimIndent(),
            )
        val stats =
            HermesJson.instance.decodeFromString(
                GetSessionStatsApiSessionsStatsGetResponse.serializer(),
                """
                {"total":5,"messages":30,"active_store":4,"archived":1,
                 "by_source":{"local":2,"telegram":3,"custom_source":1}}
                """.trimIndent(),
            )
        val latest =
            HermesJson.instance.decodeFromString(
                GetSessionLatestDescendantApiSessionsSessionIdLatestDescendantGetResponse.serializer(),
                """{"session_id":"s2","requested_session_id":"s1","path":["s1","s2"],"changed":true}""",
            )
        val snapshot =
            HermesJson.instance.decodeFromString(
                GetSessionMutationSnapshotApiSessionsSessionIdMutationSnapshotGetResponse.serializer(),
                """{"session_id":"s1","exists":true,"runtime_revision":4,"runtime_generation":2,"project_id":"p1"}""",
            )

        val searchDomain = search.toDomain()
        val result = searchDomain.results.single()
        assertEquals("s1", result.session_id)
        assertEquals("hello", result.snippet)
        assertEquals("root-1", result.lineage_root)
        val statsDomain = stats.toDomain()
        assertEquals(5, statsDomain.total)
        assertEquals(30, statsDomain.messages)
        assertEquals(4, statsDomain.active_store)
        assertEquals(mapOf("local" to 2, "telegram" to 3, "custom_source" to 1), statsDomain.by_source)
        val latestDomain = latest.toDomain()
        assertEquals("s2", latestDomain.session_id)
        assertEquals(listOf("s1", "s2"), latestDomain.path)
        assertTrue(latestDomain.changed == true)
        val snapshotDomain = snapshot.toDomain()
        assertEquals("s1", snapshotDomain.sessionId)
        assertEquals(4, snapshotDomain.runtimeRevision)
        assertEquals("p1", snapshotDomain.projectId)
    }

    @Test
    fun missing_required_wire_fields_fail_at_the_generated_boundary() {
        val json = HermesJson.instance
        assertFailsWith<SerializationException> {
            json.decodeFromString(GetSessionsApiSessionsGetResponse.serializer(), "{}")
        }
        assertFailsWith<SerializationException> {
            json.decodeFromString(
                GetSessionsApiSessionsGetResponse.serializer(),
                """{"sessions":[{"title":"no id"}]}""",
            )
        }
        assertFailsWith<SerializationException> {
            json.decodeFromString(GetSessionDetailApiSessionsSessionIdGetResponse.serializer(), "{}")
        }
        assertFailsWith<SerializationException> {
            json.decodeFromString(GetSessionMessagesApiSessionsSessionIdMessagesGetResponse.serializer(), "{}")
        }
    }

    @Test
    fun legacy_reasoning_field_maps_without_reasoning_field() {
        val wire =
            HermesJson.instance.decodeFromString(
                GetSessionMessagesApiSessionsSessionIdMessagesGetResponse.serializer(),
                """{"messages":[{"role":"assistant","content":"Answer","reasoning_text":"Legacy reason"}]}""",
            )

        assertEquals("Legacy reason", wire.toDomain().messages.single().reasoningText)
    }
}
