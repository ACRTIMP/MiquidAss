package com.forgetwolf.miquidass.hook.placement.anchor

import com.forgetwolf.miquidass.hook.placement.port.TopEventTargetPolicy

/** Geometry selection and event intent only. Capacity, padding and range math stays in H4. */
internal object H4AnchorPolicy {
    data class Space(val top: Float, val bottom: Float)
    fun space(top: Float, bottom: Float): Space? =
        if (top.isFinite() && bottom.isFinite() && top > 0f && bottom > top) Space(top, bottom) else null

    /** Shared top may differ from raw top: accept the host conversion, not a guessed offset. */
    fun layoutTop(space: Space, rawTop: Float, rawBottom: Float, sharedTop: Float,
                  sharedBottom: Float, actualPadding: Int): Int? =
        if (rawTop == space.top && rawBottom == space.bottom && sharedBottom == space.bottom &&
            sharedTop.isFinite() && sharedTop >= 0f && sharedTop.toDouble() <= Int.MAX_VALUE.toDouble() &&
            actualPadding == sharedTop.toInt()) actualPadding else null

    /** Reuse the inspected host argument protocol, including its negative-scroll reset order. */
    fun target(top: Int, own: Int, range: Int, preserveBrowse: Boolean, busy: Boolean): Float? {
        if (busy) return null
        return TopEventTargetPolicy.decide(
            if (preserveBrowse) TopEventTargetPolicy.Event.HANDS_UP else TopEventTargetPolicy.Event.CLICK_SHOW_LIST,
            top, own, range).target
    }
}
