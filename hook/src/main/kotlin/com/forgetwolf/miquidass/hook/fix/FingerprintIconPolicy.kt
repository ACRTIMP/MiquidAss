package com.forgetwolf.miquidass.hook.fix

internal object FingerprintIconPolicy {
    private val icons = setOf("finger_circle_image_normal", "finger_circle_image_light", "finger_circle_image_aod")
    fun hide(keyguard: Boolean, enrolling: Boolean, packageName: String, entry: String): Boolean =
        keyguard && !enrolling && packageName == "com.android.systemui" && entry in icons
}
