package com.forgetwolf.miquidass.hook.placement.anchor

import org.junit.Assert.*
import org.junit.Test

class H4SpaceRecoveryModelTest {
    @Test fun secondLossRejectsAlreadyOpenBottomScope() {
        start()
        val retained = restored()
        val pass = model.beginBottomLayout(retained)!!
        model.invalidate(owner)
        assertFalse(model.finishBottomLayout(pass, retained, 1878, 1878, owner, true))
        assertNull(model.reserve(ready()))
    }

    @Test fun abortReentryCancellationRejectsFinalConsumer() {
        start()
        restored()
        val s = model.reserve(ready())!!
        model.cancel() // An abortAnimation callback introduces a newer user intent.
        assertNull(model.beginConsumer(s, ready()))
        model.completed(s, true)
        assertNull(model.current())
    }

    @Test fun cancellationInsideHostBodyIsNeverAcknowledgedAsSuccessfulRecovery() {
        start()
        restored()
        val s = model.reserve(ready())!!
        model.beginConsumer(s, ready())
        model.cancel() // This detects cancellation; it cannot undo the host's next field write.
        model.completed(s, true)
        assertNull(model.invalidate(owner))
    }

    @Test fun authenticatedLayoutBottomDoesNotLoseRetainedTop() {
        val retained = p(1)
        model.settled(H4SpaceRecoveryModel.Snapshot(retained, H4SpaceRecoveryModel.Intent.LIST, 0))
        val request = model.invalidate(owner)!!
        val c = H4SpaceRecoveryModel.Candidate(p(2))
        model.calculated(c)
        val pass = model.beginBottomLayout(retained)!!
        assertFalse(model.revalidateRetained(request, retained, c, 769, 1878, ready()))
        assertTrue(model.finishBottomLayout(pass, retained, 1800, 1800, owner, true))
        assertTrue(model.revalidateRetained(request, retained, c, 769, 1800, ready()))
        assertFalse(model.finishBottomLayout(pass, retained, 1800, 1800, owner, true))
    }

    @Test fun newBottomCannotAcknowledgeMissingTop() {
        start()
        val fresh = p(2)
        model.published(fresh)
        val pass = model.beginBottomLayout(fresh)!!
        assertTrue(model.finishBottomLayout(pass, fresh, 1878, 1878, owner, true))
        val c = H4SpaceRecoveryModel.Candidate(p(3))
        model.calculated(c)
        assertFalse(model.revalidateRetained(model.current()!!, fresh, c, 769, 1878, ready()))
        assertNull(model.reserve(ready()))
    }

    @Test fun nestedCollectorSupersedesOuterBottomCompletion() {
        start()
        val old = restored()
        val pass = model.beginBottomLayout(old)!!
        val fresh = p(3)
        model.published(fresh)
        model.layoutApplied(fresh, 769)
        assertFalse(model.finishBottomLayout(pass, old, 1878, 1878, owner, true))
        assertNotNull(model.reserve(ready()))
    }

    @Test fun bottomEnvironmentMismatchOrUnknownWriteCannotCertifyLayout() {
        start()
        val retained = restored()
        val pass = model.beginBottomLayout(retained)!!
        assertFalse(model.finishBottomLayout(pass, retained, 1800, 1878, owner, true))
        assertFalse(model.finishBottomLayout(pass, retained, 1878, 1878, Any(), true))
        model.layoutWrittenOutsidePublication()
        assertFalse(model.finishBottomLayout(pass, retained, 1878, 1878, owner, true))
        assertNull(model.reserve(ready()))
    }

    private val owner = Any()
    private val model = H4SpaceRecoveryModel()
    private fun p(generation: Long, root: Int = 769, local: Int = 769) =
        H4SpaceRecoveryModel.Publication(owner, generation, root, local)
    private fun ready(range: Int = 1000, phase: H4SpaceRecoveryModel.Phase = H4SpaceRecoveryModel.Phase.LOCKSCREEN,
                      intent: H4SpaceRecoveryModel.Intent = H4SpaceRecoveryModel.Intent.LIST) =
        H4SpaceRecoveryModel.Readiness(phase, true, true, range, intent)
    private fun start(own: Int = 0, intent: H4SpaceRecoveryModel.Intent = H4SpaceRecoveryModel.Intent.LIST) {
        assertTrue(model.settled(H4SpaceRecoveryModel.Snapshot(p(1), intent, own)))
        assertNotNull(model.invalidate(owner))
    }
    private fun restored() = p(2).also {
        assertTrue(model.published(it))
        assertTrue(model.layoutApplied(it, 769))
    }

    @Test fun recordedCameraHostWriteDoesNotBecomeUserBrowse() {
        start()
        // Recorded: Shared padding 388; DIRECT writes 1602-1228=374 while not managed.
        assertTrue(model.published(p(2, 1602, 388)))
        assertNull(model.reserve(ready(phase = H4SpaceRecoveryModel.Phase.OCCLUDED)))
        assertFalse(model.settled(H4SpaceRecoveryModel.Snapshot(p(3), H4SpaceRecoveryModel.Intent.LIST, 374)))
        val restored = p(3)
        model.published(restored)
        assertNull(model.reserve(ready())) // Shared return is not a padding acknowledgement.
        model.layoutApplied(restored, 769)
        val s = model.reserve(ready())!!
        assertEquals(0, s.position.desiredOwn)
        assertEquals(769f, s.position.target)
        assertEquals(769, s.position.origin)
    }

    @Test fun secondRecordedCamera581UsesSameProtocolWithoutSpecialNumber() {
        start()
        val hostOwn = 1602 - 1021
        assertEquals(581, hostOwn)
        restored()
        val s = model.reserve(ready())!!
        assertEquals(0, s.position.desiredOwn)
        model.submitted(s, true)
        assertNotNull(model.current())
        assertEquals(H4SpaceRecoveryModel.Stage.ENQUEUED, model.stage())
        assertNotNull(model.beginConsumer(s, ready()))
        model.completed(s, true)
        assertNull(model.current())
    }

    @Test fun genuineBrowseIsRestoredFromBeforeLossAndClampedToNewRange() {
        start(260)
        restored()
        val s = model.reserve(ready(range = 180))!!
        assertEquals(180, s.position.desiredOwn)
        assertEquals(589f, s.position.target)
    }

    @Test fun numberIntentIsNotSilentlyConvertedToListZero() {
        start(intent = H4SpaceRecoveryModel.Intent.NUMBER)
        restored()
        assertNull(model.reserve(ready(intent = H4SpaceRecoveryModel.Intent.NUMBER)))
        assertNotNull(model.current()) // An explicitly unsupported intent, not a claimed fix.
    }

    @Test fun aod374ReplayCannotBorrowOrdinaryLockscreenReset() {
        start()
        restored()
        assertNull(model.reserve(ready(phase = H4SpaceRecoveryModel.Phase.FULL_AOD)))
        assertNull(model.current()) // The official screen protocol supersedes ordinary recovery.
    }

    @Test fun unchangedEnumDoesNotPreventActualConsumerCompletion() {
        start()
        restored()
        val s = model.reserve(ready())!!
        assertNotNull(model.beginConsumer(s, ready())) // Both intents remain LIST throughout.
        model.completed(s, true)
        model.submitted(s, true) // Synchronous consumption preceded emitter's return.
        assertNull(model.current())
    }

    @Test fun repeatedPublicationAndSynchronousReentrySubmitOnce() {
        start()
        val restored = restored()
        val s = model.reserve(ready())!!
        model.published(restored)
        model.layoutApplied(restored, 769)
        assertNull(model.reserve(ready()))
        assertNotNull(model.beginConsumer(s, ready()))
        assertNull(model.beginConsumer(s, ready()))
    }

    @Test fun staleSameNumericPaddingCannotAcknowledgeANewerPublication() {
        start()
        val old = p(2)
        val fresh = p(3)
        model.published(old)
        model.published(fresh)
        assertFalse(model.layoutApplied(old, 769))
        assertFalse(model.published(p(2)))
        assertFalse(model.published(p(3))) // A copied value is not the publication token.
        assertNull(model.reserve(ready()))
        model.layoutApplied(fresh, 769)
        assertNotNull(model.reserve(ready()))
    }

    @Test fun newerPublicationInvalidatesQueuedConsumer() {
        start()
        restored()
        val old = model.reserve(ready())!!
        model.submitted(old, true)
        val fresh = p(3)
        model.published(fresh)
        assertNull(model.beginConsumer(old, ready()))
        model.layoutApplied(fresh, 769)
        assertNotNull(model.reserve(ready()))
    }

    @Test fun newUserIntentCancelsQueuedRecoveryAndLateAcknowledgements() {
        start(240)
        restored()
        val old = model.reserve(ready())!!
        model.cancel()
        assertNull(model.beginConsumer(old, ready()))
        model.completed(old, true)
        model.submitted(old, true)
        assertNull(model.current())
        assertNull(model.invalidate(owner))
    }

    @Test fun anotherOwnerCannotApplyOrConsumeTheOldOwnerSpace() {
        start()
        assertFalse(model.published(H4SpaceRecoveryModel.Publication(Any(), 2, 769, 769)))
        restored()
        val old = model.reserve(ready())!!
        model.cancel()
        val other = H4SpaceRecoveryModel.Publication(Any(), 1, 900, 900)
        assertTrue(model.settled(H4SpaceRecoveryModel.Snapshot(other, H4SpaceRecoveryModel.Intent.LIST, 0)))
        assertNull(model.beginConsumer(old, ready()))
    }

    @Test fun rejectedEmissionCanWaitForAnotherRealEvent() {
        start()
        restored()
        val old = model.reserve(ready())!!
        model.submitted(old, false)
        assertNull(model.beginConsumer(old, ready()))
        assertNotNull(model.reserve(ready()))
    }

    @Test fun consumerRechecksGesturePhaseModeAndRange() {
        for (changed in listOf(ready().copy(idle = false), ready().copy(defaultList = false),
            ready(phase = H4SpaceRecoveryModel.Phase.BOUNCER),
            ready(intent = H4SpaceRecoveryModel.Intent.NUMBER), ready(range = 100))) {
            val candidate = H4SpaceRecoveryModel()
            candidate.settled(H4SpaceRecoveryModel.Snapshot(p(1), H4SpaceRecoveryModel.Intent.LIST, 200))
            candidate.invalidate(owner)
            val fresh = p(2)
            candidate.published(fresh)
            candidate.layoutApplied(fresh, 769)
            val s = candidate.reserve(ready())!!
            assertNull(candidate.beginConsumer(s, changed))
            assertNull(candidate.current())
        }
    }

    @Test fun invalidationDuringConsumeCannotBeCompletedByOldCallback() {
        start()
        restored()
        val old = model.reserve(ready())!!
        model.beginConsumer(old, ready())
        val fresh = model.invalidate(owner)
        model.completed(old, true)
        assertSame(fresh, model.current())
        assertNull(model.reserve(ready()))
    }

    @Test fun failedConsumerDoesNotInventASettledPosition() {
        start()
        restored()
        val s = model.reserve(ready())!!
        model.beginConsumer(s, ready())
        model.completed(s, false)
        assertNull(model.invalidate(owner))
    }

    @Test fun delayedApplicationFromBeforeSecondInvalidationCannotAuthorizeRecovery() {
        start()
        val old = restored()
        val oldSubmission = model.reserve(ready())!!
        model.submitted(oldSubmission, true)
        model.invalidate(owner)
        model.layoutApplied(old, 769) // A late callback from the previous loss/recovery window.
        assertNull(model.reserve(ready()))
        val fresh = p(3)
        model.published(fresh)
        model.layoutApplied(fresh, 769)
        assertNotNull(model.reserve(ready()))
    }

    @Test fun synchronousConsumerRejectionCannotLeaveARequestStuckEnqueued() {
        start()
        restored()
        val s = model.reserve(ready())!!
        assertNull(model.beginConsumer(s, ready().copy(idle = false)))
        model.submitted(s, true) // Emitter returned after the synchronous rejection.
        assertNull(model.current()) // Chosen rule: cancel this correlated, rejected request.
        assertNull(model.stage())
    }

    @Test fun changedSettingsCannotReviveOldRecoveryWhenListIsSelectedAgain() {
        start()
        restored()
        assertNull(model.reserve(ready().copy(defaultList = false)))
        assertNull(model.current())
        assertNull(model.reserve(ready()))
    }

    @Test fun noManagedHistoryOrInvalidGeometryCreatesNoRecovery() {
        assertNull(model.invalidate(owner))
        assertFalse(model.settled(H4SpaceRecoveryModel.Snapshot(p(0), H4SpaceRecoveryModel.Intent.LIST, 0)))
        assertFalse(model.settled(H4SpaceRecoveryModel.Snapshot(p(1, root = -1), H4SpaceRecoveryModel.Intent.LIST, 0)))
    }

    @Test fun equalTransformCandidateDoesNotReplaceOrWaitForSuppressedCollector() {
        val retained = p(1)
        model.settled(H4SpaceRecoveryModel.Snapshot(retained, H4SpaceRecoveryModel.Intent.LIST, 180))
        val request = model.invalidate(owner)!!
        val equalCandidate = H4SpaceRecoveryModel.Candidate(p(2))
        assertTrue(model.calculated(equalCandidate))
        assertNull(model.reserve(ready())) // Calculating alone is not applying.
        assertTrue(model.revalidateRetained(request, retained, equalCandidate, 769, 1878, ready()))
        val s = model.reserve(ready())!!
        assertSame(retained, s.publication) // StateFlow retained the original identity.
        assertEquals(180, s.position.desiredOwn)
        assertNotNull(model.beginConsumer(s, ready()))
        model.completed(s, true)
        assertNull(model.current())
    }

    @Test fun candidateWithDifferentBoundsDoesNotInvalidateActualQueuedPublication() {
        start()
        val retained = restored()
        val s = model.reserve(ready())!!
        model.submitted(s, true)
        assertTrue(model.calculated(H4SpaceRecoveryModel.Candidate(p(3, local = 388))))
        assertSame(retained, s.publication)
        assertNotNull(model.beginConsumer(s, ready()))
    }

    @Test fun uncorrelatedEqualValueWriteRevokesRetainedProof() {
        val retained = p(1)
        model.settled(H4SpaceRecoveryModel.Snapshot(retained, H4SpaceRecoveryModel.Intent.LIST, 0))
        val request = model.invalidate(owner)!!
        val c = H4SpaceRecoveryModel.Candidate(p(2))
        model.calculated(c)
        model.layoutWrittenOutsidePublication()
        assertFalse(model.revalidateRetained(request, retained, c, 769, 1878, ready()))
        assertNull(model.reserve(ready()))
        // A later real collector can establish a new layout owner.
        restored()
        assertNotNull(model.reserve(ready()))
    }

    @Test fun retainedProofRequiresExactFlowIdentitySourceAndFullGeometry() {
        for (kind in 0..5) {
            val m = H4SpaceRecoveryModel()
            val retained = p(1)
            m.settled(H4SpaceRecoveryModel.Snapshot(retained, H4SpaceRecoveryModel.Intent.LIST, 0))
            val request = m.invalidate(owner)!!
            val state = when (kind) {
                1 -> H4SpaceRecoveryModel.Publication(owner, 2, 769, 769, source = Any())
                2 -> p(2, root = 800)
                3 -> H4SpaceRecoveryModel.Publication(owner, 2, 769, 769, bottom = 1900)
                4 -> H4SpaceRecoveryModel.Publication(owner, 2, 769, 769, animated = true)
                5 -> p(1)
                else -> p(2)
            }
            val c = H4SpaceRecoveryModel.Candidate(state)
            m.calculated(c)
            assertFalse(m.revalidateRetained(request, if (kind == 0) p(1) else retained,
                c, 769, 1878, ready()))
            assertNull(m.reserve(ready()))
        }
    }

    @Test fun retainedProofCannotCrossSecondInvalidationOrNewIntent() {
        val retained = p(1)
        model.settled(H4SpaceRecoveryModel.Snapshot(retained, H4SpaceRecoveryModel.Intent.LIST, 0))
        val old = model.invalidate(owner)!!
        val c = H4SpaceRecoveryModel.Candidate(p(2))
        model.calculated(c)
        val fresh = model.invalidate(owner)!!
        assertFalse(model.revalidateRetained(old, retained, c, 769, 1878, ready()))
        assertFalse(model.revalidateRetained(fresh, retained, c, 769, 1878, ready()))
        model.calculated(c)
        assertFalse(model.revalidateRetained(fresh, retained, c, 769, 1878,
            ready(intent = H4SpaceRecoveryModel.Intent.NUMBER)))
        assertFalse(model.revalidateRetained(fresh, retained, c, 769, 1878,
            ready(phase = H4SpaceRecoveryModel.Phase.FULL_AOD)))
        assertTrue(model.revalidateRetained(fresh, retained, c, 769, 1878, ready()))
        val s = model.reserve(ready())!!
        model.layoutWrittenOutsidePublication() // Reentrant writer before the final consumer.
        assertNull(model.beginConsumer(s, ready()))
    }
}
