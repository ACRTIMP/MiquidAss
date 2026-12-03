package com.forgetwolf.miquidass.hook.scroll.p0

import org.junit.Assert.*
import org.junit.Test

class P0HeightInputGuardTest {
    @Test fun onlyTheInspectedAodFallbackContextMatches() {
        assertTrue(P0HeightInputGuard.aodFallback(0, 0, false, true, true, false))
        assertFalse(P0HeightInputGuard.aodFallback(1, 0, false, true, true, false))
        assertFalse(P0HeightInputGuard.aodFallback(0, 234, false, true, true, false))
        assertFalse(P0HeightInputGuard.aodFallback(0, 0, true, true, true, false))
        assertFalse(P0HeightInputGuard.aodFallback(0, 0, false, false, true, false))
        assertFalse(P0HeightInputGuard.aodFallback(0, 0, false, true, false, false))
        assertFalse(P0HeightInputGuard.aodFallback(0, 0, false, true, true, true))
    }
    @Test fun invalidInputDoesNotChangeObservedValuesOrLeakIntoNextRead() {
        val guard = P0HeightInputGuard()
        guard.reject("outside_scope")
        val bad = guard.check {
            assertTrue(guard.active)
            guard.reject(P0HeightInputGuard.AOD_MEASURED_MASK)
            16777215
        }
        assertEquals(16777215, bad.value)
        assertEquals(P0HeightInputGuard.AOD_MEASURED_MASK, bad.issue)
        assertFalse(guard.active)
        assertNull(guard.check { 234 }.issue)
    }
    @Test fun nestedFailurePropagatesAndThrowingReadsAlwaysReleaseTheirScope() {
        val guard = P0HeightInputGuard()
        val outer = guard.check {
            try {
                guard.check {
                    guard.reject(P0HeightInputGuard.UNVERIFIED)
                    error("host_throw")
                }
            } catch (_: IllegalStateException) { }
            assertTrue(guard.active)
            1
        }
        assertEquals(P0HeightInputGuard.UNVERIFIED, outer.issue)
        assertFalse(guard.active)
        try { guard.check { error("host_throw") } } catch (_: IllegalStateException) { }
        assertFalse(guard.active)
        assertNull(guard.check { 2 }.issue)
    }
    @Test fun stableInvalidInputsCannotServeOrCommitAWindowEvenWhenValuesMatch() {
        val row = P0ContentPolicy.RowInput(Any(), true, listOf(16777215f))
        val good = P0ContentPolicy.Snapshot(listOf(row), emptyList())
        val bad = good.copy(inputIssue = P0HeightInputGuard.AOD_MEASURED_MASK)
        assertTrue(good.inputsSame(bad)) // Validity is separate; raw values are not normalized.
        assertTrue(bad.collectionSame(good))
        val budget = P0WindowBudget(1, 257f, 2000f, good)
        assertFalse(budget.canServe(bad, 2000f, true, false))
        assertFalse(P0WindowBudget(2, 257f, 2000f, bad).canServe(good, 2000f, true, false))
    }
    @Test fun CompletedFullTraversalWithInvalidInputsHasNoApplicableHeight() {
        val item = P0ContentPolicy.HeightItem(16779942f, 16779942f, 0f)
        val full = P0ContentPolicy.Full(item, 10, true, inputIssue = P0HeightInputGuard.AOD_MEASURED_MASK)
        assertNull(full.height(false))
        assertNull(full.height(true))
        assertFalse(P0ContentPolicy.choose(257f, full.height(false), true, true).applied)
        assertEquals(0f, P0ContentPolicy.HeightItem(0f, 0f, 0f).height(false))
    }
}
