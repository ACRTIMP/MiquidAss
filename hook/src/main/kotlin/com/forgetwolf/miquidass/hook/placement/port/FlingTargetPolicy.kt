package com.forgetwolf.miquidass.hook.placement.port

/** Bounds only an already selected H4 Folme endpoint; never selects the fling engine. */
internal object FlingTargetPolicy {
    data class Decision(val target: Int?, val delta: Int?, val reason: String)

    fun decide(originalTarget: Int, startY: Int, paramsMax: Int, currentRange: Int): Decision {
        // -1 selects the host's ordinary-scroller branch, not a coordinate to normalize.
        if (originalTarget < 0) return Decision(null, null, "host_fallback")
        if (paramsMax < 0 || currentRange < 0) return Decision(null, null, "invalid_range")
        val limit = minOf(paramsMax, currentRange)
        if (originalTarget <= limit) return Decision(null, null, "in_range")
        val target = limit
        // onFling publishes Float: do not publish a rounded coordinate for an exact Int endpoint.
        if (target.toFloat().toLong() != target.toLong()) return Decision(null, null, "inexact_feedback")
        val delta = target.toLong() - startY.toLong()
        if (delta !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong())
            return Decision(null, null, "delta_overflow")
        // startY may already exceed range: this is the inspected C1 path, not proof of unlock.
        return Decision(target, delta.toInt(), "bounded_target")
    }
}
