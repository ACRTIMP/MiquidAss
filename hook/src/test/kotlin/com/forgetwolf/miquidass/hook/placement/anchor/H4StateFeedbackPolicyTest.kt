package com.forgetwolf.miquidass.hook.placement.anchor

import org.junit.Assert.*
import org.junit.Test

class H4StateFeedbackPolicyTest {
    @Test fun publicationBeforeHostCompletionDoesNotSubmitEarly() {
        val policy = H4StateFeedbackPolicy()
        val event = policy.begin(Any(), true)
        assertFalse(policy.reserve(event, true, true))
        policy.complete(event, true)
        assertTrue(policy.reserve(event, true, true))
    }

    @Test fun completionBeforePublicationWaitsForExpectedPhase() {
        val policy = H4StateFeedbackPolicy()
        val event = policy.begin(Any(), false)
        policy.complete(event, true)
        assertFalse(policy.reserve(event, true, true))
        assertTrue(policy.reserve(event, false, true))
    }

    @Test fun unchangedPhaseDoesNotRequireANewPublication() {
        val policy = H4StateFeedbackPolicy()
        val event = policy.begin(Any(), false)
        policy.complete(event, true)
        assertTrue(policy.reserve(event, false, true))
        policy.submitted(event, true)
        assertNull(policy.current())
    }

    @Test fun missingGeometryDoesNotConsumeTheObligation() {
        val policy = H4StateFeedbackPolicy()
        val event = policy.begin(Any(), true)
        policy.complete(event, true)
        assertFalse(policy.reserve(event, true, false))
        assertSame(event, policy.current())
        assertTrue(policy.reserve(event, true, true))
    }

    @Test fun failingHostCallCancelsOnlyItsOwnEvent() {
        val policy = H4StateFeedbackPolicy()
        val event = policy.begin(Any(), true)
        policy.complete(event, false)
        assertNull(policy.current())
        assertFalse(policy.reserve(event, true, true))
    }

    @Test fun oldCompletionAndOldFailureCannotCompleteOrCancelANewerEvent() {
        val policy = H4StateFeedbackPolicy()
        val owner = Any()
        val old = policy.begin(owner, true)
        val fresh = policy.begin(owner, false)
        policy.complete(old, true)
        policy.complete(old, false)
        policy.cancel(old)
        assertSame(fresh, policy.current())
        assertFalse(policy.reserve(fresh, false, true))
        policy.complete(fresh, true)
        assertTrue(policy.reserve(fresh, false, true))
    }

    @Test fun publicationDoesNotCarryAnOldBooleanIntoTheNewEvent() {
        val policy = H4StateFeedbackPolicy()
        val old = policy.begin(Any(), true)
        val fresh = policy.begin(Any(), false)
        policy.complete(fresh, true)
        assertFalse(policy.reserve(old, true, true))
        assertFalse(policy.reserve(fresh, true, true))
        assertTrue(policy.reserve(fresh, false, true))
    }

    @Test fun synchronousReentryCannotReserveTheSameRequestAgain() {
        val policy = H4StateFeedbackPolicy()
        val event = policy.begin(Any(), true)
        policy.complete(event, true)
        assertTrue(policy.reserve(event, true, true))
        assertFalse(policy.reserve(event, true, true))
        policy.submitted(event, true)
        assertFalse(policy.reserve(event, true, true))
    }

    @Test fun rejectedSubmissionPreservesObligationForNextRealEvent() {
        val policy = H4StateFeedbackPolicy()
        val event = policy.begin(Any(), false)
        policy.complete(event, true)
        assertTrue(policy.reserve(event, false, true))
        policy.submitted(event, false)
        assertSame(event, policy.current())
        assertTrue(policy.reserve(event, false, true))
    }

    @Test fun newEventDuringEmissionSurvivesOldAcknowledgement() {
        val policy = H4StateFeedbackPolicy()
        val old = policy.begin(Any(), false)
        policy.complete(old, true)
        assertTrue(policy.reserve(old, false, true))
        val fresh = policy.begin(Any(), true)
        policy.submitted(old, true)
        assertSame(fresh, policy.current())
    }

    @Test fun ownerChangeAndShutdownInvalidateOldTokens() {
        val policy = H4StateFeedbackPolicy()
        val old = policy.begin(Any(), true)
        policy.cancel(old)
        val fresh = policy.begin(Any(), false)
        assertNotSame(old.owner, fresh.owner)
        assertTrue(fresh.id > old.id)
        policy.clear()
        policy.complete(fresh, true)
        assertFalse(policy.reserve(fresh, false, true))
    }

    @Test fun completionFromAnotherThreadIsVisible() {
        val policy = H4StateFeedbackPolicy()
        val event = policy.begin(Any(), false)
        val worker = Thread { policy.complete(event, true) }
        worker.start()
        worker.join()
        assertTrue(policy.reserve(event, false, true))
    }
}
