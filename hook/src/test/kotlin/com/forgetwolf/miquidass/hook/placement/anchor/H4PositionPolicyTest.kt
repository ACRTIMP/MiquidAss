package com.forgetwolf.miquidass.hook.placement.anchor

import com.forgetwolf.miquidass.hook.placement.port.TopEventTargetPolicy
import org.junit.Assert.*
import org.junit.Test

class H4PositionPolicyTest {
    private fun direct(p: H4PositionPolicy.Position) = (p.origin.toFloat() - p.target).toInt()
    private fun screen(p: H4PositionPolicy.Position, start: Int) =
        start + ((p.origin.toFloat() - start.toFloat()) - p.target).toInt()

    @Test fun screenOffWithoutRawOwnSubmissionDoesNotBorrowTheDirectProtocol() {
        assertNull(H4PositionPolicy.screenConsumer(fullAod = false, screenOn = false))
        assertEquals(H4PositionPolicy.Consumer.DIRECT, H4PositionPolicy.screenConsumer(false, true))
        assertEquals(H4PositionPolicy.Consumer.SCREEN, H4PositionPolicy.screenConsumer(true, false))
        assertEquals(H4PositionPolicy.Consumer.SCREEN, H4PositionPolicy.screenConsumer(true, true))
    }

    @Test fun directAndContentDoNotApplyTheGestureNegativeStartCorrection() {
        for (kind in listOf(H4PositionPolicy.Consumer.DIRECT, H4PositionPolicy.Consumer.CONTENT)) {
            val p = H4PositionPolicy.decide(kind, 300, -80, 500, false, false)!!
            assertEquals(300f, p.target, 0f)
            assertEquals(0, direct(p))
        }
        // Existing updateTop still needs its different target, because it resets start to zero.
        val gesture = TopEventTargetPolicy.decide(TopEventTargetPolicy.Event.CLICK_SHOW_LIST, 300, -80, 500).target!!
        assertEquals(380f, gesture, 0f)
        assertEquals(0, 0 + ((300f - -80f) - gesture).toInt())
    }

    @Test fun fullAodAnimationReachesTopFromEitherSignWithoutResettingStart() {
        for (own in listOf(-80, 0, 120, 600)) {
            val p = H4PositionPolicy.decide(H4PositionPolicy.Consumer.SCREEN, 300, own, 500, false, false)!!
            assertEquals(0, screen(p, own))
        }
    }

    @Test fun contentKeepsLegalBrowseButDoesNotPreserveIdleStaleOffsets() {
        for (own in listOf(0, 120, 500)) {
            val p = H4PositionPolicy.decide(H4PositionPolicy.Consumer.CONTENT, 300, own, 500, true, false)!!
            assertEquals(own, direct(p))
        }
        for (own in listOf(-80, 501)) {
            val p = H4PositionPolicy.decide(H4PositionPolicy.Consumer.CONTENT, 300, own, 500, true, false)!!
            assertEquals(0, direct(p))
        }
    }

    @Test fun idlePositiveOwnWithZeroRangeDoesNotCauseSingleSidedFallback() {
        for (kind in H4PositionPolicy.Consumer.entries) {
            val p = H4PositionPolicy.decide(kind, 300, 120, 0, false, false)!!
            assertEquals(300, p.origin)
            assertEquals(0, if (kind == H4PositionPolicy.Consumer.SCREEN) screen(p, 120) else direct(p))
        }
    }

    @Test fun animatedContentUsesTheSameEndpointAsNonAnimatedContent() {
        val p = H4PositionPolicy.decide(H4PositionPolicy.Consumer.CONTENT, 300, 120, 500, true, false)!!
        val desired = direct(p)
        for (currY in listOf(-80, 0, 100, 600)) {
            // H4 Lambda16 retargets from currentY to (origin-target), not from a reset start.
            assertEquals(120, currY + (desired - currY))
        }
    }

    @Test fun screenOwnsPanelAnimationButStillRespectsUserAndShadeOwnership() {
        for (kind in H4PositionPolicy.Consumer.entries) {
            assertEquals(kind != H4PositionPolicy.Consumer.SCREEN,
                H4PositionPolicy.blocked(kind, false, true, false, false, false))
            assertTrue(H4PositionPolicy.blocked(kind, true, false, false, false, false))
            assertTrue(H4PositionPolicy.blocked(kind, false, false, true, false, false))
            assertTrue(H4PositionPolicy.blocked(kind, false, false, false, true, false))
            assertTrue(H4PositionPolicy.blocked(kind, false, false, false, false, true))
        }
        val busy = H4PositionPolicy.blocked(H4PositionPolicy.Consumer.SCREEN, false, true, false, false, false)
        val p = H4PositionPolicy.decide(H4PositionPolicy.Consumer.SCREEN, 300, 120, 500, false, busy)!!
        assertEquals(0, screen(p, 120))
    }

    @Test fun busyOrInvalidInputsKeepBothParametersNative() {
        for (kind in H4PositionPolicy.Consumer.entries) {
            assertNull(H4PositionPolicy.decide(kind, 300, 120, 0, false, true))
            assertNull(H4PositionPolicy.decide(kind, -1, 0, 500, false, false))
            assertNull(H4PositionPolicy.decide(kind, 300, 0, -1, false, false))
        }
        assertFalse(H4PositionPolicy.validTarget(Float.NaN))
        assertFalse(H4PositionPolicy.validTarget(Float.MAX_VALUE))
        assertNull(H4PositionPolicy.decide(H4PositionPolicy.Consumer.SCREEN, Int.MAX_VALUE, Int.MIN_VALUE, 0, false, false))
    }
}
