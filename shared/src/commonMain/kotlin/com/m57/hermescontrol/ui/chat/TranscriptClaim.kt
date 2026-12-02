package com.m57.hermescontrol.ui.chat

/**
 * The identity of a transcript operation, captured when a page load starts.
 *
 * A load is only worth committing while the transcript it was planned against still exists. That question was
 * previously answered three times — once per write path — and the three answers drifted apart. This type is the
 * single answer: immutable facts about *what we asked for*, checked against a [ClaimNow] snapshot of *what is true
 * now*.
 *
 * [owner] is the operation token for the calling path (older paging, WS sync, refresh). `null` means this
 * claim does not pin ownership — used while the per-path owner gates still exist; the corridor passes a real
 * token once they are folded in.
 */
data class TranscriptClaim(
    val generation: Long,
    val profileId: String?,
    val sessionId: String,
    val owner: Long?,
    val runtimeSessionId: String?,
    val transcriptRevision: Long,
) {
    /**
     * Null means the operation may proceed. Anything else is a typed reason it must not.
     */
    fun check(now: ClaimNow): ClaimRejection? =
        when {
            generation != now.generation -> ClaimRejection.Superseded
            profileId != now.profileId -> ClaimRejection.ProfileChanged
            sessionId != now.sessionId -> ClaimRejection.SessionSwitched
            owner != null && now.owner != owner -> ClaimRejection.OwnerChanged
            // Acquiring a runtime id for this session is not a session switch: the fetched page still describes
            // this conversation. Losing the runtime, or seeing a different one, means it was rebound under us.
            runtimeSessionId != null && runtimeSessionId != now.runtimeSessionId ->
                ClaimRejection.RuntimeRebound
            transcriptRevision != now.transcriptRevision -> ClaimRejection.RevisionAdvanced
            !now.bindingIsCurrent -> ClaimRejection.StaleBinding
            else -> null
        }
}

/**
 * A snapshot of the live signals, taken at check time.
 *
 * [bindingIsCurrent] is the *result* of the transport's binding predicate, not the binding object: deciding
 * whether a connection binding is still good belongs to the transport, and comparing objects here would silently
 * replace that rule with reference equality.
 */
data class ClaimNow(
    val generation: Long,
    val profileId: String?,
    val sessionId: String?,
    val owner: Long?,
    val runtimeSessionId: String?,
    val transcriptRevision: Long,
    val bindingIsCurrent: Boolean,
)

/** Why a captured operation no longer applies to the transcript. */
sealed interface ClaimRejection {
    /** The conversation was replaced or reset under the operation. */
    data object Superseded : ClaimRejection

    /** The user switched gateway profile. */
    data object ProfileChanged : ClaimRejection

    /** Another conversation is selected. */
    data object SessionSwitched : ClaimRejection

    /** Another operation of the same kind took ownership. */
    data object OwnerChanged : ClaimRejection

    /** The session's runtime was rebound to a different id. */
    data object RuntimeRebound : ClaimRejection

    /** The transcript's replacement generation moved: what we fetched may predate a reset. */
    data object RevisionAdvanced : ClaimRejection

    /** The connection binding the page was fetched over is no longer current. */
    data object StaleBinding : ClaimRejection
}

/**
 * What happened to a page after it was handed to the ingest corridor.
 *
 * The distinction that matters is whether rows reached the store. [RejectedBeforeWrite] and [RejectedByStore]
 * are the zero-row outcomes; [CommittedButStale] means rows were written and only publication was suppressed.
 * Conflating the latter with a rejection is how a retry turns into duplicate history.
 */
sealed interface IngestOutcome {
    data class Accepted(val storedRows: Int) : IngestOutcome

    /** Nothing was written; the claim said the operation no longer applies. */
    data class RejectedBeforeWrite(val reason: ClaimRejection) : IngestOutcome

    /** Nothing was written; the store refused the write. */
    data object RejectedByStore : IngestOutcome

    /** Rows are written, but the claim went stale before publication. Never roll back, never retry blindly. */
    data class CommittedButStale(val reason: ClaimRejection) : IngestOutcome
}
