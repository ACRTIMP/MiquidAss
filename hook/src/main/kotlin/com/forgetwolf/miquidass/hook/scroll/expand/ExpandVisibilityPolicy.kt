package com.forgetwolf.miquidass.hook.scroll.expand

import kotlin.math.ceil

/** Predicts the unstacked destination, never feeds clipped/scaled screen bounds back into layout. */
internal object ExpandVisibilityPolicy {
    data class Row(val linearTop: Double, val height: Double)
    data class Decision(val target: Int?, val parent: Boolean, val reason: String)

    fun decide(own: Int, range: Int, top: Double, bottom: Double, stackY: Double,
               scrim: Double, row: Row, parent: Row? = null): Decision {
        val values = listOf(top, bottom, stackY, scrim, row.linearTop, row.height) +
            (parent?.let { listOf(it.linearTop, it.height) } ?: emptyList())
        if (values.any { !it.isFinite() } || bottom <= top || own < 0 || range < own ||
            scrim < 0 || row.linearTop < 0 || row.height <= 0 ||
            (parent != null && (parent.linearTop < 0 || parent.height <= 0)))
            return Decision(null, false, "invalid-geometry")
        val available = bottom - top
        val useParent = parent != null && parent.height <= available
        val selected = if (useParent) requireNotNull(parent) else row
        val predictedTop = stackY + scrim + selected.linearTop
        // Tall targets reveal their beginning; fitting groups get priority, subject to range.
        val absolute = if (selected.height > available) predictedTop - top
            else predictedTop + selected.height - bottom
        if (!absolute.isFinite() || absolute > Int.MAX_VALUE) return Decision(null, useParent, "target-overflow")
        // predictedTop is in unscrolled layout coordinates, not a clipped/scaled screen Y.
        // absolute is the destination own. Neither add nor subtract the existing own again.
        val target = ceil(absolute.coerceAtLeast(0.0)).coerceAtMost(range.toDouble()).toInt()
        return if (target > own) Decision(target, useParent, if (absolute > range) "range-limited" else "reveal")
        else Decision(null, useParent, "already-visible")
    }
}
