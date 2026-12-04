package com.forgetwolf.miquidass.hook.scroll.p0

/** Pure stage2 decisions. None of these values writes a host field. */
internal object P0ContentPolicy {
    /** values stay exact for F; windowValues omit only proven presentation-only inputs. */
    data class RowInput(val identity: Any, val showable: Boolean, val values: List<Any>,
                        val windowValues: List<Any>? = null)
    data class Snapshot(val rows: List<RowInput>, val globals: List<Any>, val inputIssue: String? = null) {
        fun collectionSame(other: Snapshot): Boolean {
            val a = rows.filter { it.showable }; val b = other.rows.filter { it.showable }
            return a.size == b.size && a.indices.all { a[it].identity === b[it].identity }
        }
        fun inputsSame(other: Snapshot): Boolean = globals == other.globals && rows.size == other.rows.size &&
            rows.indices.all { rows[it].identity === other.rows[it].identity && rows[it].showable == other.rows[it].showable && rows[it].values == other.rows[it].values }
        // Log association only, NEVER the functional snapshot comparison.
        fun token(): String = rows.fold(1) { hash, row -> 31 * hash + System.identityHashCode(row.identity) }.toUInt().toString(16)
    }
    data class Decision(val applied: Boolean, val reason: String)
    fun choose(v: Float, f: Float?, snapshot: Boolean?, aReady: Boolean): Decision = when {
        !aReady -> Decision(false, "A_unready")
        !v.isFinite() || v < 0f || v.toDouble() > Int.MAX_VALUE.toDouble() -> Decision(false, "invalid_v")
        snapshot == false -> Decision(false, "snapshot_changed")
        snapshot == null -> Decision(false, "snapshot_unverified")
        f == null || !f.isFinite() || f < 0f || f.toDouble() > Int.MAX_VALUE.toDouble() -> Decision(false, "invalid_f")
        f < v -> Decision(false, "smaller_than_v")
        f == v -> Decision(false, "no_op")
        else -> Decision(true, "none")
    }
    fun visibleIntrinsic(scrim: Int, height: Float): Float? {
        if (!height.isFinite() || height < 0f || height.toDouble() > Int.MAX_VALUE.toDouble()) return null
        val sum = scrim.toLong() + height.toInt().toLong()
        return sum.takeIf { it in 0..Int.MAX_VALUE.toLong() }?.toFloat()
    }
    data class HeightItem(val normal: Float, val compact: Float, val shelf: Float) {
        fun height(save: Boolean): Float? = if (listOf(normal, compact, shelf).all { it.isFinite() && it >= 0f })
            ((if (save) compact else normal) + shelf).takeIf { it.isFinite() } else null
    }
    data class Full(val last: HeightItem?, val count: Int, val complete: Boolean,
                    val peak: HeightItem? = null, val peakIndex: Int = -1, val hugeCount: Int = 0,
                    val inputIssue: String? = null) {
        fun height(save: Boolean): Float? = if (complete && inputIssue == null) last?.height(save) else null
    }
    /** One traversal. An over-limit or throwing iterator never yields a usable partial result. */
    fun full(iterator: Iterator<*>, decode: (Any) -> HeightItem, limit: Int = 4096): Full {
        var count = 0; var last: HeightItem? = null
        var peak: HeightItem? = null; var peakIndex = -1; var huge = 0
        while (iterator.hasNext()) {
            if (count >= limit) return Full(null, count, false, peak, peakIndex, huge)
            val item = decode(requireNotNull(iterator.next()))
            // Diagnostic only: flag absurd sequence items without changing the selected height.
            if (listOf(item.normal, item.compact, item.shelf).any { !it.isFinite() || it > 1_000_000f }) {
                if (peak == null) { peak = item; peakIndex = count }
                huge++
            }
            last = item
            count++
        }
        return Full(last, count, true, peak, peakIndex, huge)
    }
}
