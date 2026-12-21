package com.forgetwolf.miquidass.hook.diagnostics

/** Sixteen relevant epochs; each has independent detail/key/control allowances. */
internal class NumberResetSampling {
    enum class Result { LINE, LIMIT, SKIP }
    var epoch = 0
        private set
    var exhausted = false
        private set
    val active get() = epoch > 0
    private var seen = 0
    private var detail = 0
    private var key = 0
    private var limitReported = false

    fun arm(relevant: Boolean): Boolean {
        if (exhausted || (!active && !relevant)) return false
        if (!active) epoch = 1
        return true
    }

    fun begin(relevant: Boolean): Boolean {
        if (exhausted || (!active && !relevant)) return false
        if (epoch >= 16) { exhausted = true; return false }
        epoch++
        seen = 0; detail = 0; key = 0; limitReported = false
        return true
    }

    fun write(important: Boolean): Result {
        if (!active || exhausted) return Result.SKIP
        seen++
        // Mode changes and reaching zero have an allowance separate from sampled frames.
        if (important && key < 16) { key++; return Result.LINE }
        if (detail < 96 && (seen <= 16 || seen % 4 == 0)) {
            detail++; return Result.LINE
        }
        if (detail >= 96 && !limitReported) { limitReported = true; return Result.LIMIT }
        return Result.SKIP
    }
}
