package com.m57.hermescontrol.ui.chat

/**
 * Where the incoming rows go relative to the rows already on screen.
 *
 * The placement is a property of the *request*: a refresh replaces the transcript, an older page goes in
 * front, a sync adds to the end. It is not a property of the matching, which is the same in all three
 * cases. Keeping the two apart is the point of this file — before it, each call site carried its own copy
 * of both, and five different notions of "the same message" grew out of that.
 */
enum class MergePlacement {
    /** The incoming page is the transcript: a refresh. Unmatched held rows survive only when the caller says so. */
    Replace,

    /** The incoming page is older than everything held: a "load older" read. */
    PrependOlder,

    /** The incoming rows are the newest ones: an incremental sync. */
    AppendNewer,
}

/**
 * What a join produced: the transcript, and the incoming rows it had never seen.
 *
 * [added] is what a caller persists or paging counts; [messages] is what the reader sees. They differ by
 * the seam the request deliberately re-read — those rows are on screen already, so they are part of the
 * transcript but not new.
 */
class MergeResult(
    val messages: List<ChatMessage>,
    val added: List<ChatMessage>,
)

/**
 * The one place two reads of the same transcript are joined.
 *
 * ## The cascade
 *
 * Two rows are the same message when, in this order:
 *
 * 1. **id.** `message_uid` when the store sent one, the content fingerprint otherwise. The only branch
 *    that survives a change of content, which is why it goes first.
 * 2. **tool call id.** A tool row keeps its `toolCallId` while its content changes from running to
 *    completed, so content can never join those two reads.
 * 3. **scope and content, when unique on both sides.** The upstream doctrine applied literally: never
 *    cite a `messages_read` id across reads, cite content hash or scope instead
 *    (`docs/message-identity-doctrine.md`). The uniqueness requirement is ours — the doctrine says content
 *    substitutes for identity, not that two identical messages are one, and two "ok" replies in one
 *    session are not.
 * 4. **attachment enrichment.** The gateway rewrites a sent user message by appending `@image:` lines. The
 *    local row is that message before enrichment; comparing content alone would show it twice.
 * 5. **a legacy tool row with no call id**, when its name is unique on both sides. Nothing else can tell
 *    those apart, and refusing to join them duplicates every pre-call-id tool.
 *
 * Branch 3 uses [messageRowSeamKey] — scope, role, content — deliberately not [messageRowFingerprint],
 * which carries a timestamp the mapper may synthesise per read. A join built on that can never match, which
 * is why the seam check that used it was never reachable in production.
 *
 * ## What it does not do
 *
 * It does not collapse the store's byte-identical repeats. That is [collapseDuplicateRows], asked inside
 * one ingest batch about a different question, and it stays where it is.
 */

object TranscriptMerge {
    /**
     * Joins [incoming] into [held].
     *
     * A held row that matches an incoming row is replaced **in place** by the incoming row: the position is
     * the reader's, the content is the server's. Unmatched incoming rows are placed according to
     * [placement]. Unmatched held rows survive only when [retainUnmatchedHeld] says so, which is how a
     * refresh keeps what arrived while it was in flight.
     */
    fun join(
        sessionId: String,
        held: List<ChatMessage>,
        incoming: List<ChatMessage>,
        placement: MergePlacement,
        overlap: Int = 0,
        retainUnmatchedHeld: (ChatMessage) -> Boolean = { true },
    ): List<ChatMessage> = joinReporting(sessionId, held, incoming, placement, overlap, retainUnmatchedHeld).messages

    /** Same join, reporting which incoming rows were new. */
    fun joinReporting(
        sessionId: String,
        held: List<ChatMessage>,
        incoming: List<ChatMessage>,
        placement: MergePlacement,
        overlap: Int = 0,
        retainUnmatchedHeld: (ChatMessage) -> Boolean = { true },
    ): MergeResult {
        if (incoming.isEmpty()) return MergeResult(held.filter(retainUnmatchedHeld), emptyList())
        if (held.isEmpty()) return MergeResult(incoming, incoming)

        // Rows the request deliberately re-read at the seam. Only those may join a stored row by content:
        // anywhere else, two identical messages are two messages.
        val boundaryIds =
            when (placement) {
                MergePlacement.Replace -> emptySet()
                MergePlacement.PrependOlder -> incoming.takeLast(overlap.coerceAtLeast(0)).mapTo(HashSet()) { it.id }
                MergePlacement.AppendNewer -> incoming.take(overlap.coerceAtLeast(0)).mapTo(HashSet()) { it.id }
            }
        val matcher = Matcher(sessionId, held, incoming, boundaryIds)
        val joined = held.mapIndexed { index, row -> matcher.matchFor(index, row) ?: row }
        val survivors = held.filterIndexed { index, row -> !matcher.isMatched(index) && retainUnmatchedHeld(row) }
        val fresh = incoming.filterNot(matcher::isConsumed)
        val messages =
            when (placement) {
                MergePlacement.Replace -> incoming + survivors
                MergePlacement.PrependOlder -> fresh + joined
                MergePlacement.AppendNewer -> joined + fresh
            }
        return MergeResult(messages, fresh)
    }

    /** The cascade, plus the bookkeeping that makes "unique on both sides" answerable. */
    private class Matcher(
        private val sessionId: String,
        held: List<ChatMessage>,
        incoming: List<ChatMessage>,
        private val boundaryIds: Set<String>,
    ) {
        private val consumed = HashSet<String>(incoming.size)
        private val matchedHeldIndexes = HashSet<Int>(held.size)
        private val incomingById = incoming.associateBy { it.id }
        private val incomingByKey = incoming.groupBy { messageRowSeamKey(sessionId, it) }
        private val heldByKey = held.groupBy { messageRowSeamKey(sessionId, it) }
        private val heldToolCounts =
            held.filter { it.role == MessageRole.TOOL && it.toolName != null }.groupingBy { it.toolName }.eachCount()
        private val incomingToolCounts =
            incoming
                .filter { it.role == MessageRole.TOOL && it.toolName != null }
                .groupingBy { it.toolName }
                .eachCount()

        fun isConsumed(message: ChatMessage) = message.id in consumed

        fun isMatched(index: Int) = index in matchedHeldIndexes

        /** Returns the incoming row that is the same message as [row], and records that both were used. */
        fun matchFor(
            index: Int,
            row: ChatMessage,
        ): ChatMessage? {
            val match = find(row) ?: return null
            consumed += match.id
            matchedHeldIndexes += index
            return match
        }

        /**
         * Whether content is enough to call these two rows one.
         *
         * Two cases only. An optimistic row meeting its stored copy — the user's own send, which has no
         * server identity until the store answers. Or two **stored** rows inside the window the request
         * re-read on purpose, which is what a page boundary is. Everywhere else, identical content is two
         * messages that happen to say the same thing, and joining them would lose one.
         */
        private fun canJoinByContent(
            heldRow: ChatMessage,
            incomingRow: ChatMessage,
        ): Boolean {
            val heldLocal = heldRow.origin is MessageOrigin.Local
            val incomingLocal = incomingRow.origin is MessageOrigin.Local
            if (heldLocal != incomingLocal) return true
            return incomingRow.id in boundaryIds
        }

        private fun find(row: ChatMessage): ChatMessage? {
            incomingById[row.id]?.takeIf { !isConsumed(it) }?.let { return it }

            if (row.toolCallId != null) {
                val byCallId =
                    incomingById.values.firstOrNull {
                        !isConsumed(it) && it.role == row.role && it.toolCallId == row.toolCallId
                    }
                if (byCallId != null) return byCallId
            }

            val key = messageRowSeamKey(sessionId, row)
            if (heldByKey[key]?.size == 1) {
                val byContent = incomingByKey[key]?.singleOrNull()?.takeIf { !isConsumed(it) }
                if (byContent != null && canJoinByContent(row, byContent)) return byContent
            }

            val byEnrichment =
                incomingById.values.filter { !isConsumed(it) && isAttachmentEnrichmentOf(row, it) }.singleOrNull()
            if (byEnrichment != null) return byEnrichment

            // A sent message with no text at all is identified by its attachment, and the copy the store
            // answers with has no other handle either. Order is the only thing left, so take the next
            // unconsumed one — the two reads are of the same session in the same order.
            if (isAttachmentOnly(row)) {
                val byOrder = incomingById.values.firstOrNull { !isConsumed(it) && isAttachmentOnly(it) }
                if (byOrder != null) return byOrder
            }

            if (row.role == MessageRole.TOOL && row.toolCallId == null && row.toolName != null) {
                val uniqueName = heldToolCounts[row.toolName] == 1 && incomingToolCounts[row.toolName] == 1
                if (uniqueName) {
                    val byLegacyName =
                        incomingById.values.firstOrNull {
                            !isConsumed(it) && it.role == MessageRole.TOOL && it.toolName == row.toolName
                        }
                    if (byLegacyName != null) return byLegacyName
                }
            }

            return null
        }
    }
}

/**
 * Whether two transcripts render identically, so a write can be skipped.
 *
 * This exists so a sync that changed nothing does not replace the list the reader is looking at: a new list
 * instance restarts item animations and loses scroll anchoring. It must therefore compare every field a
 * bubble draws, and it is generated from [renderFingerprint] so the field list cannot drift away from the
 * bubble the way it did when this was hand-written.
 */
fun sameTranscript(
    left: List<ChatMessage>,
    right: List<ChatMessage>,
): Boolean = left.size == right.size && left.zip(right).all { (a, b) -> renderFingerprint(a) == renderFingerprint(b) }

/**
 * Every field a bubble can draw from. A field added to [ChatMessage] that changes what is rendered belongs
 * here; that is the one rule this function has.
 *
 * `timestamp` is left out on purpose: it orders rows, it is not drawn, and the mapper may synthesise one per
 * read — including it would make every sync look like a change.
 */
fun renderFingerprint(message: ChatMessage): String =
    listOf(
        message.id,
        message.role.name,
        message.content,
        message.reasoningText,
        message.attachments?.joinToString("|") { "${it.uri}:${it.name}:${it.mimeType}" }.orEmpty(),
        message.toolName.orEmpty(),
        message.toolCallId.orEmpty(),
        message.toolStatus?.name.orEmpty(),
        message.displayKind.toString(),
        message.approvalInfo?.toString().orEmpty(),
        message.clarifyInfo?.toString().orEmpty(),
        message.isStreaming.toString(),
    ).joinToString("\u0000")

/** A user row whose text is nothing but attachment references, on either side of the wire. */
private fun isAttachmentOnly(message: ChatMessage): Boolean =
    message.role == MessageRole.USER &&
        message.content.lines().filterNot(::isAttachmentReferenceLine).all { it.isBlank() }

/** Branch 4 of [TranscriptMerge]: the gateway appends this kind of line to a user message it stores. */
private fun isAttachmentEnrichmentOf(
    local: ChatMessage,
    server: ChatMessage,
): Boolean {
    if (local.role != MessageRole.USER || server.role != MessageRole.USER) return false
    if (local.origin !is MessageOrigin.Local || server.origin !is MessageOrigin.Rest) return false
    val normalizedServer =
        server.content
            .lines()
            .filterNot(::isAttachmentReferenceLine)
            .joinToString("\n")
            .trim()
    if (normalizedServer == server.content.trim()) return false
    return local.content.trim() == normalizedServer
}

private fun isAttachmentReferenceLine(line: String): Boolean {
    val normalized = line.trim()
    return normalized.startsWith("@image:") ||
        normalized.startsWith("@file:") ||
        normalized == "[screenshot]"
}
