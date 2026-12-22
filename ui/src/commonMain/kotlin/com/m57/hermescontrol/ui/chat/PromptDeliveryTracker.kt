package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.ws.ConnectionBinding
import kotlin.random.Random

/** One outbound user prompt kept for a byte-identical resend. */
internal data class PendingPrompt(
    val messageId: String,
    val requestId: String,
    val sessionId: String,
    val text: String,
    val submissionId: String,
    val connectionBinding: ConnectionBinding,
)

/** What a refusal means for the optimistic prompt it belongs to. */
internal sealed interface PromptRefusal {
    /** Not a tracked optimistic prompt (e.g. a slash command's plain submit). */
    data object NotTracked : PromptRefusal

    /** Already acknowledged by a receipt or admission result; a late refusal is moot. */
    data object AlreadySettled : PromptRefusal

    /** Tracked but not safely retryable; the caller surfaces the usual error. */
    data object Surfaced : PromptRefusal

    /** Retryable refusal with no receipt: keep the bubble and offer a retry chip. */
    data class Retryable(val prompt: PendingPrompt) : PromptRefusal
}

/**
 * Optimistic-send state machine for user prompts:
 * `Pending -> Acknowledged | Refused(retryable) | Superseded`.
 *
 * A prompt is safe to resend only while there is no receipt for its attempt.
 * The admission result (`prompt.submit` reply) and turn events (`message.start`
 * etc.) are receipts; either one settles the attempt and makes a later retry a
 * duplicate. Entries are keyed by the optimistic message id, with a request-id
 * index for the RPC reply path.
 */
internal class PromptDeliveryTracker {
    private class Entry(
        val messageId: String,
        var requestId: String,
        val sessionId: String,
        val text: String,
        val submissionId: String,
        val connectionBinding: ConnectionBinding,
        var state: PromptDeliveryState,
    )

    private val entries = linkedMapOf<String, Entry>()
    private val requestToMessage = mutableMapOf<String, String>()
    private val settledRequests = linkedSetOf<String>()

    fun track(
        messageId: String,
        requestId: String,
        sessionId: String,
        text: String,
        connectionBinding: ConnectionBinding,
        submissionId: String = newSubmissionId(),
    ) {
        entries.remove(messageId)?.let { old -> requestToMessage.remove(old.requestId) }
        settledRequests.remove(requestId)
        entries[messageId] =
            Entry(
                messageId = messageId,
                requestId = requestId,
                sessionId = sessionId,
                text = text,
                submissionId = submissionId,
                connectionBinding = connectionBinding,
                state = PromptDeliveryState.PENDING,
            )
        requestToMessage[requestId] = messageId
    }

    fun stateOf(messageId: String): PromptDeliveryState? = entries[messageId]?.state

    /** Admission result for [requestId]: acknowledge and settle. */
    fun acknowledge(requestId: String): String? {
        val messageId = requestToMessage.remove(requestId) ?: return null
        val entry = entries.remove(messageId) ?: return null
        entry.state = PromptDeliveryState.ACKNOWLEDGED
        rememberSettled(requestId)
        return messageId
    }

    /** A turn event from [sessionId] proves the prompt was admitted. */
    fun receipt(sessionId: String): List<String> {
        val settled = mutableListOf<String>()
        val iterator = entries.values.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.sessionId != sessionId) continue
            if (entry.state == PromptDeliveryState.PENDING ||
                entry.state == PromptDeliveryState.REFUSED_RETRYABLE
            ) {
                entry.state = PromptDeliveryState.ACKNOWLEDGED
                requestToMessage.remove(entry.requestId)
                rememberSettled(entry.requestId)
                iterator.remove()
                settled += entry.messageId
            }
        }
        return settled
    }

    fun refuse(
        requestId: String,
        retryable: Boolean,
    ): PromptRefusal {
        if (settledRequests.remove(requestId)) return PromptRefusal.AlreadySettled
        val messageId = requestToMessage[requestId] ?: return PromptRefusal.NotTracked
        val entry = entries[messageId] ?: return PromptRefusal.NotTracked
        requestToMessage.remove(requestId)
        if (!retryable || entry.state != PromptDeliveryState.PENDING) {
            entries.remove(messageId)
            return PromptRefusal.Surfaced
        }
        entry.state = PromptDeliveryState.REFUSED_RETRYABLE
        return PromptRefusal.Retryable(entry.snapshot())
    }

    /** Transition a refused prompt back to pending for its resend; null when not retryable. */
    fun beginRetry(messageId: String): PendingPrompt? {
        val entry = entries[messageId] ?: return null
        if (entry.state != PromptDeliveryState.REFUSED_RETRYABLE) return null
        val snapshot = entry.snapshot()
        entry.state = PromptDeliveryState.PENDING
        return snapshot
    }

    fun retrySent(
        messageId: String,
        requestId: String,
    ) {
        val entry = entries[messageId] ?: return
        requestToMessage.remove(entry.requestId)
        entry.requestId = requestId
        requestToMessage[requestId] = messageId
        settledRequests.remove(requestId)
    }

    fun retrySendFailed(messageId: String) {
        val entry = entries[messageId] ?: return
        if (entry.state == PromptDeliveryState.PENDING) {
            entry.state = PromptDeliveryState.REFUSED_RETRYABLE
        }
    }

    /** A newer prompt in the same session supersedes older refused retry chips. */
    fun supersedeSession(sessionId: String): List<String> {
        val superseded = mutableListOf<String>()
        val iterator = entries.values.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.sessionId == sessionId && entry.state == PromptDeliveryState.REFUSED_RETRYABLE) {
                entry.state = PromptDeliveryState.SUPERSEDED
                requestToMessage.remove(entry.requestId)
                iterator.remove()
                superseded += entry.messageId
            }
        }
        return superseded
    }

    fun clear() {
        entries.clear()
        requestToMessage.clear()
        settledRequests.clear()
    }

    private fun rememberSettled(requestId: String) {
        settledRequests += requestId
        while (settledRequests.size > MAX_SETTLED) {
            settledRequests.remove(settledRequests.first())
        }
    }

    private fun Entry.snapshot() = PendingPrompt(messageId, requestId, sessionId, text, submissionId, connectionBinding)

    internal companion object {
        private const val MAX_SETTLED = 64

        /**
         * Fresh admission idempotency key in the gateway's expected plain 16-hex form (`sub-…`).
         * A new user prompt gets a new key; only a retry resends the stored one.
         */
        fun newSubmissionId(): String = "sub-" + Random.nextLong().toULong().toString(16).padStart(16, '0')
    }
}
