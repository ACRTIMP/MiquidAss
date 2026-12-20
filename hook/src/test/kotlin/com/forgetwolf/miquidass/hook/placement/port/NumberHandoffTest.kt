package com.forgetwolf.miquidass.hook.placement.port

import org.junit.Assert.*
import org.junit.Test

class NumberHandoffTest {
    @Test fun preservesHostFeedbackEndpointWhileStartingAtActualOverscroll() {
        for (padding in listOf(640, 769, 1021)) for (own in listOf(-508, -225, 0)) {
            val encoded = TopEventTargetPolicy.decide(TopEventTargetPolicy.Event.HANDS_UP,
                padding, own, 900, numberTarget = TopEventTargetPolicy.NumberTarget(769f, 994f)).target!!
            val hostDelta = ((padding - own).toFloat() - encoded).toInt()
            val localFinal = own.coerceAtLeast(0) + hostDelta
            val motion = NumberHandoff.motion(own, 372.9f, localFinal)!!
            assertEquals(-225, localFinal)
            assertEquals(localFinal, motion.start + motion.delta)
            val oldRawTop = padding + 372.9f
            val newRawTop = padding - motion.start.toFloat()
            assertTrue(kotlin.math.abs(oldRawTop - newRawTop) < 1f)
        }
    }

    @Test fun zeroDistanceIsARealTransferWithoutAnimatingRequirement() {
        val m = NumberHandoff.motion(-225, 225f, -225)!!
        assertEquals(0, m.delta)
        val lease = NumberHandoff.Lease()
        val generation = lease.changed()
        assertFalse(lease.ready())
        lease.started(generation, true)
        assertTrue(lease.commit())
        assertTrue(lease.valid())
    }

    @Test fun abortOrEqualEndpointReplacementCannotReuseAuthorization() {
        val lease = NumberHandoff.Lease()
        val first = lease.changed()
        lease.started(first, true)
        assertTrue(lease.commit())
        lease.changed() // nested animation or abort, even when finalY is unchanged
        assertFalse(lease.valid())
        lease.started(first, true) // outer return must not revive the old generation
        assertFalse(lease.commit())
    }

    @Test fun hostExceptionAndUnstartedTransactionNeverCommit() {
        val lease = NumberHandoff.Lease()
        assertFalse(lease.commit())
        val generation = lease.changed()
        lease.started(generation, false)
        assertFalse(lease.ready())
        assertFalse(lease.commit())
    }

    @Test fun rejectsOtherScrollDomainsAndUnrepresentableOverscroll() {
        assertNull(NumberHandoff.motion(1, 200f, -225))
        assertNull(NumberHandoff.motion(-1, 200f, 1))
        for (over in listOf(-1f, Float.NaN, Float.POSITIVE_INFINITY, Int.MAX_VALUE.toFloat()))
            assertNull(NumberHandoff.motion(-1, over, -225))
        val extreme = NumberHandoff.motion(Int.MIN_VALUE, 0f, Int.MIN_VALUE)!!
        assertEquals(Int.MIN_VALUE, extreme.delta)
    }
}
