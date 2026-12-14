package com.forgetwolf.miquidass.hook.cards

/** Logical-end coordinates. Existing image reservations are a lower bound, never added twice. */
internal object HeaderlessEndPolicy {
    fun margin(hostEnd: Int, buttonSpace: Int, existingInnerEnd: Long, maximumEnd: Long): Int? {
        if (hostEnd < 0 || buttonSpace < 0 || existingInnerEnd < 0 || maximumEnd < 0) return null
        val result = maxOf(hostEnd.toLong(), buttonSpace.toLong() - existingInnerEnd)
        return result.takeIf { it <= maximumEnd && it <= Int.MAX_VALUE }?.toInt()
    }
}
