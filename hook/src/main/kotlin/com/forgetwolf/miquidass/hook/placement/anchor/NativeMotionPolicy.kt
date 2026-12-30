package com.forgetwolf.miquidass.hook.placement.anchor

/** Local NSSL coordinates only. Qualification is not a proof of Android layout application. */
internal object NativeMotionPolicy {
    data class Geometry(val nativeOrigin: Int, val visualTarget: Int, val nativeRange: Int,
                        val actualPadding: Int, val revision: Long)
    class Qualified internal constructor(val geometry: Geometry, val restOwn: Int)
    data class Position(val origin: Int, val target: Float, val desiredOwn: Int)

    fun qualify(g: Geometry): Qualified? {
        if (g.revision < 0 || g.nativeOrigin < 0 || g.visualTarget < 0 || g.nativeRange < 0 ||
            g.actualPadding != g.nativeOrigin) return null
        val d = g.nativeOrigin.toLong() - g.visualTarget.toLong()
        if (d !in 0..g.nativeRange.toLong()) return null
        // Refactor subtracts Float target from Int origin promoted to Float. Refuse lossy inputs.
        if (g.nativeOrigin.toFloat().toLong() != g.nativeOrigin.toLong() ||
            g.visualTarget.toFloat().toLong() != g.visualTarget.toLong() ||
            (g.nativeOrigin.toFloat() - g.visualTarget.toFloat()).toLong() != d) return null
        return Qualified(g, d.toInt())
    }

    fun eligible(defaultState: String, currentState: String, noMedia: Boolean,
                 normalCount: Int, ordinaryPhase: Boolean): Boolean =
        defaultState == "LIST" && currentState == "LIST" && noMedia && normalCount > 0 && ordinaryPhase

    /** Only call for a source-authenticated LIST resting/default/click decision, never a numeric fling. */
    fun listTarget(q: Qualified, currentRevision: Long, currentState: String): Position? {
        if (currentRevision != q.geometry.revision || currentState != "LIST") return null
        return Position(q.geometry.nativeOrigin, q.geometry.visualTarget.toFloat(), q.restOwn)
    }

    /** Metric before adaptation: zero means the native rest already equals the proposed H target. */
    fun baselineResidual(q: Qualified, nativeOwn: Int): Long = nativeOwn.toLong() - q.restOwn

    /** Mirrors the host classifier for default LIST, full-AOD=false; never changes its result. */
    fun isListEndpoint(available: Float, numberThreshold: Float, stackHeight: Float,
                       normalCount: Int, normalHeight: Float, firstNormalHeight: Float): Boolean {
        if (normalCount <= 0 || !available.isFinite() || !numberThreshold.isFinite() ||
            !stackHeight.isFinite() || !normalHeight.isFinite() || !firstNormalHeight.isFinite() ||
            numberThreshold < 0f || stackHeight < 0f || normalHeight < 0f || firstNormalHeight < 0f)
            return false
        if (available < numberThreshold) return false
        if (normalCount == 1 && normalHeight == firstNormalHeight) return true
        // Host converts ceil(Float) to Int before its Float comparison.
        val stackingBoundary = kotlin.math.ceil(stackHeight.toDouble()).toInt().toFloat()
        return available > stackingBoundary
    }
}
