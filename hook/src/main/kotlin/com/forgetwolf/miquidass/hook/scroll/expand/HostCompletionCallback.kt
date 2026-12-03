package com.forgetwolf.miquidass.hook.scroll.expand

/** Owns only our callback; the host owns iteration and clearing of its completion collection. */
internal class HostCompletionCallback(private val callbacks: MutableCollection<Runnable>,
                                      private val action: () -> Unit) : Runnable {
    private enum class State { NEW, QUEUED, CONSUMED, CANCELLED }
    private var state = State.NEW

    fun enqueue() {
        check(state == State.NEW)
        check(callbacks.add(this))
        state = State.QUEUED
    }

    fun cancel() {
        if (state == State.QUEUED) callbacks.remove(this)
        if (state != State.CONSUMED) state = State.CANCELLED
    }

    override fun run() {
        if (state != State.QUEUED) return
        state = State.CONSUMED
        // Do not remove ourselves from a HashSet while the host is iterating it.
        action()
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun collection(raw: Any): MutableCollection<Runnable> {
            require(raw is MutableCollection<*>) { "Expected host mutable completion collection" }
            return raw as MutableCollection<Runnable>
        }
    }
}
