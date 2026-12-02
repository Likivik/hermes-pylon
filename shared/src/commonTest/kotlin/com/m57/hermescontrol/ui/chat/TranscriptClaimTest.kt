package com.m57.hermescontrol.ui.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The claim is the one answer to "is this page still wanted", so every branch is pinned here.
 *
 * The runtime cases are not hypothetical: a fence captured with no runtime and then seeing the resume ack's
 * runtime id used to discard a page that had already been fetched, leaving the room empty after a reload.
 */
class TranscriptClaimTest {
    private fun claim(
        generation: Long = 1,
        profile: String? = "profile",
        session: String = "session",
        owner: Long? = 7,
        runtime: String? = null,
        revision: Long = 0,
    ) = TranscriptClaim(generation, profile, session, owner, runtime, revision)

    private fun now(
        generation: Long = 1,
        profile: String? = "profile",
        session: String? = "session",
        owner: Long? = 7,
        runtime: String? = null,
        revision: Long = 0,
        bindingIsCurrent: Boolean = true,
    ) = ClaimNow(generation, profile, session, owner, runtime, revision, bindingIsCurrent)

    @Test
    fun anUnchangedTranscriptAcceptsThePage() {
        assertNull(claim().check(now()))
    }

    @Test
    fun aRuntimeAcquiredAfterCaptureIsNotASessionSwitch() {
        assertNull(claim(runtime = null).check(now(runtime = "runtime-1")))
    }

    @Test
    fun aDifferentRuntimeRejectsThePage() {
        assertEquals(ClaimRejection.RuntimeRebound, claim(runtime = "runtime-1").check(now(runtime = "runtime-2")))
    }

    @Test
    fun aLostRuntimeRejectsThePage() {
        assertEquals(ClaimRejection.RuntimeRebound, claim(runtime = "runtime-1").check(now(runtime = null)))
    }

    @Test
    fun anAdvancedRevisionRejectsThePage() {
        assertEquals(ClaimRejection.RevisionAdvanced, claim(revision = 0).check(now(revision = 3)))
    }

    @Test
    fun aSessionSwitchRejectsThePage() {
        assertEquals(ClaimRejection.SessionSwitched, claim().check(now(session = "other-session")))
    }

    @Test
    fun aSupersededGenerationRejectsThePage() {
        assertEquals(ClaimRejection.Superseded, claim(generation = 1).check(now(generation = 2)))
    }

    @Test
    fun aProfileSwitchRejectsThePage() {
        assertEquals(ClaimRejection.ProfileChanged, claim().check(now(profile = "other-profile")))
    }

    @Test
    fun anotherOwnerRejectsThePage() {
        assertEquals(ClaimRejection.OwnerChanged, claim(owner = 7).check(now(owner = 8)))
    }

    @Test
    fun anOwnerlessTranscriptRejectsThePage() {
        assertEquals(ClaimRejection.OwnerChanged, claim(owner = 7).check(now(owner = null)))
    }

    @Test
    fun aClaimThatDoesNotPinOwnershipIgnoresTheOwner() {
        assertNull(claim(owner = null).check(now(owner = 99)))
    }

    @Test
    fun aStaleBindingRejectsThePage() {
        assertEquals(ClaimRejection.StaleBinding, claim().check(now(bindingIsCurrent = false)))
    }
}
