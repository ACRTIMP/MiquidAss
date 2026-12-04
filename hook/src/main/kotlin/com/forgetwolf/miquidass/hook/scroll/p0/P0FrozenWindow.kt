package com.forgetwolf.miquidass.hook.scroll.p0

/** Proof of the host skip branch: the window endpoint is retained, not a module W write. */
internal object P0FrozenWindow {
    fun gesture(interactive: Boolean, swipingUp: Boolean, flinging: Boolean, flingRequired: Boolean): Boolean =
        interactive && (swipingUp || (flinging && flingRequired))

    fun verified(before: Float, after: Float, actualHeight: Float, expectedHeight: Float,
                 getterReads: Int, stillFrozen: Boolean): Boolean =
        before.isFinite() && before >= 0f && after == before &&
            actualHeight.isFinite() && actualHeight >= 0f && expectedHeight.isFinite() &&
            actualHeight == expectedHeight && getterReads == 0 && stillFrozen
}
