package com.forgetwolf.miquidass.hook.placement.port

/**
 * Geometry policy only. The integration supplies a fresh, owner-scoped H3 bounds selection.
 * No system setting is written and no screen/AOD lifecycle callback is replaced here.
 */
class Hyper3GeometryAdapter(private val read: (Any) -> Geometry?) {
    data class Geometry(val top: Float, val bottom: Float, val ordinaryKeyguard: Boolean)

    fun snapshot(owner: Any): Geometry? = read(owner)?.takeIf {
        it.top.isFinite() && it.bottom.isFinite() && it.top > 0f && it.bottom > it.top
    }

    /** Static list origin, before ownScrollY and overscroll are applied by the host. */
    fun origin(owner: Any): Float? = snapshot(owner)?.top

    /**
     * Old LIST has the same origin even with zero visible rows. Falling through to H4's
     * bottom-anchored empty strategy while keeping an H3 origin mixes coordinate systems.
     * This is a scroll target, not a has-notifications flag or a clock-Y sentinel.
     */
    fun target(owner: Any): Float? = snapshot(owner)?.top

    /** H3 disabled the ordinary keyguard list scroll channel, not all panel gestures. */
    fun stopTouch(owner: Any): Boolean = snapshot(owner)?.ordinaryKeyguard == true
}
