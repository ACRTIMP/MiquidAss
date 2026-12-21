package com.forgetwolf.miquidass.hook.placement.port

import org.junit.Assert.*
import org.junit.Test

class NumberExitPolicyTest {
    @Test fun cancelKeepsTheRunningNegativePartOfTheClickAnimation() {
        val motion = NumberExitPolicy.click(225f, 355)!!
        assertTrue(NumberExitPolicy.cancelKeepsClick(motion, -225, -225f, 225f, 0f, 355, true))
        assertTrue(NumberExitPolicy.cancelKeepsClick(motion, -101, -101.8f, 101f, 0f, 355, true))
        assertTrue(NumberExitPolicy.cancelKeepsClick(motion, -1, -1.2f, 1f, 0f, 355, true))
        // Over-zero frames need no handoff: the native own is already within range.
        assertFalse(NumberExitPolicy.cancelKeepsClick(motion, 0, 0f, 0f, 0f, 355, true))
        assertFalse(NumberExitPolicy.cancelKeepsClick(motion, 20, 20f, 0f, 0f, 355, true))
    }

    @Test fun cancellationCannotProtectStoppedOrMismatchedAnimationCoordinates() {
        val motion = NumberExitPolicy.click(225f, 355)!!
        assertFalse(NumberExitPolicy.cancelKeepsClick(motion, -225, -225f, 225f, 0f, 355, false))
        assertFalse(NumberExitPolicy.cancelKeepsClick(motion, -225, -200f, 225f, 0f, 355, true))
        assertFalse(NumberExitPolicy.cancelKeepsClick(motion, -226, -226f, 226f, 0f, 355, true))
        assertFalse(NumberExitPolicy.cancelKeepsClick(motion, -225, -225f, 0f, 0f, 355, true))
        assertFalse(NumberExitPolicy.cancelKeepsClick(motion, -225, -225f, 225f, 1f, 355, true))
        assertFalse(NumberExitPolicy.cancelKeepsClick(motion, -225, -225f, 225f, 0f, 354, true))
        assertFalse(NumberExitPolicy.cancelKeepsClick(motion, -225, Float.NaN, 225f, 0f, 355, true))
    }

    @Test fun oneClickCannotHandOffTwoCompetingCancellations() {
        val permission = NumberExitPolicy.CancelPermission()
        assertTrue(permission.consume())
        assertFalse(permission.consume())
        assertFalse(permission.consume())
        assertTrue(NumberExitPolicy.CancelPermission().consume())
    }

    @Test fun clickUsesNativeListGoalInsteadOfZeroDistance() {
        for (own in listOf(-226, 0)) {
            val target = TopEventTargetPolicy.decide(TopEventTargetPolicy.Event.CLICK_SHOW_LIST,
                769, own, 355, listTarget = TopEventTargetPolicy.NumberTarget(769f, 414f)).target!!
            val delta = ((769 - own).toFloat() - target).toInt()
            assertEquals(355, own.coerceAtLeast(0) + delta)
            val motion = NumberExitPolicy.click(226f, delta)!!
            assertEquals(-226, motion.start)
            assertEquals(355, motion.start + motion.delta)
            // The same raw row origin continues from NUMBER to the native list target.
            assertEquals(995f, 769f - motion.start.coerceAtLeast(0) + NumberExitPolicy.topForAnimation(motion.start), 0f)
            assertEquals(414f, 769f - motion.end + NumberExitPolicy.topForAnimation(motion.end), 0f)
        }
    }

    @Test fun crossingZeroClearsTopOverscrollWithoutAResidualPixel() {
        var previous = Float.POSITIVE_INFINITY
        for (own in -226..355) {
            val top = 769f - own.coerceAtLeast(0) + NumberExitPolicy.topForAnimation(own)
            assertTrue(top <= previous)
            previous = top
            if (own >= 0) assertEquals(0f, NumberExitPolicy.topForAnimation(own), 0f)
        }
    }

    @Test fun touchCanonicalizationKeepsRowsAndLetsUpConsumeOnlyOneOffset() {
        var own = -226
        var over = 226f
        val rawBefore = 769f - own.coerceAtLeast(0) + over
        assertTrue(NumberExitPolicy.normalizeForUp(62, own, over, 0f, true))
        own = 0
        assertEquals(rawBefore, 769f - own + over, 0f)
        for (delta in listOf(62, 92, 57, 50)) {
            val remaining = over - delta
            over = remaining.coerceAtLeast(0f)
            own += (-remaining).coerceAtLeast(0f).toInt()
        }
        assertEquals(0f, over, 0f)
        assertEquals(35, own) // Old -226 must not subtract the same gesture a second time.
    }

    @Test fun interruptedAnimationsUnlockOverscrollAndOtherInputsAreNotCanonicalized() {
        assertFalse(NumberExitPolicy.normalizeForUp(62, -226, 226f, 0f, false))
        assertFalse(NumberExitPolicy.normalizeForUp(0, -226, 226f, 0f, true))
        assertFalse(NumberExitPolicy.normalizeForUp(-5, -226, 226f, 0f, true))
        assertFalse(NumberExitPolicy.normalizeForUp(62, 0, 226f, 0f, true))
        assertFalse(NumberExitPolicy.normalizeForUp(62, -226, 226f, 1f, true))
        assertFalse(NumberExitPolicy.normalizeForUp(62, -226, Float.NaN, 0f, true))
    }

    @Test fun invalidNativeTargetsAndOverflowRetainHostPath() {
        assertNull(NumberExitPolicy.click(Float.POSITIVE_INFINITY, 355))
        assertNull(NumberExitPolicy.click(-1f, 355))
        assertNull(NumberExitPolicy.click(226f, -1))
        assertNull(NumberExitPolicy.click(226f, Int.MAX_VALUE))
        assertNull(TopEventTargetPolicy.decide(TopEventTargetPolicy.Event.CLICK_SHOW_LIST, 769, -226, 354,
            listTarget = TopEventTargetPolicy.NumberTarget(769f, 414f)).target)
        assertNull(TopEventTargetPolicy.decide(TopEventTargetPolicy.Event.HANDS_UP, 769, -226, 355,
            listTarget = TopEventTargetPolicy.NumberTarget(769f, 414f)).target)
        // H3 and ordinary browse clicks retain their existing explicit top-of-list protocol.
        val old = TopEventTargetPolicy.decide(TopEventTargetPolicy.Event.CLICK_SHOW_LIST, 769, -226, 355).target!!
        assertEquals(0, ((769 + 226).toFloat() - old).toInt())
    }
}
