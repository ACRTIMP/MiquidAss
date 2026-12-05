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
    private fun finalOwn(top: Int, own: Int, target: Float): Int =
        own.coerceAtLeast(0) + ((top.toLong() - own).toFloat() - target).toInt()

    @Test fun sharedPaddingConversionIsPreserved() {
        val space = H4AnchorPolicy.space(300f, 1300f)!!
        assertEquals(250, H4AnchorPolicy.layoutTop(space, 300f, 1300f, 250f, 1300f, 250))
        assertEquals(250, H4AnchorPolicy.layoutTop(space, 300f, 1300f, 250.75f, 1300f, 250))
    }
    @Test fun partiallyPublishedGeometryDoesNotProduceATarget() {
        val space = H4AnchorPolicy.space(300f, 1300f)!!
        assertNull(H4AnchorPolicy.layoutTop(space, 290f, 1300f, 250f, 1300f, 250))
        assertNull(H4AnchorPolicy.layoutTop(space, 300f, 1300f, 250f, 1200f, 250))
        assertNull(H4AnchorPolicy.layoutTop(space, 300f, 1300f, 250f, 1300f, 240))
        assertNull(H4AnchorPolicy.layoutTop(space, 300f, 1300f, Float.NaN, 1300f, 250))
    }

    @Test fun entryTargetsThePublishedLayoutOrigin() {
        val target = H4AnchorPolicy.target(300, 120, 500, false, false)!!
        assertEquals(300f, target, 0f)
        assertEquals(0, finalOwn(300, 120, target))
    }
    @Test fun membershipStableContentRefreshPreservesLegalBrowse() {
        val target = H4AnchorPolicy.target(300, 120, 500, true, false)!!
        assertEquals(180f, target, 0f)
        assertEquals(120, finalOwn(300, 120, target))
    }
    @Test fun negativeScrollEntryAccountsForHostResetOrdering() {
        val target = H4AnchorPolicy.target(300, -80, 500, false, false)!!
        assertEquals(380f, target, 0f)
        assertEquals(0, finalOwn(300, -80, target))
    }
    @Test fun dragFlingOrBottomUnlockRemainWithHost() {
        assertNull(H4AnchorPolicy.target(300, 100, 500, true, true))
        assertNull(H4AnchorPolicy.target(300, 510, 500, true, false))
        assertNull(H4AnchorPolicy.target(-1, 0, 500, false, false))
    }
    @Test fun legalBrowsePositionsArePreservedAcrossViewportSizes() {
        for (top in listOf(0, 100, 1000)) for (range in listOf(0, 30, 800))
            for (own in listOf(0, range / 2, range)) {
                val target = H4AnchorPolicy.target(top, own, range, true, false)!!
                assertEquals(own, finalOwn(top, own, target))
            }
    }
}
