package com.forgetwolf.miquidass.hook.scroll.p0

/** Tracks invalid inputs only during module snapshot/sequence reads, never alters host getters. */
internal class P0HeightInputGuard {
    private class Frame(var issue: String? = null)
    data class Checked<T>(val value: T, val issue: String?)
    private val current = ThreadLocal<Frame?>()
    val active: Boolean get() = current.get() != null
    fun reject(reason: String) { current.get()?.let { if (it.issue == null) it.issue = reason } }
    fun <T> check(block: () -> T): Checked<T> {
        val parent = current.get()
        val frame = Frame()
        current.set(frame)
        try { return Checked(block(), frame.issue) }
        finally {
            current.set(parent)
            frame.issue?.let(::reject)
            if (parent == null) current.remove()
        }
    }

    companion object {
        const val AOD_MEASURED_MASK = "skipped_aod_measured_size_mask"
        const val UNVERIFIED = "height_input_unverified"
        // A precise observed combination, not a maximum permitted height or universal sentinel.
        fun aodFallback(index: Int, height: Int, laidOut: Boolean, controller: Boolean,
                        animating: Boolean, dark: Boolean): Boolean =
            index == 0 && height <= 0 && !laidOut && controller && animating && !dark
    }
}
