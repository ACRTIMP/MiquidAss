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

    @Test fun numberUsesNativeRootTargetAcrossNegativeStartsAndLocalMargins() {
        for (padding in listOf(769, 750, 640)) {
            for (own in listOf(-508, -1, 0, 73, 374)) {
                val result = TopEventTargetPolicy.decide(handsUp, padding, own, 803,
                    numberTarget = TopEventTargetPolicy.NumberTarget(769f, 1277f))
                assertEquals("adapted", result.reason)
                assertEquals(-508, finalScroll(padding, own, result.target!!))
                if (padding == 769 && own >= 0) assertEquals(1277f, result.target!!, 0f)
            }
        }
    }

    @Test fun numberCanReturnToRootOrChooseAValidPositiveEndpoint() {
        for (native in listOf(769f, 600f, 1277f)) {
            val result = TopEventTargetPolicy.decide(handsUp, 750, -508, 803,
                numberTarget = TopEventTargetPolicy.NumberTarget(769f, native))
            assertEquals((769f - native).toInt(), finalScroll(750, -508, result.target!!))
        }
        // A non-NUMBER native target (e.g. 1510) is deliberately not passed to this policy.
        assertEquals(73, finalScroll(769, 73, TopEventTargetPolicy.decide(handsUp, 769, 73, 803).target!!))
    }

    @Test fun numberDoesNotBypassPhaseGeometryOrNumericRejections() {
        val number = TopEventTargetPolicy.NumberTarget(769f, 1277f)
        assertEquals("phase", TopEventTargetPolicy.decide(handsUp, 769, 0, 803, false, number).reason)
        assertEquals("bottom_overscroll", TopEventTargetPolicy.decide(handsUp, 769, 804, 803, numberTarget = number).reason)
        assertEquals("invalid_number_target", TopEventTargetPolicy.decide(click, 769, 0, 803, numberTarget = number).reason)
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.MAX_VALUE))
            assertNull(TopEventTargetPolicy.decide(handsUp, 769, 0, 803,
                numberTarget = TopEventTargetPolicy.NumberTarget(769f, bad)).target)
        assertEquals("coordinate_overflow", TopEventTargetPolicy.decide(handsUp, 769, 0, 803,
            numberTarget = TopEventTargetPolicy.NumberTarget(Float.MAX_VALUE, 0f)).reason)
        assertEquals("inexact_target", TopEventTargetPolicy.decide(handsUp, 16_777_216, 0, 0,
            numberTarget = TopEventTargetPolicy.NumberTarget(769f, 770f)).reason)
    }
}
