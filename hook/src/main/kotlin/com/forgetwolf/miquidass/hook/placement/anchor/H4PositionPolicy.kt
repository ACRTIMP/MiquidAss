package com.forgetwolf.miquidass.hook.placement.anchor

/** Actual H4 consumer protocols. None of these resets a negative animation start like updateTop. */
internal object H4PositionPolicy {
    enum class Consumer { DIRECT, SCREEN, CONTENT, FULL_AOD_CONTENT }
    data class Position(val origin: Int, val target: Float, val desiredOwn: Int)

    // NORMAL/LINKAGE screen-off does not submit origin-target as raw own; keep that host path.
    fun screenConsumer(fullAod: Boolean, screenOn: Boolean): Consumer? =
        if (fullAod) Consumer.SCREEN else if (screenOn) Consumer.DIRECT else null

    fun qualification(consumer: Consumer): H4AnchorPolicy.Qualification =
        when (consumer) {
            Consumer.SCREEN -> H4AnchorPolicy.Qualification.FULL_AOD_SCREEN
            Consumer.FULL_AOD_CONTENT -> H4AnchorPolicy.Qualification.FULL_AOD_CONTENT
            else -> H4AnchorPolicy.Qualification.ORDINARY
        }

    /** A screen transition owns its Folme animation; panel flinging is not a browse gesture. */
    fun blocked(consumer: Consumer, dragging: Boolean, flinging: Boolean,
                bottomOverscroll: Boolean, shadeTransition: Boolean, bypass: Boolean,
                fullAodScreenOff: Boolean = false): Boolean =
        ((dragging || bottomOverscroll) && !(consumer == Consumer.FULL_AOD_CONTENT || (consumer == Consumer.SCREEN && fullAodScreenOff))) ||
            shadeTransition || bypass ||
            (flinging && consumer != Consumer.SCREEN && consumer != Consumer.FULL_AOD_CONTENT)

    fun decide(consumer: Consumer, top: Int, own: Int, range: Int,
               preserveBrowse: Boolean, busy: Boolean): Position? {
        if (busy || top < 0 || range < 0) return null
        // A same-member height change can shrink the range. Clamp to its new edge,
        // rather than treating an otherwise valid browse position as a request to reset.
        val desired = if (consumer == Consumer.CONTENT && preserveBrowse) own.coerceIn(0, range) else 0
        val target = (top.toLong() - desired).toFloat()
        if (!target.isFinite() || target == Float.MAX_VALUE) return null
        val direct = (top.toFloat() - target).toInt()
        val screen = own.toLong() + ((top.toFloat() - own.toFloat()) - target).toInt().toLong()
        if (direct != desired || (consumer == Consumer.SCREEN && screen != desired.toLong())) return null
        return Position(top, target, desired)
    }

    /** Busy consumers still consume origin-target. Keep the host target decision,
     * but do not revert just its origin to the bottom-anchored coordinate system.
     * This neither clamps gesture offsets nor chooses a new animation endpoint. */
    fun coordinateOnly(top: Int, hostTarget: Float, screenStart: Int? = null): Position? {
        if (top < 0 || !validTarget(hostTarget)) return null
        val delta = top.toFloat() - hostTarget
        if (!delta.isFinite() || delta.toDouble() < Int.MIN_VALUE.toDouble() ||
            delta.toDouble() > Int.MAX_VALUE.toDouble()) return null
        val desired = delta.toInt()
        if (screenStart != null) {
            val step = (top.toFloat() - screenStart.toFloat()) - hostTarget
            if (!step.isFinite() || step.toDouble() < Int.MIN_VALUE.toDouble() ||
                step.toDouble() > Int.MAX_VALUE.toDouble() ||
                screenStart.toLong() + step.toInt().toLong() != desired.toLong()) return null
        }
        return Position(top, hostTarget, desired)
    }

    fun validTarget(value: Float) = value.isFinite() && value != Float.MAX_VALUE
}
