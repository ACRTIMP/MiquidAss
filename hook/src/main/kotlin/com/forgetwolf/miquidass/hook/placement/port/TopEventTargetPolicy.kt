package com.forgetwolf.miquidass.hook.placement.port

/** Converts an event's desired scroll position to the H4 updateTop argument protocol.
 * H4 computes delta before resetting negative ownScrollY, then starts at max(own, 0).
 * Bounds, owner identity and lifecycle validation belong to the caller.
 */
internal object TopEventTargetPolicy {
    enum class Event { HANDS_UP, CLICK_SHOW_LIST }

    data class Decision(val target: Float?, val reason: String)
    data class NumberTarget(val rootTop: Float, val nativeTarget: Float)

    fun decide(
        event: Event,
        topPadding: Int,
        ownScrollY: Int,
        scrollRange: Int,
        ordinaryKeyguard: Boolean = true,
        numberTarget: NumberTarget? = null,
        listTarget: NumberTarget? = null,
    ): Decision {
        if (!ordinaryKeyguard) return Decision(null, "phase")
        if (topPadding < 0 || scrollRange < 0) return Decision(null, "invalid_geometry")
        // Bottom over-scroll may be part of unlock. Do not clamp or retain it ourselves.
        if (ownScrollY > scrollRange) return Decision(null, "bottom_overscroll")
        val currentTop = topPadding.toLong() - ownScrollY.toLong()
        if (currentTop !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            return Decision(null, "coordinate_overflow")
        }
        val native = numberTarget ?: listTarget
        val desired = if (native != null) {
            if ((numberTarget != null && (event != Event.HANDS_UP || listTarget != null)) ||
                (listTarget != null && event != Event.CLICK_SHOW_LIST) ||
                !native.rootTop.isFinite() || native.rootTop < 0f ||
                !native.nativeTarget.isFinite() || native.nativeTarget == Float.MAX_VALUE)
                return Decision(null, "invalid_number_target")
            val offset = native.rootTop - native.nativeTarget
            if (!offset.isFinite() || offset.toDouble() < Int.MIN_VALUE.toDouble() ||
                offset.toDouble() > Int.MAX_VALUE.toDouble()) return Decision(null, "coordinate_overflow")
            offset.toInt()
        } else when (event) {
            Event.HANDS_UP -> ownScrollY.coerceAtLeast(0)
            Event.CLICK_SHOW_LIST -> 0
        }
        if (listTarget != null && desired !in 0..scrollRange) return Decision(null, "list_target_outside_range")
        val argument = (currentTop + ownScrollY.coerceAtLeast(0).toLong() - desired.toLong()).toFloat()
        // Model the inspected host's int -> float subtraction and truncation, without epsilon.
        // If conversion cannot express this result, leave the host argument untouched.
        val rawDelta = currentTop.toInt().toFloat() - argument
        if (!rawDelta.isFinite() || rawDelta.toDouble() < Int.MIN_VALUE.toDouble() ||
            rawDelta.toDouble() > Int.MAX_VALUE.toDouble()) return Decision(null, "coordinate_overflow")
        val delta = rawDelta.toInt()
        val finalScroll = ownScrollY.coerceAtLeast(0).toLong() + delta.toLong()
        if (finalScroll != desired.toLong()) return Decision(null, "inexact_target")
        return Decision(argument, "adapted")
    }
}
