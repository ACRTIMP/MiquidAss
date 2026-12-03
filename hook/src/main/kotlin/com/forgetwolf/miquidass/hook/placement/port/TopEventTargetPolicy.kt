package com.forgetwolf.miquidass.hook.placement.port

/** Converts an event's desired scroll position to the H4 updateTop argument protocol.
 * H4 computes delta before resetting negative ownScrollY, then starts at max(own, 0).
 * Bounds, owner identity and lifecycle validation belong to the caller.
 */
internal object TopEventTargetPolicy {
    enum class Event { HANDS_UP, CLICK_SHOW_LIST }

    data class Decision(val target: Float?, val reason: String)

    fun decide(
        event: Event,
        topPadding: Int,
        ownScrollY: Int,
        scrollRange: Int,
        ordinaryKeyguard: Boolean = true,
    ): Decision {
        if (!ordinaryKeyguard) return Decision(null, "phase")
        if (topPadding < 0 || scrollRange < 0) return Decision(null, "invalid_geometry")
        // Bottom over-scroll may be part of unlock. Do not clamp or retain it ourselves.
        if (ownScrollY > scrollRange) return Decision(null, "bottom_overscroll")
        val currentTop = topPadding.toLong() - ownScrollY.toLong()
        if (currentTop !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            return Decision(null, "coordinate_overflow")
        }
        val desired = when (event) {
            Event.HANDS_UP -> ownScrollY.coerceAtLeast(0)
            Event.CLICK_SHOW_LIST -> 0
        }
        val argument = when (event) {
            Event.HANDS_UP -> currentTop.toFloat()
            Event.CLICK_SHOW_LIST -> (topPadding.toLong() - ownScrollY.coerceAtMost(0)).toFloat()
        }
        // Model the inspected host's int -> float subtraction and truncation, without epsilon.
        // If conversion cannot express this result, leave the host argument untouched.
        val delta = (currentTop.toInt().toFloat() - argument).toInt()
        val finalScroll = ownScrollY.coerceAtLeast(0).toLong() + delta.toLong()
        if (finalScroll != desired.toLong()) return Decision(null, "inexact_target")
        return Decision(argument, "adapted")
    }
}
