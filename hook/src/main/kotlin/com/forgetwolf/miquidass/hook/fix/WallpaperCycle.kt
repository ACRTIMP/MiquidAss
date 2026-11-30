package com.forgetwolf.miquidass.hook.fix

/** Access only while holding the owner's lock. Tokens invalidate work across unlocks. */
internal class WallpaperCycle {
    var id = 0L
        private set
    private var pending = false
    private var queued = false
    private var attempted = false
    private var wouldLogged = false
    fun reset() { id++; pending = false; queued = false; attempted = false; wouldLogged = false }
    fun miss(token: Long) { if (token == id && !attempted) pending = true }
    fun eligible(token: Long) = token == id && pending && !queued && !attempted
    fun queue(token: Long): Boolean {
        if (!eligible(token)) return false
        queued = true
        return true
    }
    fun active(token: Long) = token == id && pending && queued && !attempted
    fun cancel(token: Long) { if (token == id) queued = false }
    fun resolve(token: Long) { if (token == id) { pending = false; queued = false } }
    fun attempt(token: Long): Boolean {
        if (!active(token)) return false
        attempted = true; pending = false; queued = false
        return true
    }
    fun logWould(token: Long): Boolean {
        if (!eligible(token) || wouldLogged) return false
        wouldLogged = true
        return true
    }
}
