package com.forgetwolf.miquidass.core.legacy

/** H3 state decisions; dimensions and H4 view contracts live outside core. */
object NativeCardRules {
    fun showNumber(expanded: Boolean, number: Int) = !expanded && number > 1

    /** Do not suppress shade, doze/AOD, bypass, or the transition into shade. */
    fun blockScroll(keyguard: Boolean, dozing: Boolean, fractionToShade: Float, bypass: Boolean) =
        keyguard && !dozing && fractionToShade == 0f && !bypass
}
