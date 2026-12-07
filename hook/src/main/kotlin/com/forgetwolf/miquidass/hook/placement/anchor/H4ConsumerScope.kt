package com.forgetwolf.miquidass.hook.placement.anchor

/** One synchronous consumer owns both parameter decisions. Empty frames mask nested fallbacks. */
internal class H4ConsumerScope<T> {
    data class Frame(val vm: Any, val refactor: Any, val position: H4PositionPolicy.Position,
                     val internalContentTarget: Boolean)
    private class Entry<T>(var frame: Frame? = null, var observation: T? = null)
    private val frames = ThreadLocal<MutableList<Entry<T>>>()
    val active: Boolean get() = !frames.get().isNullOrEmpty()
    val observation: T? get() = frames.get()?.lastOrNull()?.observation
    fun observe(value: T) { requireNotNull(frames.get()).last().observation = value }
    fun enter() { (frames.get() ?: mutableListOf<Entry<T>>().also(frames::set)).add(Entry()) }
    fun select(frame: Frame) { requireNotNull(frames.get()).last().frame = frame }
    fun current(vm: Any): Frame? = frames.get()?.lastOrNull()?.frame?.takeIf { it.vm === vm }
    fun reject() { frames.get()?.lastOrNull()?.frame = null }
    fun exit() {
        frames.get()?.let { if (it.isNotEmpty()) it.removeAt(it.lastIndex); if (it.isEmpty()) frames.remove() }
    }
    fun clear() = frames.remove()
}
