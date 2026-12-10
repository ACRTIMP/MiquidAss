package com.forgetwolf.miquidass.hook.fix.color

import org.junit.Assert.*
import org.junit.Test

class ColorRecoveryPolicyTest {
    @Test fun unknownsAndGlassNeverAuthorizeRecovery() {
        assertTrue(ColorRecoveryPolicy.permits(false, false, false, true, false))
        assertTrue(ColorRecoveryPolicy.permits(true, false, false, true, true))
        for (unknownOrTrue in listOf(null, true)) {
            assertFalse(ColorRecoveryPolicy.permits(false, unknownOrTrue, false, true, false))
            assertFalse(ColorRecoveryPolicy.permits(false, false, unknownOrTrue, true, false))
        }
        assertFalse(ColorRecoveryPolicy.permits(null, false, false, true, false))
        assertFalse(ColorRecoveryPolicy.permits(true, false, false, true, false))
        assertFalse(ColorRecoveryPolicy.permits(false, false, false, null, false))
        assertFalse(ColorRecoveryPolicy.permits(false, false, false, false, false))
    }

    @Test fun hostNativePredicateAloneDoesNotAdmitSpecialOrUnknownWrappers() {
        assertTrue(ColorRecoveryPolicy.standardWrapper("NotificationBigTextTemplateViewWrapper"))
        for (name in listOf("NotificationMediaTemplateViewWrapper", "NotificationProgressTemplateViewWrapper",
            "MiuiNotificationDecoratedCustomViewWrapper", "NotificationCallTemplateViewWrapper", "FutureTemplate"))
            assertFalse(ColorRecoveryPolicy.standardWrapper(name))
    }
}
