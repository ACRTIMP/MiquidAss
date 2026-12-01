package com.forgetwolf.miquidass.core.legacy

import org.junit.Assert.*
import org.junit.Test

class NativeCardRulesTest {
    @Test fun expandedGroupDoesNotKeepH4NumberHighlightState() {
        assertTrue(NativeCardRules.showNumber(false, 2))
        assertFalse(NativeCardRules.showNumber(true, 2))
        assertFalse(NativeCardRules.showNumber(false, 1))
        assertFalse(NativeCardRules.showNumber(false, 0))
        assertTrue(NativeCardRules.showNumber(false, 120))
    }

    @Test fun scrollOptOutNeverSuppressesShadeDozeOrBypass() {
        assertTrue(NativeCardRules.blockScroll(true, false, 0f, false))
        assertFalse(NativeCardRules.blockScroll(false, false, 0f, false))
        assertFalse(NativeCardRules.blockScroll(true, true, 0f, false))
        assertFalse(NativeCardRules.blockScroll(true, false, 0.01f, false))
        assertFalse(NativeCardRules.blockScroll(true, false, 0f, true))
    }
}
