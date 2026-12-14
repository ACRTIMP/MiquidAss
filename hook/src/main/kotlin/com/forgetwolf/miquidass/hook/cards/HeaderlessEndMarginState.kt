package com.forgetwolf.miquidass.hook.cards

/** Relative END also changes resolved physical margins. Preserve both across direction changes. */
internal class HeaderlessEndMarginState(
    private val before: Values, private val applied: Values, private val rtl: Boolean,
) {
    data class Values(val start: Int, val end: Int, val left: Int, val right: Int)

    fun restore(current: Values, currentRtl: Boolean): Values {
        // A newer relative-END writer owns its resolved result too.
        if (current.end != applied.end) return current
        val startChanged = current.start != applied.start
        val expectedLeft: Int
        val expectedRight: Int
        if (currentRtl == rtl) {
            expectedLeft = applied.left; expectedRight = applied.right
        } else {
            // Modern RTL-capable MarginLayoutParams resolve undefined sides to zero when
            // at least one relative margin (our END) is defined.
            val start = if (applied.start == Int.MIN_VALUE) 0 else applied.start
            if (currentRtl) { expectedLeft = applied.end; expectedRight = start }
            else { expectedLeft = start; expectedRight = applied.end }
        }
        return Values(current.start, before.end,
            if ((!startChanged || currentRtl) && current.left == expectedLeft) before.left else current.left,
            if ((!startChanged || !currentRtl) && current.right == expectedRight) before.right else current.right)
    }
}
