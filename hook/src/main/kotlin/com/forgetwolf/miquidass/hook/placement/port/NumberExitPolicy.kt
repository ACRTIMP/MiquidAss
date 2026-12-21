package com.forgetwolf.miquidass.hook.placement.port

/** The row layout uses max(own,0); negative animation coordinates are not touch offsets. */
internal object NumberExitPolicy {
    data class Motion(val start: Int, val delta: Int, val end: Int)
    class CancelPermission {
        private var consumed = false
        fun consume(): Boolean {
            if (consumed) return false
            consumed = true
            return true
        }
    }

    fun cancelKeepsClick(motion: Motion, own: Int, scroll: Float, over: Float,
                        bottom: Float, range: Int, animating: Boolean): Boolean =
        animating && scroll.isFinite() && own < 0 && own >= motion.start &&
            own == scroll.toInt() && motion.end in 0..range &&
            over == -own.toFloat() && bottom == 0f

    fun click(over: Float, end: Int): Motion? {
        if (!over.isFinite() || over < 0f || over.toDouble() > Int.MAX_VALUE.toDouble() || end < 0) return null
        val start = -over.toInt()
        val delta = end.toLong() - start.toLong()
        if (delta > Int.MAX_VALUE) return null
        return Motion(start, delta.toInt(), end)
    }
    fun normalizeForUp(delta: Int, own: Int, over: Float, bottom: Float, finished: Boolean): Boolean =
        delta > 0 && own < 0 && over.isFinite() && over >= 0f && bottom == 0f && finished

    fun topForAnimation(own: Int): Float = if (own < 0) -own.toFloat() else 0f
}
