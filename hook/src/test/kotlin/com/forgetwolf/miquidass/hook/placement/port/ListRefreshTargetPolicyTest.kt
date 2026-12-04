package com.forgetwolf.miquidass.hook.placement.port

import org.junit.Assert.*
import org.junit.Test

class ListRefreshTargetPolicyTest {
    @Test fun heightOnlyRefreshPreservesScrolledTopAcrossSleep() {
        val target = ListRefreshTargetPolicy.contentChange(719f, 331f, true, false)!!
        assertEquals(388, (719f - target).toInt())
        assertEquals(344f, ListRefreshTargetPolicy.contentChange(719f, 344f, true, false)!!, 0f)
        val fractional = ListRefreshTargetPolicy.contentChange(719.5f, 331.5f, true, false)!!
        assertEquals(388, (719.5f.toInt() - fractional).toInt())
    }
    @Test fun structuralChangeAndEmptyDoNotRetainOldPosition() {
        assertEquals(719f, ListRefreshTargetPolicy.contentChange(719f, 331f, false, false)!!, 0f)
        assertEquals(719f, ListRefreshTargetPolicy.contentChange(719f, 331f, true, true)!!, 0f)
        assertEquals(840f, ListRefreshTargetPolicy.contentChange(840f, 900f, true, false)!!, 0f)
    }
    @Test fun normalWakeUsesCurrentOriginAndCurrentLegalOwn() {
        assertEquals(331f, ListRefreshTargetPolicy.normalAod(719f, 388, 388, false)!!, 0f)
        val target = ListRefreshTargetPolicy.normalAod(840.75f, 116, 647, false)!!
        assertEquals(116, (840.75f - target).toInt())
        assertEquals(840.75f, ListRefreshTargetPolicy.normalAod(840.75f, 0, 0, false)!!, 0f)
    }
    @Test fun wakeDoesNotResurrectInvalidOrOutOfRangeScroll() {
        assertNull(ListRefreshTargetPolicy.normalAod(719f, 388, 3, false))
        assertNull(ListRefreshTargetPolicy.normalAod(719f, -1, 388, false))
        assertNull(ListRefreshTargetPolicy.normalAod(719f, 0, -1, false))
        assertNull(ListRefreshTargetPolicy.normalAod(719f, 0, 388, true))
        assertNull(ListRefreshTargetPolicy.normalAod(Float.NaN, 0, 388, false))
        assertNull(ListRefreshTargetPolicy.contentChange(719f, Float.NaN, true, false))
    }
    @Test fun protocolRejectsFloatRoundingInsteadOfCorrectingItWithConstants() {
        assertNull(ListRefreshTargetPolicy.normalAod(33554432f, 1, 10, false))
    }
}
