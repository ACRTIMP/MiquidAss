package com.forgetwolf.miquidass.hook.placement.port

/** Synchronous handoff only. An attempted publication is never replayed on partial failure. */
internal class NormalWakeExchange {
    enum class Phase { READY, SUPPRESSED, SYNCING, SYNCED, RESTORING, RESTORED, FAILED, ABANDONED }
    var phase = Phase.READY
        private set
    fun suppress(): Boolean = move(Phase.READY, Phase.SUPPRESSED)
    fun synchronize(): Boolean = move(Phase.SUPPRESSED, Phase.SYNCING)
    fun synchronized(): Boolean = move(Phase.SYNCING, Phase.SYNCED)
    fun restore(normalReturn: Boolean, stillOwnedAndIdle: Boolean): Boolean {
        if (phase != Phase.SUPPRESSED) return false
        phase = if (normalReturn && stillOwnedAndIdle) Phase.RESTORING else Phase.ABANDONED
        return phase == Phase.RESTORING
    }
    fun restored() = move(Phase.RESTORING, Phase.RESTORED)
    fun fail() { phase = Phase.FAILED }
    fun abandon() {
        if (phase == Phase.READY || phase == Phase.SUPPRESSED) phase = Phase.ABANDONED
    }
    private fun move(from: Phase, to: Phase): Boolean {
        if (phase != from) return false
        phase = to
        return true
    }
}

/** A null entry masks an outer authorization, including failed/nested reflection reads. */
internal class NormalWakeScope<T> {
    private val frames = ThreadLocal<MutableList<T?>>()
    val current: T? get() = frames.get()?.lastOrNull()
    val active: Boolean get() = !frames.get().isNullOrEmpty()
    fun enter() { (frames.get() ?: mutableListOf<T?>().also(frames::set)).add(null) }
    fun select(value: T) { requireNotNull(frames.get())[frames.get()!!.lastIndex] = value }
    fun leave(): T? {
        val stack = frames.get() ?: return null
        val value = if (stack.isEmpty()) null else stack.removeAt(stack.lastIndex)
        if (stack.isEmpty()) frames.remove()
        return value
    }
    fun clear() = frames.remove()
}
