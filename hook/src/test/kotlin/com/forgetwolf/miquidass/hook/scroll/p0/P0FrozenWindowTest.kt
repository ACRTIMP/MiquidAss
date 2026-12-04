package com.forgetwolf.miquidass.hook.scroll.p0

import org.junit.Assert.*
import org.junit.Test

class P0FrozenWindowTest {
    @Test fun noninteractiveSleepIsNeverTreatedAsAnActiveGesture() {
        for (swiping in listOf(false, true)) for (flinging in listOf(false, true))
            for (required in listOf(false, true))
                assertFalse(P0FrozenWindow.gesture(false, swiping, flinging, required))
    }
    @Test fun onlyTheHostGestureFreezeConditionsAreAccepted() {
        assertFalse(P0FrozenWindow.gesture(true, false, false, false))
        assertFalse(P0FrozenWindow.gesture(true, false, true, false))
        assertFalse(P0FrozenWindow.gesture(true, false, false, true))
        assertTrue(P0FrozenWindow.gesture(true, true, false, false))
        assertTrue(P0FrozenWindow.gesture(true, false, true, true))
    }
    @Test fun quietNoninteractiveTransitionHasItsOwnMode() {
        assertEquals(P0FrozenWindow.Mode.NONINTERACTIVE, P0FrozenWindow.mode(false, false, false, false))
        for (swiping in listOf(false, true)) for (flinging in listOf(false, true))
            for (required in listOf(false, true)) {
                if (swiping || flinging || required)
                    assertNull(P0FrozenWindow.mode(false, swiping, flinging, required))
            }
    }
    @Test fun interactiveGestureRulesRemainUnchanged() {
        for (swiping in listOf(false, true)) for (flinging in listOf(false, true))
            for (required in listOf(false, true))
                assertEquals(if (P0FrozenWindow.gesture(true, swiping, flinging, required)) P0FrozenWindow.Mode.GESTURE else null,
                    P0FrozenWindow.mode(true, swiping, flinging, required))
    }
    @Test fun leavingSkipOrChangingFreezeKindCannotCommitTheOriginalPhase() {
        val sleep = P0FrozenWindow.Mode.NONINTERACTIVE
        val gesture = P0FrozenWindow.Mode.GESTURE
        assertTrue(P0FrozenWindow.phaseMatches(sleep, sleep, "skip"))
        assertTrue(P0FrozenWindow.phaseMatches(gesture, gesture, "skip"))
        assertFalse(P0FrozenWindow.phaseMatches(sleep, gesture, "skip"))
        assertFalse(P0FrozenWindow.phaseMatches(gesture, sleep, "skip"))
        assertFalse(P0FrozenWindow.phaseMatches(sleep, null, "skip"))
        assertFalse(P0FrozenWindow.phaseMatches(null, null, "skip"))
        for (branch in listOf("intrinsic", "viewport", "qs"))
            assertFalse(P0FrozenWindow.phaseMatches(sleep, sleep, branch))
    }
    @Test fun hostCanRetainWindowWhileFreshContentChanges() {
        assertTrue(P0FrozenWindow.verified(400f, 400f, 300f, 300f, 0, true))
    }
    @Test fun branchChangeOrUnexpectedGetterNeverCountsAsFrozenProof() {
        assertFalse(P0FrozenWindow.verified(400f, 400f, 300f, 300f, 1, true))
        assertFalse(P0FrozenWindow.verified(400f, 400f, 300f, 300f, 0, false))
    }
    @Test fun changedWindowOrBadInterpolationRequiresFallback() {
        assertFalse(P0FrozenWindow.verified(400f, 401f, 300f, 300f, 0, true))
        assertFalse(P0FrozenWindow.verified(400f, 400f, 301f, 300f, 0, true))
        assertFalse(P0FrozenWindow.verified(Float.NaN, Float.NaN, 300f, 300f, 0, true))
        assertFalse(P0FrozenWindow.verified(-1f, -1f, 300f, 300f, 0, true))
    }
}
