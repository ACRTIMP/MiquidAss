package com.forgetwolf.miquidass.hook.fix

import org.junit.Assert.*
import org.junit.Test

class WallpaperRequestPolicyTest {
    @Test fun publicationBeforeDozingCanContinueButUnrelatedShowingCannot() {
        assertTrue(WallpaperRequestPolicy.permits(true, false, true, false, false, false, true, false, false))
        assertFalse(WallpaperRequestPolicy.permits(true, false, true, false, false, false, false, false, false))
        assertTrue(WallpaperRequestPolicy.permits(true, false, true, false, false, false, false, false, true))
    }

    @Test fun exitAndUnknownStatesNeverAuthorizeEvenASourceEvent() {
        for (value in listOf(true, null)) {
            assertFalse(WallpaperRequestPolicy.permits(true, false, true, value, false, false, true, true, true))
            assertFalse(WallpaperRequestPolicy.permits(true, false, true, false, value, false, true, true, true))
            assertFalse(WallpaperRequestPolicy.permits(true, false, true, false, false, value, true, true, true))
        }
        assertFalse(WallpaperRequestPolicy.permits(true, true, true, false, false, false, true, true, true))
        assertFalse(WallpaperRequestPolicy.permits(false, false, true, false, false, false, true, true, true))
        assertFalse(WallpaperRequestPolicy.permits(true, false, false, false, false, false, true, true, true))
    }
}
