package com.forgetwolf.miquidass.hook.placement.anchor

import org.junit.Assert.*
import org.junit.Test

class H4AnchorPolicyTest {
    @Test fun geometryRejectsInvalidAndUnreadyHostValues() {
        assertEquals(H4AnchorPolicy.Space(300f, 1300f), H4AnchorPolicy.space(300f, 1300f))
        assertNull(H4AnchorPolicy.space(0f, 100f))
        assertNull(H4AnchorPolicy.space(500f, 100f))
        assertNull(H4AnchorPolicy.space(Float.NaN, 100f))
    }
    @Test fun sharedPaddingConversionIsPreserved() {
        val space = H4AnchorPolicy.space(300f, 1300f)!!
        assertEquals(250, H4AnchorPolicy.localTop(space, 50))
        assertEquals(220, H4AnchorPolicy.localTop(space, 80))
        assertEquals(250, H4AnchorPolicy.localTop(H4AnchorPolicy.Space(300.75f, 1300f), 50))
        assertNull(H4AnchorPolicy.localTop(space, 301))
    }

    @Test fun gesturesRequireTheCompletedHostPairAndAppliedPadding() {
        val source = H4AnchorPolicy.Space(300.75f, 1300f)
        val local = H4AnchorPolicy.Space(250.75f, 1300f)
        val published = H4AnchorPolicy.sharedPublication(true, source, 50, local)!!
        // NSSL.updateTopPadding truncates the host float; a nonzero margin stays part of the pair.
        assertEquals(250, H4AnchorPolicy.gestureTop(source, published, 250))
        assertNull(H4AnchorPolicy.gestureTop(source, published, 300))
        assertNull(H4AnchorPolicy.gestureTop(source.copy(top = 301f), published, 250))
        assertNull(H4AnchorPolicy.gestureTop(source.copy(bottom = 1400f), published, 250))
    }

    @Test fun sharedPairsRejectMixedPublicationsAndNonKeyguardBranches() {
        val source = H4AnchorPolicy.Space(300f, 1300f)
        val local = H4AnchorPolicy.Space(250f, 1300f)
        assertNull(H4AnchorPolicy.sharedPublication(false, source, 50, local))
        assertNull(H4AnchorPolicy.sharedPublication(true, source, 80, local))
        assertNull(H4AnchorPolicy.sharedPublication(true, source, 50, local.copy(bottom = 1200f)))
        assertNull(H4AnchorPolicy.sharedPublication(true, source, 301, local.copy(top = -1f)))
        assertNull(H4AnchorPolicy.sharedPublication(true, source, 50, local.copy(top = Float.NaN)))
        assertNotNull(H4AnchorPolicy.sharedPublication(true, source, 300, local.copy(top = 0f)))
    }

    @Test fun nonKeyguardAndInvalidInputsKeepTheHostProducerBranch() {
        assertNull(H4AnchorPolicy.producerSpace(false, 300f, 1300f))
        assertNull(H4AnchorPolicy.producerSpace(true, 0f, 1300f))
        assertNull(H4AnchorPolicy.producerSpace(true, 300f, 200f))
        assertNull(H4AnchorPolicy.producerSpace(true, Float.MAX_VALUE, Float.POSITIVE_INFINITY))
        assertEquals(H4AnchorPolicy.Space(300f, 1300f), H4AnchorPolicy.producerSpace(true, 300f, 1300f))
    }

    @Test fun producerAndConsumerUseClockSourceInsteadOfDownstreamPublication() {
        // The host may still be displaying the preceding local padding when a screen event arrives.
        val source = H4AnchorPolicy.producerSpace(true, 300f, 1300f)!!
        val finalLocalPadding = H4AnchorPolicy.localTop(source, 50)!!
        val position = H4PositionPolicy.decide(H4PositionPolicy.Consumer.SCREEN,
            source.top.toInt(), 0, 0, false, false)!!
        val own = ((position.origin.toFloat() - 0f) - position.target).toInt()
        assertEquals(0, own)
        // Later publication moves padding, without carrying a bottom-derived scroll residual.
        for (padding in listOf(150, finalLocalPadding)) assertEquals(padding, padding - own)
        assertEquals(250, finalLocalPadding - own)
    }

    @Test fun rootPositionAndLocalGestureCoordinatesDoNotLoseTheMargin() {
        val source = H4AnchorPolicy.producerSpace(true, 300f, 1300f)!!
        val position = H4PositionPolicy.decide(H4PositionPolicy.Consumer.CONTENT,
            source.top.toInt(), 120, 500, true, false)!!
        assertEquals(120, (position.origin.toFloat() - position.target).toInt())
        val local = H4AnchorPolicy.localTop(source, 50)!!
        val gesture = com.forgetwolf.miquidass.hook.placement.port.TopEventTargetPolicy.decide(
            com.forgetwolf.miquidass.hook.placement.port.TopEventTargetPolicy.Event.HANDS_UP,
            local, 120, 500).target!!
        assertEquals(130f, gesture, 0f)
        assertEquals(120, 120 + ((local.toFloat() - 120) - gesture).toInt())
    }

}
