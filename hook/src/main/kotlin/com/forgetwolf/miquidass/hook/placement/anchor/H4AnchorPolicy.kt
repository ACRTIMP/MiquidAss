package com.forgetwolf.miquidass.hook.placement.anchor

/** Geometry selection and event intent only. Capacity, padding and range math stays in H4. */
internal object H4AnchorPolicy {
    data class Space(val top: Float, val bottom: Float)
    fun space(top: Float, bottom: Float): Space? =
        if (top.isFinite() && bottom.isFinite() && top > 0f && bottom > top &&
            top.toDouble() <= Int.MAX_VALUE.toDouble()) Space(top, bottom) else null

    /** Original bounds callback inputs, before raw/Shared publications diverge. */
    fun producerSpace(showing: Boolean, clockTop: Float, bottom: Float): Space? =
        if (showing) space(clockTop, bottom) else null

    /** The inspected Shared transform subtracts its current paddingTopDimen, not scrim or a fixed dp. */
    fun localTop(space: Space, paddingTopDimen: Int): Int? {
        val top = space.top - paddingTopDimen.toFloat()
        return if (top.isFinite() && top >= 0f && top.toDouble() <= Int.MAX_VALUE.toDouble()) top.toInt() else null
    }

}
