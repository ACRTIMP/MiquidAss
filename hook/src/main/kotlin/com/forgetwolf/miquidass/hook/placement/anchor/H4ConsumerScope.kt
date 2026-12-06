package com.forgetwolf.miquidass.hook.placement.anchor

/** One synchronous consumer owns both parameter decisions. Empty frames mask nested fallbacks. */
internal class H4ConsumerScope {
    data class Frame(val vm: Any, val refactor: Any, val position: H4PositionPolicy.Position,
                     val internalContentTarget: Boolean)
    private val frames = ThreadLocal<MutableList<Frame?>>()
    val active: Boolean get() = !frames.get().isNullOrEmpty()
    fun enter() { (frames.get() ?: mutableListOf<Frame?>().also(frames::set)).add(null) }
    fun select(frame: Frame) { requireNotNull(frames.get()).let { it[it.lastIndex] = frame } }
    fun current(vm: Any): Frame? = frames.get()?.lastOrNull()?.takeIf { it.vm === vm }
    fun reject() { frames.get()?.let { if (it.isNotEmpty()) it[it.lastIndex] = null } }
    fun exit() {
        frames.get()?.let { if (it.isNotEmpty()) it.removeAt(it.lastIndex); if (it.isEmpty()) frames.remove() }
    }
    fun clear() = frames.remove()
}
