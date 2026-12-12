package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class GroupSummaryPaddingTest {
    private class Summary(var start: Int, var end: Int = 13, var top: Int = 7, var bottom: Int = 11)
    private fun GroupSummaryPadding.apply(root: Summary, group: Any, target: Int) =
        apply(root, group, target, { root.start }, { root.start = it })
    private fun GroupSummaryPadding.restore(root: Summary) = restore(root, root.start) { root.start = it }

    @Test fun repeatedInputDoesNotWriteOrCreateAnotherBaseline() {
        val state = GroupSummaryPadding()
        val root = Summary(231)
        val group = Any()
        assertTrue(state.apply(root, group, 167))
        assertFalse(state.apply(root, group, 167))
        state.restore(root)
        assertEquals(231, root.start)
        assertFalse(state.tracked(root))
    }

    @Test fun restoreChangesOnlyTheOwnedStartComponent() {
        val state = GroupSummaryPadding()
        val root = Summary(231)
        state.apply(root, Any(), 167)
        root.end = 43; root.top = 19; root.bottom = 23
        state.restore(root)
        assertEquals(231, root.start)
        assertEquals(43, root.end)
        assertEquals(19, root.top)
        assertEquals(23, root.bottom)
    }

    @Test fun laterHostStartIsPreservedOnExit() {
        val state = GroupSummaryPadding()
        val root = Summary(231)
        state.apply(root, Any(), 167)
        root.start = 245
        state.restore(root)
        assertEquals(245, root.start)
    }

    @Test fun reapplyAdoptsTheLatestHostBaseline() {
        val state = GroupSummaryPadding()
        val root = Summary(231)
        val group = Any()
        state.apply(root, group, 167)
        root.start = 245
        state.apply(root, group, 173)
        state.restore(root)
        assertEquals(245, root.start)
    }

    @Test fun membersAndGroupsHaveIndependentOwnership() {
        val state = GroupSummaryPadding()
        val first = Summary(231)
        val sibling = Summary(232)
        val other = Summary(233)
        val a = Any(); val b = Any()
        state.apply(first, a, 167); state.apply(sibling, a, 167); state.apply(other, b, 171)
        assertEquals(setOf(first, sibling), state.roots(a).toSet())
        state.restore(first)
        assertEquals(listOf(sibling), state.roots(a))
        assertEquals(171, other.start)
        assertEquals(listOf(other), state.roots(b))
    }

    @Test fun movingGroupsDoesNotRestoreThePreviousGroupsTargetOnExit() {
        val state = GroupSummaryPadding()
        val root = Summary(231)
        val a = Any(); val b = Any()
        state.apply(root, a, 167)
        state.apply(root, b, 173)
        assertTrue(state.roots(a).isEmpty())
        assertEquals(listOf(root), state.roots(b))
        state.restore(root)
        assertEquals(231, root.start)
    }

    @Test fun failedWriteKeepsItsRestorationRecord() {
        val state = GroupSummaryPadding()
        val root = Summary(231)
        assertThrows(IllegalStateException::class.java) {
            state.apply(root, Any(), 167, { root.start }) { root.start = it; error("write failed after assignment") }
        }
        assertTrue(state.tracked(root))
        state.restore(root)
        assertEquals(231, root.start)
    }

    @Test fun failedRestoreCanBeRetriedWithoutDiscardingTheObligation() {
        val state = GroupSummaryPadding()
        val root = Summary(231)
        state.apply(root, Any(), 167)
        assertThrows(IllegalStateException::class.java) {
            state.restore(root, root.start) { error("restore failed") }
        }
        assertTrue(state.tracked(root))
        state.restore(root)
        assertEquals(231, root.start)
    }

    @Test fun aHostValueAlreadyAtTheTargetNeedsNoRestorationRecord() {
        val state = GroupSummaryPadding()
        val root = Summary(167)
        assertFalse(state.apply(root, Any(), 167))
        assertFalse(state.tracked(root))
    }

    @Test fun minimizedSameValueIsNotAnExitAndReentryBoundary() {
        assertFalse(GroupBoundaryRules.minimizedChanged(false, false))
        assertFalse(GroupBoundaryRules.minimizedChanged(true, true))
        assertTrue(GroupBoundaryRules.minimizedChanged(false, true))
        assertTrue(GroupBoundaryRules.minimizedChanged(true, false))
    }
}
