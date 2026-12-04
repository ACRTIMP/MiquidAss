package com.forgetwolf.miquidass.hook.scroll.p0

/** Proof of the host skip branch: the window endpoint is retained, not a module W write. */
internal object P0FrozenWindow {
    enum class Mode { GESTURE, NONINTERACTIVE }

    fun gesture(interactive: Boolean, swipingUp: Boolean, flinging: Boolean, flingRequired: Boolean): Boolean =
        interactive && (swipingUp || (flinging && flingRequired))

    /** Only the observed quiet noninteractive transition; mixed sleep/gesture states stay excluded. */
    fun mode(interactive: Boolean, swipingUp: Boolean, flinging: Boolean, flingRequired: Boolean): Mode? = when {
        gesture(interactive, swipingUp, flinging, flingRequired) -> Mode.GESTURE
        !interactive && !swipingUp && !flinging && !flingRequired -> Mode.NONINTERACTIVE
        else -> null
    }

    fun phaseMatches(expected: Mode?, actual: Mode?, branch: String): Boolean =
        expected != null && expected == actual && branch == "skip"

    fun verified(before: Float, after: Float, actualHeight: Float, expectedHeight: Float,
                 getterReads: Int, stillFrozen: Boolean): Boolean =
        before.isFinite() && before >= 0f && after == before &&
            actualHeight.isFinite() && actualHeight >= 0f && expectedHeight.isFinite() &&
            actualHeight == expectedHeight && getterReads == 0 && stillFrozen
}
