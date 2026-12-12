package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class CardBindingTest {
    @Test fun newViewCallbackNeverAcquiresAnOldGeometryPass() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val tracker = Any(); val listener = Any()
        registry.begin(root, wrapper, tracker, 1)
        assertNull(registry.resolveListener(listener, true, tracker, 1, wrapper, root))
        assertNull(registry.resolveListener(listener, false, tracker, 1, wrapper, root))
    }
    @Test fun mismatchedWrapperCannotBindOrLaterRetargetTheListener() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val tracker = Any(); val listener = Any()
        registry.begin(root, wrapper, tracker, 1)
        assertNull(registry.resolveListener(listener, false, tracker, 1, Any(), root))
        assertNull(registry.resolveListener(listener, false, tracker, 1, wrapper, root))
    }
    @Test fun mismatchedRootCannotBindOrLaterRetargetTheListener() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val tracker = Any(); val listener = Any()
        registry.begin(root, wrapper, tracker, 1)
        assertNull(registry.resolveListener(listener, false, tracker, 1, wrapper, Any()))
        assertNull(registry.resolveListener(listener, false, tracker, 1, wrapper, root))
    }
    @Test fun cachedListenerStillChecksWrapperRootAndNewViewFlagOnEveryCallback() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val tracker = Any(); val listener = Any()
        val pass = registry.begin(root, wrapper, tracker, 1)
        assertSame(pass, registry.resolveListener(listener, false, tracker, 1, wrapper, root))
        assertNull(registry.resolveListener(listener, false, tracker, 1, Any(), root))
        assertNull(registry.resolveListener(listener, false, tracker, 1, wrapper, Any()))
        assertNull(registry.resolveListener(listener, true, tracker, 1, wrapper, root))
        assertSame(pass, registry.resolveListener(listener, false, tracker, 1, wrapper, root))
    }
    @Test fun lateFirstCallbackWithAnOldTrackerCannotLatchANewerTask() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val oldTask = Any(); val newTask = Any()
        registry.begin(root, wrapper, oldTask, 1)
        registry.begin(root, wrapper, newTask, 1)
        assertNull(registry.resolveListener(Any(), false, oldTask, 1, wrapper, root))
    }
    @Test fun cancellingSharedTrackerRecoversOnlySlotsWhoseWriteHadStarted() {
        val registry = CardReapplyRegistry()
        val collapsed = Any(); val expanded = Any(); val wrapper = Any(); val tracker = Any()
        val writing = registry.begin(collapsed, wrapper, tracker, 1)
        val preparing = registry.begin(expanded, wrapper, tracker, 2)
        registry.beginWrite(writing)
        val cancelled = registry.cancel(tracker)
        assertEquals(setOf(writing, preparing), cancelled.toSet())
        assertEquals(listOf(writing), cancelled.filter(registry::canRecover))
        assertFalse(registry.pending(collapsed))
        assertFalse(registry.pending(expanded))
    }
    @Test fun oldListenerCannotAcquireNewPassWithIdenticalTrackerSlotAndViews() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val tracker = Any()
        val oldListener = Any(); val newListener = Any()
        val old = registry.begin(root, wrapper, tracker, 1)
        assertSame(old, registry.resolveListener(oldListener, false, tracker, 1, wrapper, root))
        val newer = registry.begin(root, wrapper, tracker, 1)
        assertSame(newer, registry.resolveListener(newListener, false, tracker, 1, wrapper, root))
        assertNull(registry.resolveListener(oldListener, false, tracker, 1, wrapper, root))
        assertSame(newer, registry.resolveListener(newListener, false, tracker, 1, wrapper, root))
        assertNull(registry.resolveListener(newListener, false, tracker, 8, wrapper, root))
        assertNull(registry.resolveListener(newListener, false, Any(), 1, wrapper, root))
        assertFalse(registry.beginWrite(old))
        assertTrue(registry.beginWrite(newer))
    }
    @Test fun firstCallbackBindsAndCancellationInvalidatesTheCachedListener() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val tracker = Any(); val listener = Any()
        val pass = registry.begin(root, wrapper, tracker, 1)
        assertSame(pass, registry.resolveListener(listener, false, tracker, 1, wrapper, root))
        registry.cancel(tracker)
        assertNull(registry.resolveListener(listener, false, tracker, 1, wrapper, root))
        assertFalse(pass.withdrawn)
    }
    @Test fun asyncPreparationAndCancellationKeepTheDisplayedLayoutIntact() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val tracker = Any()
        val pass = registry.begin(root, wrapper, tracker, 1)
        assertTrue(registry.pending(root))
        assertFalse(pass.withdrawn)
        assertFalse(registry.canRecover(pass))
        assertEquals(listOf(pass), registry.cancel(tracker))
        assertFalse(registry.pending(root))
        assertFalse(registry.canRecover(pass)) // No View was withdrawn; do not rebind it.
        assertFalse(registry.beginWrite(pass)) // A late onViewInflated cannot withdraw it.
    }
    @Test fun writeBoundaryWithdrawsOnceEvenWhenErrorRetriesSynchronously() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val tracker = Any()
        val pass = registry.begin(root, wrapper, tracker, 1)
        assertTrue(registry.beginWrite(pass))
        assertFalse(registry.beginWrite(pass)) // onError must not undo partially applied host values.
        assertTrue(pass.withdrawn)
        assertFalse(registry.canRecover(pass)) // Still owned by the in-progress host operation.
        assertTrue(registry.finish(pass))
        assertTrue(registry.canRecover(pass))
    }
    @Test fun failedPreparationCanEnterTheSameWriteBoundaryFromErrorRetry() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val tracker = Any()
        val pass = registry.begin(root, wrapper, tracker, 8)
        // No onViewInflated occurred. onError starts the host's synchronous retry.
        assertFalse(pass.withdrawn)
        assertTrue(registry.beginWrite(pass))
        assertTrue(registry.finish(pass))
        assertFalse(registry.pending(root))
        assertNull(registry.find(tracker, 8))
    }
    @Test fun cancellationAfterWithdrawalRetainsTerminalRecoveryEligibility() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val tracker = Any()
        val pass = registry.begin(root, wrapper, tracker, 1)
        registry.beginWrite(pass) // Includes the obligation before restore can partially throw.
        assertSame(pass, registry.cancel(tracker).single())
        assertTrue(registry.canRecover(pass))
        assertFalse(registry.beginWrite(pass))
    }
    @Test fun oldTerminalRecoveryCannotOverwriteANewerCompletedLayout() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val oldTask = Any(); val newTask = Any()
        val old = registry.begin(root, wrapper, oldTask, 1)
        registry.beginWrite(old)
        registry.cancel(oldTask)
        val newer = registry.begin(root, wrapper, newTask, 1)
        assertFalse(registry.canRecover(old))
        registry.beginWrite(newer)
        registry.finish(newer)
        assertFalse(registry.canRecover(old))
        assertTrue(registry.canRecover(newer))
    }
    @Test fun supersessionPreservesOutstandingWithdrawalWithoutWithdrawingTwice() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val oldTask = Any(); val newTask = Any()
        val old = registry.begin(root, wrapper, oldTask, 1)
        registry.beginWrite(old)
        val newer = registry.begin(root, wrapper, newTask, 1)
        assertTrue(newer.withdrawn)
        assertFalse(registry.beginWrite(newer))
        registry.cancel(oldTask)
        assertFalse(registry.canRecover(old))
        assertTrue(registry.pending(root))
        registry.cancel(newTask)
        assertTrue(registry.canRecover(newer))
    }
    @Test fun nestedDifferentRootsBothFinishTheirOwnUpdate() {
        val nesting = OwnerNesting()
        val a = Any(); val b = Any()
        assertTrue(nesting.enter(a))
        assertTrue(nesting.enter(b))
        assertTrue(nesting.leave(b))
        assertTrue(nesting.active(a))
        assertTrue(nesting.leave(a))
        assertFalse(nesting.active(a))
        assertFalse(nesting.leave(a))
    }
    @Test fun inheritedUpdateOfSameRootAppliesOnlyAtOutermostReturn() {
        val nesting = OwnerNesting(); val root = Any()
        assertTrue(nesting.enter(root))
        assertFalse(nesting.enter(root))
        assertFalse(nesting.leave(root))
        assertTrue(nesting.leave(root))
    }
    @Test fun lateOldCompletionCannotClearNewerBinding() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val oldTask = Any(); val newTask = Any()
        val old = registry.begin(root, wrapper, oldTask, 1)
        val newer = registry.begin(root, wrapper, newTask, 1)
        assertSame(old, registry.find(oldTask, 1))
        assertFalse(registry.finish(old))
        assertTrue(registry.pending(root))
        assertTrue(registry.current(newer))
        assertTrue(registry.finish(newer))
        assertFalse(registry.pending(root))
    }
    @Test fun cancellationWithoutCallbackReleasesOnlyMatchingHostTask() {
        val registry = CardReapplyRegistry()
        val root = Any(); val wrapper = Any(); val oldTask = Any(); val newTask = Any()
        registry.begin(root, wrapper, oldTask, 1)
        val current = registry.begin(root, wrapper, newTask, 1)
        registry.cancel(oldTask)
        assertTrue(registry.current(current))
        registry.cancel(newTask)
        assertFalse(registry.pending(root))
        assertNull(registry.find(newTask, 1))
    }
    @Test fun sharedTrackerKeepsContentSlotsIndependent() {
        val registry = CardReapplyRegistry()
        val tracker = Any(); val collapsed = Any(); val expanded = Any(); val wrapper = Any()
        val first = registry.begin(collapsed, wrapper, tracker, 1)
        val second = registry.begin(expanded, wrapper, tracker, 2)
        assertTrue(registry.finish(first))
        assertTrue(registry.pending(expanded))
        assertSame(second, registry.find(tracker, 2))
        registry.cancel(tracker)
        assertFalse(registry.pending(expanded))
    }
}
