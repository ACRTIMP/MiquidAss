package com.forgetwolf.miquidass.hook.fix

import org.junit.Assert.*
import org.junit.Test

class FingerprintIconPolicyTest {
    @Test fun hidesOnlyThreeKnownLockscreenIcons() {
        for (entry in listOf("finger_circle_image_normal", "finger_circle_image_light", "finger_circle_image_aod")) {
            assertTrue(FingerprintIconPolicy.hide(true, false, "com.android.systemui", entry))
            assertFalse(FingerprintIconPolicy.hide(false, false, "com.android.systemui", entry))
            assertFalse(FingerprintIconPolicy.hide(true, true, "com.android.systemui", entry))
            assertFalse(FingerprintIconPolicy.hide(true, false, "other.package", entry))
        }
    }

    @Test fun leavesEnrollmentAppVerificationAndAnimationFramesAlone() {
        for (entry in listOf("finger_circle_image_grey", "finger_circle_image_grey_enroll", "finger_recognizing_anim", "unknown")) {
            assertFalse(FingerprintIconPolicy.hide(true, false, "com.android.systemui", entry))
        }
    }
}
