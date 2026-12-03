package com.forgetwolf.miquidass.hook.placement.port

import org.junit.Assert.*
import org.junit.Test

class FlingTargetPolicyTest {
    @Test fun existingOverscrollCanReturnToTheActualBoundary() {
        val noScroll = FlingTargetPolicy.decide(790, 527, 0, 0)
        assertEquals(0, noScroll.target)
        assertEquals(-527, noScroll.delta)
        val scrollable = FlingTargetPolicy.decide(790, 706, 312, 312)
        assertEquals(312, scrollable.target)
        assertEquals(-394, scrollable.delta)
    }

    @Test fun motionLimitAndCurrentLayoutBothConstrainTheEndpoint() {
        // Expansion can grow the current range without removing this motion's smaller limit.
        assertEquals(312, FlingTargetPolicy.decide(790, 200, 312, 697).target)
        // Removal can shrink the current range after the fling parameters were produced.
        assertEquals(173, FlingTargetPolicy.decide(790, 200, 830, 173).target)
    }

    @Test fun legalEndpointsAndOrdinaryScrollerSentinelAreUntouched() {
        for (target in listOf(0, 137, 312)) {
            val result = FlingTargetPolicy.decide(target, 490, 312, 697)
            assertNull(result.target)
            assertNull(result.delta)
            assertEquals("in_range", result.reason)
        }
        assertEquals("host_fallback", FlingTargetPolicy.decide(-1, 527, 0, 0).reason)
        assertNull(FlingTargetPolicy.decide(-9, 0, 312, 312).target)
    }

    @Test fun dynamicBoundariesDoNotDependOnObservedDeviceHeights() {
        for (limit in listOf(0, 1, 246, 1081)) {
            for (start in listOf(-50, 0, limit, limit + 180)) {
                val result = FlingTargetPolicy.decide(limit + 400, start, limit, limit + 200)
                assertEquals(limit, result.target)
                assertEquals(limit.toLong(), start.toLong() + result.delta!!)
            }
        }
    }

    @Test fun invalidOrUnrepresentableInputsPreserveHostBehavior() {
        assertEquals("invalid_range", FlingTargetPolicy.decide(800, 0, -1, 0).reason)
        assertEquals("invalid_range", FlingTargetPolicy.decide(800, 0, 0, -1).reason)
        assertEquals("delta_overflow", FlingTargetPolicy.decide(1, Int.MIN_VALUE, 0, 0).reason)
        assertEquals("inexact_feedback", FlingTargetPolicy.decide(16_777_218, 0, 16_777_217, 16_777_217).reason)
        assertEquals("inexact_feedback", FlingTargetPolicy.decide(Int.MAX_VALUE, 0, Int.MAX_VALUE - 2, Int.MAX_VALUE - 2).reason)
    }
}
