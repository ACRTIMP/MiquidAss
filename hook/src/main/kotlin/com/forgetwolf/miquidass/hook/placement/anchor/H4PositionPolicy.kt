package com.forgetwolf.miquidass.hook.placement.anchor

/** Actual H4 consumer protocols. None of these resets a negative animation start like updateTop. */
internal object H4PositionPolicy {
    enum class Consumer { DIRECT, SCREEN, CONTENT }
    data class Position(val origin: Int, val target: Float, val desiredOwn: Int)

    // NORMAL/LINKAGE screen-off does not submit origin-target as raw own; keep that host path.
    fun screenConsumer(fullAod: Boolean, screenOn: Boolean): Consumer? =
        if (fullAod) Consumer.SCREEN else if (screenOn) Consumer.DIRECT else null

    fun qualification(consumer: Consumer): H4AnchorPolicy.Qualification =
        if (consumer == Consumer.SCREEN) H4AnchorPolicy.Qualification.FULL_AOD_SCREEN
        else H4AnchorPolicy.Qualification.ORDINARY

    /** A screen transition owns its Folme animation; panel flinging is not a browse gesture. */
    fun blocked(consumer: Consumer, dragging: Boolean, flinging: Boolean,
                bottomOverscroll: Boolean, shadeTransition: Boolean, bypass: Boolean): Boolean =
        dragging || bottomOverscroll || shadeTransition || bypass ||
            (flinging && consumer != Consumer.SCREEN)

    fun decide(consumer: Consumer, top: Int, own: Int, range: Int,
               preserveBrowse: Boolean, busy: Boolean): Position? {
        if (busy || top < 0 || range < 0) return null
        // Only content updates can retain an ordinary, legal browse position.
        // Out-of-range idle values are not proof of a drag/unlock (busy is checked separately).
        val desired = if (consumer == Consumer.CONTENT && preserveBrowse && own in 0..range) own else 0
        val target = (top.toLong() - desired).toFloat()
        if (!target.isFinite() || target == Float.MAX_VALUE) return null
        val direct = (top.toFloat() - target).toInt()
        val screen = own.toLong() + ((top.toFloat() - own.toFloat()) - target).toInt().toLong()
        if (direct != desired || (consumer == Consumer.SCREEN && screen != desired.toLong())) return null
        return Position(top, target, desired)
    }

    fun validTarget(value: Float) = value.isFinite() && value != Float.MAX_VALUE
}
