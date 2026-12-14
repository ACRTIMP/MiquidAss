package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class HeaderlessEndMarginStateTest {
    private val undefined = Int.MIN_VALUE
    private fun v(start: Int = undefined, end: Int = undefined, left: Int = 0, right: Int = 0) =
        HeaderlessEndMarginState.Values(start, end, left, right)

    @Test fun undefinedEndAndPhysicalMarginsAreRestored() {
        val host = v(left = 9, right = 17)
        val applied = v(end = 80, right = 80)
        assertEquals(host, HeaderlessEndMarginState(host, applied, false).restore(applied, false))
    }
    @Test fun directionChangeDoesNotLeaveOurMarginOnTheOtherSide() {
        val host = v(left = 9, right = 17)
        val applied = v(end = 80, right = 80)
        val rtl = v(end = 80, left = 80)
        assertEquals(host, HeaderlessEndMarginState(host, applied, false).restore(rtl, true))
        assertEquals(host, HeaderlessEndMarginState(host, rtl, true).restore(applied, false))
    }
    @Test fun aNewHostEndIsNotRolledBack() {
        val state = HeaderlessEndMarginState(v(end = 30, right = 30), v(end = 80, right = 80), false)
        val hostUpdate = v(end = 120, right = 120)
        assertEquals(hostUpdate, state.restore(hostUpdate, false))
    }
    @Test fun hostPhysicalAndStartWritesSurvive() {
        val state = HeaderlessEndMarginState(v(start = 10, end = 30, left = 10, right = 30),
            v(start = 10, end = 80, left = 10, right = 80), false)
        assertEquals(v(start = 24, end = 30, left = 24, right = 30),
            state.restore(v(start = 24, end = 80, left = 24, right = 80), false))
        assertEquals(v(start = 10, end = 30, left = 10, right = 115),
            state.restore(v(start = 10, end = 80, left = 10, right = 115), false))
    }
}
