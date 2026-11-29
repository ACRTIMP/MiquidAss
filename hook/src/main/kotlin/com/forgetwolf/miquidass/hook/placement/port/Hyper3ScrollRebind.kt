package com.forgetwolf.miquidass.hook.placement.port

/** One deferred native recalculation per legacy activation, never a scroll/offset setter. */
class Hyper3ScrollRebind(
    private val post: (() -> Unit) -> Unit,
    private val active: () -> Boolean,
    private val idle: () -> Boolean,
    private val recalculate: () -> Boolean,
    private val onFailure: (Throwable) -> Unit,
) {
    private var selected = false
    private var generation = 0L
    private var pending = false
    private var queued = false

    @Synchronized fun selection(enabled: Boolean) {
        if (selected == enabled) return
        selected = enabled
        generation++
        pending = enabled
        queued = false
        if (enabled) enqueue()
    }

    /** Retry only in response to existing host layout/lifecycle events, not a timer. */
    @Synchronized fun hostEvent() { if (pending && !queued) enqueue() }

    private fun enqueue() {
        val ticket = generation
        queued = true
        try { post { run(ticket) } }
        catch (error: Exception) { fail(error) }
        catch (error: LinkageError) { fail(error) }
    }

    @Synchronized private fun run(ticket: Long) {
        if (ticket != generation || !selected) return
        queued = false
        if (!pending) return
        try {
            // A selection callback runs before stateIn publishes. Check again on the
            // main queue, and keep pending if a real host event must finish first.
            if (!active() || !idle()) return
            pending = false // native emit may synchronously re-enter hostEvent().
            if (!recalculate()) pending = true
        } catch (error: Exception) { fail(error) }
        catch (error: LinkageError) { fail(error) }
    }

    private fun fail(error: Throwable) {
        pending = false
        queued = false
        onFailure(error)
    }
}
