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

}
