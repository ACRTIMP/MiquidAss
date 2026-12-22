package com.forgetwolf.miquidass.hook.placement.port

/** Reset owns a non-increasing top animation, including duplicate fractional/zero frames. */
internal object NumberResetPolicy {
    fun projection(previous: Float, next: Float): Int? {
        if (!previous.isFinite() || !next.isFinite() || next < 0f || next > previous ||
            next.toDouble() > Int.MAX_VALUE.toDouble()) return null
        return -next.toInt()
    }
    fun paired(own: Int, over: Float): Boolean = own < 0 &&
        projection(over, over)?.toLong() == own.toLong()
}
