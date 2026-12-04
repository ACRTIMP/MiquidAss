package com.forgetwolf.miquidass.hook.scroll.p0

/** An event-driven host refresh, with at most one bootstrap/restore pass and one fresh pass. */
internal class P0ContentRefresh {
    enum class Result { READY, RETRY, BLOCKED }
    var requested = false
        private set
    private var running = false
    private var blocked = false

    fun request() { requested = true }
    fun observeReady() { if (!running) { requested = false; blocked = false } }
    /** A real host content update may change the failed inputs; window frames alone do not. */
    fun onNativeContentUpdate() { if (!running) blocked = false }

    fun onHostEvent(eligible: Boolean, update: () -> Result): Int {
        if (!requested || running || blocked || !eligible) return 0
        running = true
        try {
            var result = update()
            var attempts = 1
            if (result == Result.RETRY) {
                result = update()
                attempts++
            }
            requested = result != Result.READY
            blocked = requested
            return attempts
        } catch (error: Throwable) {
            blocked = true
            throw error
        } finally { running = false }
    }
}
