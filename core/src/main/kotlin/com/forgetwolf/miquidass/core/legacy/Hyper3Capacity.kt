package com.forgetwolf.miquidass.core.legacy

/** Translated H3 rules. Source methods and H4 adaptations: docs/hyper3-capacity.md. */
object Hyper3Capacity {
    data class Row(val unconstrained: Float, val minimum: Float, val gapBefore: Float,
        val keepFullHeight: Boolean = false)
    data class Result(val count: Int, val saveSpace: Boolean)

    fun available(height: Float, bottom: Float, top: Float, fingerprintTop: Float?,
        magazineHeight: Float, indicationTop: Float?): Float {
        var reserved = if (fingerprintTop != null && fingerprintTop > 0f) bottom - fingerprintTop else 0f
        if (magazineHeight != 0f) reserved = maxOf(reserved, magazineHeight)
        if (indicationTop != null) reserved = maxOf(reserved, bottom - indicationTop)
        return height - reserved - top
    }

    fun count(rows: List<Row>, available: Float, shelf: Float, extraShelf: Boolean,
        mediaInSingleShade: Boolean, maximum: Int): Result {
        require(available.isFinite() && shelf.isFinite() && shelf >= 0f)
        rows.forEach { require(it.unconstrained.isFinite() && it.minimum.isFinite() &&
            it.gapBefore.isFinite() && it.unconstrained >= 0 && it.minimum >= 0 && it.gapBefore >= 0) }
        val extra = if (extraShelf) shelf else 0f
        if (available + extra <= 0f) return Result(0, false)
        fun fitting(compact: Boolean): Int {
            var height = 0f
            var count = -1
            for (index in 0..rows.size) {
                if (index > 0) {
                    val row = rows[index - 1]
                    height += (if (compact || !row.keepFullHeight) row.minimum else row.unconstrained) + row.gapBefore
                }
                val shelfWithGap = if (index == rows.size) 0f else shelf + rows[index].gapBefore
                val fits = if (shelfWithGap == 0f) height <= available
                    else height + shelfWithGap <= available + extra
                if (!fits) break
                count = index
            }
            return count
        }
        var count = fitting(false)
        val compact = count < if (mediaInSingleShade) 2 else 1
        if (compact) count = fitting(true)
        return Result(maxOf(0, minOf(count, if (maximum < 0) Int.MAX_VALUE else maximum)), compact)
    }
}
