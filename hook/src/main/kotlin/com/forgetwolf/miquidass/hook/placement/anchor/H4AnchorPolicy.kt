package com.forgetwolf.miquidass.hook.placement.anchor

/** Geometry selection and event intent only. Capacity, padding and range math stays in H4. */
internal object H4AnchorPolicy {
    /** FULL_AOD screen dispatch can precede the ordinary showing Flow publication. */
    enum class Qualification(val requiresShowing: Boolean) { ORDINARY(true), FULL_AOD_SCREEN(false), FULL_AOD_CONTENT(false) }
    data class Space(val top: Float, val bottom: Float)
    /** One completed host Shared transform, not independently sampled Flow values. */
    data class SharedPublication(val source: Space, val local: Space, val margin: Int)
    fun space(top: Float, bottom: Float): Space? =
        if (top.isFinite() && bottom.isFinite() && top > 0f && bottom > top &&
            top.toDouble() <= Int.MAX_VALUE.toDouble()) Space(top, bottom) else null

    /** Original bounds callback inputs, before raw/Shared publications diverge. */
    fun producerSpace(showing: Boolean, clockTop: Float, bottom: Float): Space? =
        if (showing) space(clockTop, bottom) else null

    /** Only the independent All-in-One minimum may constrain the placeholder top. */
    fun resolveSpace(clockTop: Float, bottom: Float, allInOne: Boolean, minimum: Float): Space? {
        val raw = space(clockTop, bottom) ?: return null
        if (!allInOne) return raw
        if (!minimum.isFinite() || minimum <= 0f) return null
        return space(maxOf(clockTop, minimum), bottom)
    }

    /** The inspected Shared transform subtracts its current paddingTopDimen, not scrim or a fixed dp. */
    fun localTop(space: Space, paddingTopDimen: Int): Int? {
        val top = space.top - paddingTopDimen.toFloat()
        return if (top.isFinite() && top >= 0f && top.toDouble() <= Int.MAX_VALUE.toDouble()) top.toInt() else null
    }

    fun sharedPublication(showing: Boolean, source: Space, margin: Int, local: Space): SharedPublication? {
        if (!showing || space(source.top, source.bottom) == null ||
            localTop(source, margin) == null || local.top != source.top - margin.toFloat() ||
            local.bottom != source.bottom || local.bottom <= local.top) return null
        return SharedPublication(source, local, margin)
    }

    /** Computation completion alone does not prove NSSL has applied the local padding. */
    fun gestureTop(source: Space, publication: SharedPublication, actualPadding: Int): Int? {
        if (publication.source != source) return null
        val top = localTop(source, publication.margin) ?: return null
        return top.takeIf { actualPadding == it }
    }

}
