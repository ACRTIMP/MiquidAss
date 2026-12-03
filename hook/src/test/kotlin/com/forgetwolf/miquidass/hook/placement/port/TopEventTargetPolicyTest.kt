package com.forgetwolf.miquidass.hook.placement.port

import org.junit.Assert.*
import org.junit.Test

class TopEventTargetPolicyTest {
    private val handsUp = TopEventTargetPolicy.Event.HANDS_UP
    private val click = TopEventTargetPolicy.Event.CLICK_SHOW_LIST

    private fun finalScroll(top: Int, own: Int, target: Float): Int =
        own.coerceAtLeast(0) + ((top - own).toFloat() - target).toInt()

    @Test fun handsUpPreservesBrowsingAndUsesHostResetForNegativeScroll() {
        for (top in listOf(0, 173, 719, 1021)) {
            for (own in listOf(-521, -1, 0, 1, 213, 803)) {
                val decision = TopEventTargetPolicy.decide(handsUp, top, own, 803)
                assertNotNull(decision.target)
                assertEquals(own.coerceAtLeast(0), finalScroll(top, own, decision.target!!))
            }
        }
    }

    @Test fun clickReturnsToTopFromEitherSideOfTheOrigin() {
        for (top in listOf(0, 173, 719, 1021)) {
            for (own in listOf(-521, -1, 0, 1, 213, 803)) {
                val decision = TopEventTargetPolicy.decide(click, top, own, 803)
                assertNotNull(decision.target)
                assertEquals(0, finalScroll(top, own, decision.target!!))
            }
        }
    }

    @Test fun bottomUnlockAndUnknownGeometryRemainHostOwned() {
        assertEquals("bottom_overscroll", TopEventTargetPolicy.decide(handsUp, 719, 804, 803).reason)
        assertNull(TopEventTargetPolicy.decide(click, 719, 804, 803).target)
        assertEquals("phase", TopEventTargetPolicy.decide(handsUp, 719, 0, 0, false).reason)
        assertNull(TopEventTargetPolicy.decide(handsUp, -1, 0, 0).target)
        assertNull(TopEventTargetPolicy.decide(handsUp, 719, 0, -1).target)
    }

    @Test fun unrepresentableCoordinatesDoNotGetPixelCompensations() {
        assertEquals("coordinate_overflow", TopEventTargetPolicy.decide(handsUp, Int.MAX_VALUE, -1, 0).reason)
        assertEquals("inexact_target", TopEventTargetPolicy.decide(click, 16_777_217, 1, 1).reason)
    }
}
