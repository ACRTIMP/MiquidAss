package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class HeaderlessEndPolicyTest {
    @Test fun existingImageReservationIsNotAddedToButtonSpace() {
        assertEquals(220, HeaderlessEndPolicy.margin(220, 130, 40, 400))
        assertEquals(90, HeaderlessEndPolicy.margin(0, 130, 40, 400))
    }
    @Test fun countGrowthAndShrinkUseTheHostBaselineEachTime() {
        assertEquals(150, HeaderlessEndPolicy.margin(0, 190, 40, 400))
        assertEquals(80, HeaderlessEndPolicy.margin(0, 120, 40, 400))
        assertEquals(0, HeaderlessEndPolicy.margin(0, 0, 40, 400))
    }
    @Test fun occupiedInnerEndIsAlreadyPartOfTextAvoidance() {
        assertEquals(0, HeaderlessEndPolicy.margin(0, 100, 110, 400))
        assertEquals(80, HeaderlessEndPolicy.margin(0, 120, 40, 400))
    }
    @Test fun invalidOrExhaustedWidthDoesNotTurnIntoForcedZeroTextWidth() {
        assertNull(HeaderlessEndPolicy.margin(0, 190, 40, 100))
        assertNull(HeaderlessEndPolicy.margin(-1, 190, 40, 400))
        assertNull(HeaderlessEndPolicy.margin(0, 190, -1, 400))
        assertNull(HeaderlessEndPolicy.margin(0, 190, 40, -1))
        assertNull(HeaderlessEndPolicy.margin(Int.MAX_VALUE, Int.MAX_VALUE, 0, 400))
    }
}
