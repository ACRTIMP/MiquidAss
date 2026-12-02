package com.forgetwolf.miquidass.hook.scroll.p0

/** F-only recovery bookkeeping. No host writes, timers, retries or W gate. */
internal class P0ContentRecovery {
    var dirty = false
        private set
    var pending = false
        private set
    var cause = "none"
        private set
    fun applied() { dirty = true }
    fun invalidate(reason: String) {
        if (dirty || pending) { pending = true; cause = reason }
    }
    fun inherit(previous: P0ContentRecovery) {
        if (previous.dirty || previous.pending) { dirty = true; pending = true; cause = "owner_changed" }
    }
    fun observeHostRestore(verified: Boolean): Boolean {
        if (!pending || !verified) return false
        dirty = false; pending = false; cause = "none"
        return true
    }
}
