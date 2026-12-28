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
 * [added] is what a caller persists or paging counts; [messages] is what the reader sees.
 */
class MergeResult(
    val messages: List<ChatMessage>,
    val added: List<ChatMessage>,
)

/**
 * The one place two reads of the same transcript are joined, keyed by [ChatMessage.key].
 *
 * ## The cascade
 *
 * Two rows are the same message when, in this order:
 *
 * 1. **key.** The stable join key (`message_uid`, content fingerprint, or origin+position synthetic).
 *    The idempotent upsert: the same message re-delivered by any source joins its existing row.
 * 2. **tool call id.** A tool row keeps its `toolCallId` while its content changes from running to
 *    completed, so content can never join those two reads.
 * 3. **an optimistic send meeting its stored copy.** A local row has no server identity until the
 *    store answers; content is the only handle it has.
 * 4. **attachment enrichment.** The gateway rewrites a sent user message by appending `@image:` lines.
 * 5. **a legacy tool row with no call id**, when its name is unique on both sides.
 *
 * Two **stored** rows with identical content and different keys are two messages. The page boundary
 * no longer needs a three-row overlap to be joined: keys are checked, not positions.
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
        retainUnmatchedHeld: (ChatMessage) -> Boolean = { true },
    ): List<ChatMessage> = joinReporting(sessionId, held, incoming, placement, retainUnmatchedHeld).messages

    /** Same join, reporting which incoming rows were new. */
    fun joinReporting(
        sessionId: String,
        held: List<ChatMessage>,
        incoming: List<ChatMessage>,
        placement: MergePlacement,
        retainUnmatchedHeld: (ChatMessage) -> Boolean = { true },
    ): MergeResult {
        if (incoming.isEmpty()) return MergeResult(held.filter(retainUnmatchedHeld), emptyList())
        // Key-based idempotent upsert: a page that delivers the same key twice contributes one row.
        val unique = incoming.distinctBy { it.key }
        if (held.isEmpty()) return MergeResult(unique, unique)

        val matcher = Matcher(sessionId, held, unique)
        val joined = held.mapIndexed { index, row -> matcher.matchFor(index, row) ?: row }
        val survivors = held.filterIndexed { index, row -> !matcher.isMatched(index) && retainUnmatchedHeld(row) }
        val fresh = unique.filterNot(matcher::isConsumed)
        val messages =
            when (placement) {
                MergePlacement.Replace -> unique + survivors
                MergePlacement.PrependOlder -> fresh + joined
                MergePlacement.AppendNewer -> joined + fresh
            }
        return MergeResult(messages, fresh)
    }

    /** The cascade, plus the bookkeeping that makes "unique on both sides" answerable. */
    private class Matcher(
        private val sessionId: String,
        held: List<ChatMessage>,
        private val incoming: List<ChatMessage>,
    ) {
        private val consumed = HashSet<Int>(incoming.size)
        private val matchedHeldIndexes = HashSet<Int>(held.size)
        private val incomingByKey = incoming.withIndex().groupBy({ it.value.key }, { it.index })
        private val incomingById = incoming.withIndex().groupBy({ it.value.id }, { it.index })
        private val incomingBySeamKey =
            incoming.withIndex().groupBy({ messageRowSeamKey(sessionId, it.value) }, { it.index })
        private val heldBySeamKey = held.groupBy { messageRowSeamKey(sessionId, it) }
        private val heldToolCounts =
            held.filter { it.role == MessageRole.TOOL && it.toolName != null }.groupingBy { it.toolName }.eachCount()
        private val incomingToolCounts =
            incoming
                .filter { it.role == MessageRole.TOOL && it.toolName != null }
                .groupingBy { it.toolName }
                .eachCount()

        fun isConsumed(message: ChatMessage): Boolean =
            incomingWithSameIdentity(message.key, message.id).any { it in consumed }

        fun isMatched(index: Int) = index in matchedHeldIndexes

        private fun incomingWithSameIdentity(
            key: String,
            id: String,
        ): List<Int> =
            incomingByKey[key].orEmpty() +
                incomingById[id].orEmpty().filter { it !in incomingByKey[key].orEmpty() }

        /** Returns the incoming row that is the same message as [row], and records that both were used. */
        fun matchFor(
            index: Int,
            row: ChatMessage,
        ): ChatMessage? {
            val matchIndex = find(row) ?: return null
            consumed += matchIndex
            matchedHeldIndexes += index
            return incoming[matchIndex]
        }

        private fun firstUnconsumed(indexes: List<Int>?): Int? = indexes?.firstOrNull { it !in consumed }

        private fun find(row: ChatMessage): Int? {
            // 1. Key, then id. The key is the join identity every source is expected to carry.
            firstUnconsumed(incomingByKey[row.key])?.let { return it }
            firstUnconsumed(incomingById[row.id])?.let { return it }

            if (row.toolCallId != null) {
                val byCallId =
                    incoming.indices.firstOrNull {
                        it !in consumed && incoming[it].role == row.role && incoming[it].toolCallId == row.toolCallId
                    }
                if (byCallId != null) return byCallId
            }

            // 3. An optimistic send meeting its stored copy. Two stored rows with identical content and
            // different keys are two messages.
            val seamKey = messageRowSeamKey(sessionId, row)
            if (heldBySeamKey[seamKey]?.size == 1) {
                val byContent =
                    firstUnconsumed(incomingBySeamKey[seamKey])?.takeIf { candidate ->
                        val heldLocal = row.origin is MessageOrigin.Local
                        val incomingLocal = incoming[candidate].origin is MessageOrigin.Local
                        heldLocal != incomingLocal
                    }
                if (byContent != null) return byContent
            }

            val byEnrichment =
                incoming.indices.firstOrNull { it !in consumed && isAttachmentEnrichmentOf(row, incoming[it]) }
            if (byEnrichment != null) return byEnrichment

            // A sent message with no text at all is identified by its attachment, and the copy the store
            // answers with has no other handle either. Order is the only thing left, so take the next
            // unconsumed one — the two reads are of the same session in the same order.
            if (isAttachmentOnly(row)) {
                val byOrder = incoming.indices.firstOrNull { it !in consumed && isAttachmentOnly(incoming[it]) }
                if (byOrder != null) return byOrder
            }

            if (row.role == MessageRole.TOOL && row.toolCallId == null && row.toolName != null) {
                val uniqueName = heldToolCounts[row.toolName] == 1 && incomingToolCounts[row.toolName] == 1
                if (uniqueName) {
                    val byLegacyName =
                        incoming.indices.firstOrNull {
                            it !in consumed &&
                                incoming[it].role == MessageRole.TOOL &&
                                incoming[it].toolName == row.toolName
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
        message.key,
        message.role.name,
        message.content,
        message.reasoningText,
        message.attachments?.joinToString("|") { "${it.uri}:${it.name}:${it.mimeType}" }.orEmpty(),
        message.toolName.orEmpty(),
        message.toolCallId.orEmpty(),
        message.toolStatus?.name.orEmpty(),
        message.displayKind.toString(),
        message.displayText.toString(),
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
