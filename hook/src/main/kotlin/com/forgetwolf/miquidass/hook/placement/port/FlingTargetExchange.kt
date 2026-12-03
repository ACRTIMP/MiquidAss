package com.forgetwolf.miquidass.hook.placement.port

/** One emit's committed target. Nested callbacks cannot consume a later protocol step early. */
internal class FlingTargetExchange {
    enum class Phase { NEW, ANIMATION, FEEDBACK_READY, FEEDBACK, TRACKING_READY, TRACKING, DONE, FAILED }
    var phase = Phase.NEW
        private set
    var original = 0
        private set
    var target = 0
        private set
    val committed: Boolean get() = phase != Phase.NEW

    fun animation(original: Int, target: Int): Boolean {
        if (phase != Phase.NEW) return false
        this.original = original; this.target = target; phase = Phase.ANIMATION
        return true
    }
    fun feedback(original: Float, folme: Boolean): Boolean {
        if (phase != Phase.FEEDBACK_READY || !folme || original != this.original.toFloat()) return false
        phase = Phase.FEEDBACK
        return true
    }
    fun tracking(original: Int, kind: String): Boolean {
        if (phase != Phase.TRACKING_READY || kind != "FLING" || original != this.original) return false
        phase = Phase.TRACKING
        return true
    }
    fun finish(expected: Phase, completed: Boolean) {
        check(phase == expected)
        phase = if (!completed) Phase.FAILED else when (expected) {
            Phase.ANIMATION -> Phase.FEEDBACK_READY
            Phase.FEEDBACK -> Phase.TRACKING_READY
            Phase.TRACKING -> Phase.DONE
            else -> error("Not an active fling call")
        }
    }
}
