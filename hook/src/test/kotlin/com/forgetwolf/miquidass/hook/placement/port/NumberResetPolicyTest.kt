package com.forgetwolf.miquidass.hook.placement.port

import org.junit.Assert.*
import org.junit.Test

class NumberResetPolicyTest {
    @Test fun fractionalEntryMatchesExistingTruncation() {
        assertTrue(NumberResetPolicy.paired(-226, 226.9f))
        assertFalse(NumberResetPolicy.paired(-225, 226f))
        assertFalse(NumberResetPolicy.paired(Int.MIN_VALUE, Float.MAX_VALUE))
        assertFalse(NumberResetPolicy.paired(0, 0f))
    }
    @Test fun repeatedFractionalAndZeroFramesFinishWithoutReversal() {
        val frames = listOf(226.9f, 226.9f, 226.4f, 120f, 0.9f, 0.9f, 0f, 0f)
        var previous = frames.first()
        var own = -226
        var coordinate = previous - own
        for (next in frames) {
            val projected = NumberResetPolicy.projection(previous, next)!!
            val intermediate = next - own
            val final = next - projected
            assertTrue(intermediate <= coordinate)
            assertTrue(final <= intermediate)
            coordinate = final
            own = projected
            previous = next
        }
        assertEquals(0, own)
    }
    @Test fun increasingOrInvalidFramesCannotAcquireCleanupPermission() {
        assertNull(NumberResetPolicy.projection(0f, 0.001f))
        assertNull(NumberResetPolicy.projection(10f, 10.01f))
        assertNull(NumberResetPolicy.projection(10f, -1f))
        assertNull(NumberResetPolicy.projection(Float.NaN, 0f))
        assertNull(NumberResetPolicy.projection(10f, Float.NaN))
        assertNull(NumberResetPolicy.projection(Float.POSITIVE_INFINITY, 0f))
        assertNull(NumberResetPolicy.projection(Float.MAX_VALUE, Float.MAX_VALUE))
    }
}
