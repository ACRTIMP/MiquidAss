package com.forgetwolf.miquidass.hook.placement.port

/** Target inputs only: never writes a scroll field or retains geometry across lifecycle events. */
internal object ListRefreshTargetPolicy {
    // H4 ListStateStrategy DEX 0x4f8478, no-add/remove branch: preserve the old top
    // when already above the clock. Otherwise retain our top-down origin.
    fun contentChange(origin: Float, oldTop: Float, noMembershipChange: Boolean, empty: Boolean): Float? {
        if (!origin.isFinite() || origin <= 0f || !oldTop.isFinite()) return null
        if (!noMembershipChange || empty || oldTop >= origin) return origin
        // H4's count binder truncates its origin BEFORE subtracting this target.
        // Translate the retained position into that protocol for fractional clock bounds.
        val own = origin - oldTop
        if (!own.isFinite() || own >= Int.MAX_VALUE.toFloat()) return null
        val target = origin.toInt().toFloat() - own.toInt().toFloat()
        if (origin - own.toInt().toFloat() != oldTop ||
            (origin.toInt().toFloat() - target).toInt() != own.toInt()) return null
        return target
    }

    // NORMAL_AOD screen-on binder computes int(positionWithoutMinScrollRange - target).
    // Preserve only a legal current position; never resurrect a cached pre-AOD own/range.
    fun normalAod(origin: Float, own: Int, range: Int, empty: Boolean): Float? {
        if (!origin.isFinite() || origin <= 0f || empty || range < 0 || own !in 0..range) return null
        val target = origin - own.toFloat()
        if (!target.isFinite() || (origin - target).toInt() != own) return null
        return target
    }
}
