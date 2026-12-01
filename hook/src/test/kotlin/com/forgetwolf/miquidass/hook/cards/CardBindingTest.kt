package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class CardBindingTest {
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
