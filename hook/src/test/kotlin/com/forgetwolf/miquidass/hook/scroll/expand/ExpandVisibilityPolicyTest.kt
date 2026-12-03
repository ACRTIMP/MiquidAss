package com.forgetwolf.miquidass.hook.scroll.expand

import org.junit.Assert.*
import org.junit.Test

class ExpandVisibilityPolicyTest {
    private fun decision(own: Int = 0, range: Int = 500, row: ExpandVisibilityPolicy.Row =
        ExpandVisibilityPolicy.Row(800.0, 300.0), parent: ExpandVisibilityPolicy.Row? = null) =
        ExpandVisibilityPolicy.decide(own, range, 700.0, 1800.0, 700.0, 20.0, row, parent)

    @Test fun destinationIsAbsoluteAndDoesNotLoseExistingScroll() {
        assertEquals(20, decision().target)
        assertEquals(20, decision(own = 10).target)
        assertNull(decision(own = 20).target)
        assertNull(decision(own = 100).target)
    }

    @Test fun fittingGroupIsPreferredButOversizedGroupUsesTheExpandedChild() {
        assertEquals(320, decision(parent = ExpandVisibilityPolicy.Row(300.0, 1100.0)).target)
        assertTrue(decision(parent = ExpandVisibilityPolicy.Row(300.0, 1100.0)).parent)
        assertEquals(20, decision(parent = ExpandVisibilityPolicy.Row(300.0, 1200.0)).target)
        assertFalse(decision(parent = ExpandVisibilityPolicy.Row(300.0, 1200.0)).parent)
    }

    @Test fun oversizedRowRevealsItsBeginningWithoutSquashingContent() {
        assertEquals(320, decision(row = ExpandVisibilityPolicy.Row(300.0, 1400.0)).target)
    }

    @Test fun rangeAndFractionalBoundariesAreRespected() {
        assertEquals(7, decision(range = 7).target)
        assertEquals("range-limited", decision(range = 7).reason)
        assertEquals(21, decision(row = ExpandVisibilityPolicy.Row(800.1, 300.0)).target)
        assertNull(decision(range = 0).target)
        for (offset in listOf(0.0, 91.5, 725.0)) {
            assertEquals(20, ExpandVisibilityPolicy.decide(0, 500, 700.0 + offset,
                1800.0 + offset, 700.0 + offset, 20.0,
                ExpandVisibilityPolicy.Row(800.0, 300.0)).target)
        }
    }

    @Test fun invalidOrOverscrolledInputsDoNotStartAnotherMotion() {
        assertEquals("invalid-geometry", decision(own = -1).reason)
        assertEquals("invalid-geometry", decision(own = 501).reason)
        assertNull(decision(row = ExpandVisibilityPolicy.Row(Double.NaN, 300.0)).target)
        assertNull(decision(row = ExpandVisibilityPolicy.Row(0.0, 0.0)).target)
        assertEquals("target-overflow", decision(row = ExpandVisibilityPolicy.Row(1e30, 300.0)).reason)
    }
}
