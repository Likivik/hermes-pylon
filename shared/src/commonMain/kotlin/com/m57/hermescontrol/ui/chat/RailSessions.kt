package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.ui.sessions.AUTOMATION_SOURCE

/**
 * `cron.scheduler` mints a durable run id per tick: `cron_{job_id}_{YYYYMMDD_HHMMSS}`.
 * The timestamp suffix guarantees one session per run, so a job firing every twenty
 * minutes alone produces 36 a workday — which is why cron runs are kept out of the chat rail entirely and reachable
 * only from History → Automations.
 */
private val CRON_RUN_ID = Regex("^cron_.+_[0-9]{8}_[0-9]{6}$")

/**
 * True when a session is a cron run. Prefers the server's own `source`; falls back to the
 * documented run-id shape for payloads that omit it. Never infer this from a title.
 */
val SessionUi.isAutomation: Boolean
    get() = source == AUTOMATION_SOURCE || CRON_RUN_ID.matches(id)

/**
 * Maps one `GET /api/sessions` row — the rail's real source.
 *
 * REST carries `last_active`, the gateway's own activity timestamp, which the
 * `session.list` RPC drops. `started_at` is a lower bound on the same value, so it is
 * the fallback for rows that predate the heartbeat — never the primary.
 */
fun railSessionOf(info: SessionInfo): SessionUi? {
    if (info.id.isEmpty()) return null
    return SessionUi(
        id = info.id,
        title = info.title?.takeIf { it.isNotBlank() } ?: "Untitled",
        messageCount = info.message_count ?: 0,
        lastActive = (info.last_active ?: info.started_at)?.toLong() ?: 0L,
        source = info.source,
    )
}

/** The rail's rows: every conversation, no cron runs, in the order the server sent. */
fun railSessionsOf(rows: List<SessionInfo>): List<SessionUi> =
    rows.mapNotNull(::railSessionOf).filterNot { it.isAutomation }
