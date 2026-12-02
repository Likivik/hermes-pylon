package com.m57.hermescontrol.ui.chat

/**
 * Everything a history read must still match when its result comes back, captured as one claim.
 *
 * A page that arrives after the user switched session, switched profile, reconnected, or after the
 * transcript was replaced would append rows into a conversation they no longer describe. The fence is
 * captured before the request and asked again before every write.
 *
 * The decision itself lives in [TranscriptClaim] in `shared`, where it is unit-tested. This class only
 * supplies the capture: what was true when the load started ([claim]) and how to read what is true now
 * ([now]). Keeping the predicate out of the ViewModel is the point — it used to be a private data class
 * here, re-checked field by field by every caller, and the copies drifted.
 *
 * @param transcriptRevision the repository's replacement generation at capture time; the write path needs
 *   it to persist rows only into the transcript they were fetched for.
 */
internal class HistoryLoadFence(
    val sessionId: String,
    val transcriptRevision: Long,
    private val claim: TranscriptClaim,
    private val now: () -> ClaimNow,
) {
    /** Null when the page may still be written; otherwise why it may not. */
    fun check(): ClaimRejection? = claim.check(now())

    fun isCurrent(): Boolean = check() == null
}
