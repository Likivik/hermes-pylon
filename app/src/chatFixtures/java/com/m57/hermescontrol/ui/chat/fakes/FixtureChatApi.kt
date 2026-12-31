package com.m57.hermescontrol.ui.chat.fakes

import com.m57.hermescontrol.data.model.ModelInfoResponse
import com.m57.hermescontrol.data.model.ModelOptionsResponse
import com.m57.hermescontrol.data.model.ModelProvider
import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionListResponse
import com.m57.hermescontrol.data.model.SessionMessage
import com.m57.hermescontrol.data.model.SessionMessagePagination
import com.m57.hermescontrol.data.model.SessionMessagesResponse
import com.m57.hermescontrol.data.model.SessionMutationSnapshot
import com.m57.hermescontrol.data.model.SessionRenameRequest
import com.m57.hermescontrol.data.remote.ChatApi
import com.m57.hermescontrol.data.remote.GatewayResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

/**
 * A [ChatApi] backed by the sanitized session snapshot exported by `tools/snapshot-sessions.py`.
 *
 * The snapshot carries session rows only: no prompts, message bodies or identifiers from the live
 * gateway. Session listing, lookup, model info and options come straight from those rows; message
 * pages are synthesized from each row's `message_count`, `tool_call_count` and activity window so
 * the transcript has real gateway *shape* (user/assistant/tool turns, reasoning, tool call ids,
 * epoch timestamps, latest-window paging) without shipping a single recorded message.
 */
class FixtureChatApi private constructor(
    private val snapshot: FixtureSnapshot,
) : ChatApi {
    /** Id of the most recently active non-automation session; the preview opens it. */
    val firstSessionId: String
        get() =
            snapshot.sessions
                .filter { it.source != "cron" }
                .maxByOrNull { it.lastActivityAt ?: it.startedAt ?: 0.0 }
                ?.id
                ?: error("fixture snapshot has no non-automation sessions")

    override suspend fun getSessions(
        limit: Int,
        offset: Int,
        order: String,
        source: String?,
        sources: String?,
        excludeSources: String?,
        profile: String?,
        archived: String?,
        minMessages: Int?,
        cwdPrefix: String?,
    ): GatewayResponse<SessionListResponse> {
        val included = splitSources(source) + splitSources(sources)
        val excluded = splitSources(excludeSources)
        val wantArchived = archived?.lowercase()
        val rows =
            snapshot.sessions
                .filter { row ->
                    (included.isEmpty() || row.source in included) &&
                        row.source !in excluded &&
                        when (wantArchived) {
                            "only" -> false
                            else -> true
                        } &&
                        (minMessages == null || row.messageCount >= minMessages)
                }.sortedWith(
                    if (order == "oldest") {
                        compareBy({ it.lastActivityAt ?: it.startedAt ?: 0.0 }, { it.id })
                    } else {
                        compareByDescending<FixtureSession> { it.lastActivityAt ?: it.startedAt ?: 0.0 }
                            .thenByDescending { it.id }
                    },
                )
        val safeLimit = limit.coerceAtLeast(0)
        val safeOffset = offset.coerceAtLeast(0)
        val page = rows.drop(safeOffset).take(safeLimit)
        return GatewayResponse.success(
            SessionListResponse(
                sessions = page.map { it.toSessionInfo() },
                total = rows.size,
                limit = safeLimit,
                offset = safeOffset,
            ),
        )
    }

    override suspend fun getSession(sessionId: String): GatewayResponse<SessionInfo> {
        val row =
            snapshot.sessions.find { it.id == sessionId }
                ?: return GatewayResponse.error(404, "session not found: $sessionId")
        return GatewayResponse.success(row.toSessionInfo())
    }

    override suspend fun getSessionMutationSnapshot(
        sessionId: String,
        profile: String?,
    ): GatewayResponse<SessionMutationSnapshot> {
        val row =
            snapshot.sessions.find { it.id == sessionId }
                ?: return GatewayResponse.error(404, "session not found: $sessionId")
        return GatewayResponse.success(
            SessionMutationSnapshot(
                sessionId = row.id,
                exists = true,
                runtimeRevision = 0,
                runtimeGeneration = 0,
            ),
        )
    }

    override suspend fun renameSession(
        sessionId: String,
        body: SessionRenameRequest,
    ): GatewayResponse<Unit> = GatewayResponse.success(Unit)

    override suspend fun getSessionMessages(
        sessionId: String,
        limit: Int?,
        offset: Int,
        includeCompacted: Boolean?,
        order: String?,
    ): GatewayResponse<SessionMessagesResponse> {
        val row =
            snapshot.sessions.find { it.id == sessionId }
                ?: return GatewayResponse.error(404, "session not found: $sessionId")
        val transcript = transcript(row)
        val safeOffset = offset.coerceAtLeast(0)
        val safeLimit = limit?.coerceAtLeast(0)
        val window =
            if (order.equals("latest", ignoreCase = true)) {
                val end = (transcript.size - safeOffset).coerceIn(0, transcript.size)
                val start = if (safeLimit == null) 0 else (end - safeLimit).coerceAtLeast(0)
                transcript.subList(start, end)
            } else {
                val start = safeOffset.coerceAtMost(transcript.size)
                val end = if (safeLimit == null) transcript.size else (start + safeLimit).coerceAtMost(transcript.size)
                transcript.subList(start, end)
            }
        return GatewayResponse.success(
            SessionMessagesResponse(
                messages = window,
                pagination =
                    SessionMessagePagination(
                        limit = safeLimit,
                        offset = safeOffset,
                        order = order,
                        returned = window.size,
                        total = transcript.size,
                    ),
            ),
        )
    }

    override suspend fun getModelInfo(): GatewayResponse<ModelInfoResponse> {
        val models = snapshot.sessions.mapNotNull { it.model }
        val mostUsed = models.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        return GatewayResponse.success(
            ModelInfoResponse(
                model = mostUsed,
                provider = PROVIDER_SLUG,
                effectiveContextLength = EFFECTIVE_CONTEXT_LENGTH,
            ),
        )
    }

    override suspend fun getModelOptions(
        refresh: Boolean,
        includeUnconfigured: Boolean,
    ): GatewayResponse<ModelOptionsResponse> {
        val models = snapshot.sessions.mapNotNull { it.model }.distinct().sorted()
        return GatewayResponse.success(
            ModelOptionsResponse(
                providers =
                    listOf(
                        ModelProvider(
                            slug = PROVIDER_SLUG,
                            name = "Fixture snapshot",
                            is_current = true,
                            models = models,
                            total_models = models.size,
                            source = "fixtures",
                            authenticated = true,
                        ),
                    ),
            ),
        )
    }

    private fun transcript(session: FixtureSession): List<SessionMessage> {
        val count = session.messageCount.coerceAtLeast(0)
        if (count == 0) return emptyList()
        val start = session.startedAt ?: 0.0
        val end = session.lastActivityAt ?: (start + count)
        val step = if (count > 1) (end - start).coerceAtLeast(0.0) / (count - 1) else 0.0
        val toolCount = session.toolCallCount.coerceIn(0, count - 1)
        val toolEvery = if (toolCount > 0) (count / toolCount).coerceAtLeast(1) else Int.MAX_VALUE
        var toolsLeft = toolCount
        var turnsSinceTool = 0
        var assistantJustSpoke = false
        var lastRole = "assistant"
        var turn = 0
        return List(count) { index ->
            val role =
                when {
                    index == 0 -> "user"
                    toolsLeft > 0 && assistantJustSpoke && turnsSinceTool >= toolEvery -> {
                        toolsLeft--
                        turnsSinceTool = 0
                        assistantJustSpoke = false
                        "tool"
                    }
                    lastRole == "user" -> {
                        assistantJustSpoke = true
                        turnsSinceTool++
                        "assistant"
                    }
                    else -> {
                        assistantJustSpoke = false
                        "user"
                    }
                }
            if (role == "user") turn++
            lastRole = role
            val timestamp = (start + step * index).toLong().toString()
            val toolIndex = (index + session.id.hashCode()).mod(TOOL_NAMES.size)
            SessionMessage(
                id = index + 1,
                role = role,
                content = contentFor(role, turn),
                timestamp = JsonPrimitive(timestamp),
                type = if (role == "tool") "tool_execution" else null,
                toolCallId = if (role == "tool") "fixture-call-${session.id.take(8)}-$index" else null,
                toolName = if (role == "tool") TOOL_NAMES[toolIndex] else null,
                reasoning =
                    if (role == "assistant" && turn % 2 == 0) {
                        "Fixture reasoning $turn: transcript shape mirrored from gateway rows."
                    } else {
                        null
                    },
                messageUid = "fixture-${session.id.take(16)}-$index",
            )
        }
    }

    private fun contentFor(
        role: String,
        turn: Int,
    ): String =
        when (role) {
            "user" -> "Fixture prompt $turn: review the snapshot state for this session."
            "tool" -> "Fixture tool result $turn: placeholder output, no recorded content."
            else -> "Fixture reply $turn: synthesized from snapshot metadata; no recorded message text is stored."
        }

    private fun splitSources(raw: String?): Set<String> =
        raw.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    internal fun FixtureSession.toSessionInfo(): SessionInfo =
        SessionInfo(
            id = id,
            title = title,
            started_at = startedAt,
            message_count = messageCount,
            last_active = lastActivityAt,
            source = source,
            parent_session_id = parentSessionId,
            model = model,
        )

    /** Snapshot rows for the sessions-screen fixture adapter; same data the chat preview serves. */
    internal val rows: List<FixtureSession>
        get() = snapshot.sessions

    companion object {
        private const val RESOURCE = "fixtures/sessions.snapshot.json"
        private const val PROVIDER_SLUG = "fixture"
        private const val EFFECTIVE_CONTEXT_LENGTH = 200_000L
        private val TOOL_NAMES = listOf("terminal", "read_file", "search_files", "todo_list")
        private val FixtureJson = Json { ignoreUnknownKeys = true }

        /** Reads the bundled snapshot from the classpath. */
        fun load(): FixtureChatApi {
            val stream =
                FixtureChatApi::class.java.classLoader?.getResourceAsStream(RESOURCE)
                    ?: error("Missing fixture resource $RESOURCE on the classpath")
            val text = stream.use { bytes -> bytes.readBytes().decodeToString() }
            return fromJson(text)
        }

        /** Parses a snapshot document directly; used by tests and tools. */
        fun fromJson(json: String): FixtureChatApi {
            val root = FixtureJson.parseToJsonElement(json).jsonObject
            val rows =
                (root["sessions"] as? JsonArray).orEmpty().map { element ->
                    val row = element.jsonObject
                    FixtureSession(
                        id = row.string("id").orEmpty(),
                        source = row.string("source"),
                        title = row.string("title"),
                        model = row.string("model"),
                        parentSessionId = row.string("parent_session_id"),
                        startedAt = row.number("started_at"),
                        lastActivityAt = row.number("last_activity_at"),
                        messageCount = row.number("message_count")?.toInt() ?: 0,
                        toolCallCount = row.number("tool_call_count")?.toInt() ?: 0,
                        fixtureBucket = row.string("fixture_bucket"),
                        fixtureTags =
                            (row["fixture_tags"] as? JsonArray).orEmpty().mapNotNull { tag ->
                                (tag as? JsonPrimitive)?.contentOrNull
                            },
                    )
                }.filter { it.id.isNotEmpty() }
            return FixtureChatApi(FixtureSnapshot(rows))
        }

        private fun JsonObject.string(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull

        private fun JsonObject.number(key: String): Double? =
            (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.doubleOrNull
    }
}

internal data class FixtureSnapshot(
    val sessions: List<FixtureSession>,
)

internal data class FixtureSession(
    val id: String,
    val source: String? = null,
    val title: String? = null,
    val model: String? = null,
    val parentSessionId: String? = null,
    val startedAt: Double? = null,
    val lastActivityAt: Double? = null,
    val messageCount: Int = 0,
    val toolCallCount: Int = 0,
    val fixtureBucket: String? = null,
    val fixtureTags: List<String> = emptyList(),
    val archived: Boolean = false,
    val cwd: String? = null,
)
