package com.forgetwolf.miquidass.hook.placement.port

/** Arithmetic and single-start ownership for one synchronous ACTION_UP. */
internal object NumberHandoff {
    data class Motion(val start: Int, val delta: Int, val end: Int)
    fun motion(own: Int, over: Float, end: Int): Motion? {
        if (own > 0 || end > 0 || !over.isFinite() || over < 0f ||
            over.toDouble() > Int.MAX_VALUE.toDouble()) return null
        val start = -over.toInt()
        val delta = end.toLong() - start.toLong()
        if (delta !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) return null
        return Motion(start, delta.toInt(), end)
    }

    class Lease {
        private var generation = 0L
        private var started: Long? = null
        private var committed = false
        fun changed(): Long { committed = false; return ++generation }
        fun started(generation: Long, completed: Boolean) {
            if (completed && generation == this.generation) started = generation
        }
        fun commit(): Boolean {
            committed = ready()
            return committed
        }
        fun ready() = started == generation
        fun valid() = committed && started == generation
    }
}
