package com.forgetwolf.miquidass.hook.placement.anchor

import com.forgetwolf.miquidass.hook.placement.port.TopEventTargetPolicy
import org.junit.Assert.*
import org.junit.Test

class H4PositionPolicyTest {
    @Test fun defaultNumberPreservesNativeEndpointAcrossDirectAndScreenStarts() {
        // Captured mixed focus/normal SHOW_NUMBER: 1878 - 864 - 19 = 995.
        for (start in listOf(-226, 0, 148, 473)) {
            val p = H4PositionPolicy.coordinateOnly(769, 995f, start)!!
            assertEquals(-226, p.desiredOwn)
            assertEquals(-226, direct(p))
            assertEquals(-226, screen(p, start))
        }
        // No-focus, focus-only and temporary clicked LIST endpoints stay distinct.
        for (target in listOf(1859f, 995f, 769f, 621f)) {
            val p = H4PositionPolicy.coordinateOnly(769, target, 0)!!
            assertEquals(target, p.target, 0f)
            assertEquals((769f - target).toInt(), screen(p, 0))
        }
    }

    @Test fun screenNativeEndpointRejectsTruncationMismatchAndOverflow() {
        // Direct truncates -0.5 to zero; screen from minus one publishes minus one.
        assertNotNull(H4PositionPolicy.coordinateOnly(769, 769.5f))
        assertNull(H4PositionPolicy.coordinateOnly(769, 769.5f, -1))
        assertNull(H4PositionPolicy.coordinateOnly(769, Float.NaN, 0))
        assertNull(H4PositionPolicy.coordinateOnly(769, Float.MAX_VALUE, 0))
        assertNull(H4PositionPolicy.coordinateOnly(Int.MAX_VALUE, -10000f, 0))
    }
    private fun direct(p: H4PositionPolicy.Position) = (p.origin.toFloat() - p.target).toInt()
    private fun screen(p: H4PositionPolicy.Position, start: Int) =
        start + ((p.origin.toFloat() - start.toFloat()) - p.target).toInt()

    @Test fun fullAodOffHandsGestureToScreenAnimationWithoutOpeningOtherOwners() {
        for (dragging in listOf(false, true)) for (bottom in listOf(false, true)) {
            assertFalse(H4PositionPolicy.blocked(H4PositionPolicy.Consumer.SCREEN,
                dragging, true, bottom, false, false, fullAodScreenOff = true))
            assertTrue(H4PositionPolicy.blocked(H4PositionPolicy.Consumer.SCREEN,
                dragging, false, bottom, true, false, fullAodScreenOff = true))
            assertTrue(H4PositionPolicy.blocked(H4PositionPolicy.Consumer.SCREEN,
                dragging, false, bottom, false, true, fullAodScreenOff = true))
            assertEquals(dragging || bottom, H4PositionPolicy.blocked(H4PositionPolicy.Consumer.SCREEN,
                dragging, false, bottom, false, false, fullAodScreenOff = false))
        }
        for (kind in listOf(H4PositionPolicy.Consumer.DIRECT, H4PositionPolicy.Consumer.CONTENT)) {
            assertTrue(H4PositionPolicy.blocked(kind, true, false, true, false, false,
                fullAodScreenOff = true))
        }
    }

    @Test fun heldScreenOffPairsEveryStartToZeroIncludingObservedSplitCoordinates() {
        val oldNativeOrigin = 1859
        val oldNativeTarget = 1577.5988f
        assertEquals(281, (oldNativeOrigin - oldNativeTarget).toInt())
        for (own in listOf(-355, 0, 281, 473, 900)) {
            val busy = H4PositionPolicy.blocked(H4PositionPolicy.Consumer.SCREEN,
                true, false, true, false, false, fullAodScreenOff = true)
            val p = H4PositionPolicy.decide(H4PositionPolicy.Consumer.SCREEN,
                769, own, 0, false, busy)!!
            assertEquals(769, p.origin)
            assertEquals(769f, p.target, 0f)
            assertEquals(0, screen(p, own))
        }
    }

    @Test fun busyDirectKeepsHostTargetInsteadOfResettingBrowseToZero() {
        for (hostTarget in listOf(896f, 769f, 641.75f, 296f)) {
            val p = H4PositionPolicy.coordinateOnly(769, hostTarget)!!
            assertEquals(hostTarget, p.target, 0f)
            assertEquals((769f - hostTarget).toInt(), direct(p))
            assertNotEquals((1859f - hostTarget).toInt(), direct(p))
        }
    }

    @Test fun fullAodConsumersHaveExplicitQualificationWithoutShowingGate() {
        for (screenOn in listOf(false, true)) {
            val full = H4PositionPolicy.screenConsumer(true, screenOn)!!
            assertEquals(H4AnchorPolicy.Qualification.FULL_AOD_SCREEN, H4PositionPolicy.qualification(full))
            assertFalse(H4PositionPolicy.qualification(full).requiresShowing)
        }
        assertEquals(H4AnchorPolicy.Qualification.FULL_AOD_CONTENT,
            H4PositionPolicy.qualification(H4PositionPolicy.Consumer.FULL_AOD_CONTENT))
        assertFalse(H4PositionPolicy.qualification(H4PositionPolicy.Consumer.FULL_AOD_CONTENT).requiresShowing)
        val normalWake = H4PositionPolicy.screenConsumer(false, true)!!
        assertEquals(H4AnchorPolicy.Qualification.ORDINARY, H4PositionPolicy.qualification(normalWake))
        assertTrue(H4PositionPolicy.qualification(normalWake).requiresShowing)
        assertNull(H4PositionPolicy.screenConsumer(false, false))
        assertTrue(H4PositionPolicy.qualification(H4PositionPolicy.Consumer.CONTENT).requiresShowing)
        assertTrue(H4PositionPolicy.qualification(H4PositionPolicy.Consumer.DIRECT).requiresShowing)
    }

    @Test fun earlyScreenStillNeedsValidRootSpaceAndRespectsBusyChecks() {
        val root = H4AnchorPolicy.space(413f, 1010f)!!
        val p = H4PositionPolicy.decide(H4PositionPolicy.Consumer.SCREEN, root.top.toInt(), 87, 0, false, false)!!
        assertEquals(413, p.origin)
        assertEquals(413f, p.target, 0f)
        assertEquals(0, screen(p, 87))
        assertNull(H4AnchorPolicy.space(Float.NaN, 1010f))
        assertNull(H4AnchorPolicy.space(413f, 413f))
        assertNull(H4PositionPolicy.decide(H4PositionPolicy.Consumer.SCREEN, root.top.toInt(), 87, 0, false, true))
    }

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

    @Test fun sameMemberContentKeepsBrowseAndClampsAfterRangeShrinks() {
        for (own in listOf(0, 120, 500)) {
            val p = H4PositionPolicy.decide(H4PositionPolicy.Consumer.CONTENT, 300, own, 500, true, false)!!
            assertEquals(own, direct(p))
        }
        assertEquals(0, direct(H4PositionPolicy.decide(H4PositionPolicy.Consumer.CONTENT, 300, -80, 500, true, false)!!))
        assertEquals(500, direct(H4PositionPolicy.decide(H4PositionPolicy.Consumer.CONTENT, 300, 501, 500, true, false)!!))
        assertEquals(0, direct(H4PositionPolicy.decide(H4PositionPolicy.Consumer.CONTENT, 300, 501, 500, false, false)!!))
    }

    @Test fun busyContentPairsOriginWithoutReplacingTheHostTarget() {
        // A bottom-origin fallback would turn this into an unrelated large scroll.
        for (top in listOf(251, 413, 902)) {
            for (own in listOf(-80, 0, 127, 1000)) {
                val target = top.toFloat() - own
                val p = H4PositionPolicy.coordinateOnly(top, target)!!
                assertEquals(target, p.target, 0f)
                assertEquals(own, direct(p))
            }
        }
    }

    @Test fun busyPairingDoesNotDisableGestureGatesForOtherProtocols() {
        for (kind in H4PositionPolicy.Consumer.entries) {
            val busy = H4PositionPolicy.blocked(kind, false, false, true, false, false)
            if (kind == H4PositionPolicy.Consumer.FULL_AOD_CONTENT) {
                assertFalse(busy)
                assertEquals(0, direct(H4PositionPolicy.decide(kind, 413, 127, 500, true, busy)!!))
            } else {
                assertTrue(busy)
                assertNull(H4PositionPolicy.decide(kind, 413, 127, 500, true, busy))
            }
        }
        // Ordinary busy consumers can separately select coordinate-only pairing.
        val paired = H4PositionPolicy.coordinateOnly(413, 286f)!!
        assertEquals(127, direct(paired))
    }

    @Test fun busyContentKeepsFractionalHostTargetAndRejectsInvalidArithmetic() {
        val p = H4PositionPolicy.coordinateOnly(413, 285.75f)!!
        assertEquals(285.75f, p.target, 0f)
        assertEquals(127, direct(p))
        for (invalid in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE))
            assertNull(H4PositionPolicy.coordinateOnly(413, invalid))
        assertNull(H4PositionPolicy.coordinateOnly(-1, 0f))
        assertNull(H4PositionPolicy.coordinateOnly(Int.MAX_VALUE, -1f))
    }

    @Test fun shrinkingContentRetainsTheNearestLegalEdgeIncludingEmptyRange() {
        for (range in listOf(0, 17, 99, 350)) {
            val p = H4PositionPolicy.decide(H4PositionPolicy.Consumer.CONTENT, 413, 400, range, true, false)!!
            assertEquals(range, direct(p))
        }
        for (kind in listOf(H4PositionPolicy.Consumer.SCREEN, H4PositionPolicy.Consumer.DIRECT)) {
            val p = H4PositionPolicy.decide(kind, 413, 400, 350, true, false)!!
            assertEquals(0, if (kind == H4PositionPolicy.Consumer.SCREEN) screen(p, 400) else direct(p))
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
            assertEquals(kind != H4PositionPolicy.Consumer.SCREEN && kind != H4PositionPolicy.Consumer.FULL_AOD_CONTENT,
                H4PositionPolicy.blocked(kind, false, true, false, false, false))
            assertEquals(kind != H4PositionPolicy.Consumer.FULL_AOD_CONTENT,
                H4PositionPolicy.blocked(kind, true, false, false, false, false))
            assertEquals(kind != H4PositionPolicy.Consumer.FULL_AOD_CONTENT,
                H4PositionPolicy.blocked(kind, false, false, true, false, false))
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
    @Test fun fullAodContentUsesDirectZeroEndpointDuringBothStaticAndMovingContentUpdates() {
        val kind = H4PositionPolicy.Consumer.FULL_AOD_CONTENT
        for (own in listOf(-355, 0, 374, 900)) {
            val p = H4PositionPolicy.decide(kind, 769, own, 0, true,
                H4PositionPolicy.blocked(kind, true, true, true, false, false))!!
            assertEquals(0, direct(p))
            for (start in listOf(-355, 0, 374)) assertEquals(0, start + (direct(p) - start))
        }
        assertTrue(H4PositionPolicy.blocked(kind, false, false, false, true, false))
        assertTrue(H4PositionPolicy.blocked(kind, false, false, false, false, true))
    }

}
