package com.forgetwolf.miquidass.hook.placement.anchor

/** One synchronous consumer owns both parameter decisions. Empty frames mask nested fallbacks. */
internal class H4ConsumerScope<T> {
    data class Frame(val vm: Any, val refactor: Any, val position: H4PositionPolicy.Position,
                     val internalContentTarget: Boolean)
    private class Entry<T>(var frame: Frame? = null, var observation: T? = null,
                           var pending: Frame? = null, var validate: (() -> Boolean)? = null,
                           var nativeVm: Any? = null, var resolve: ((Float) -> Frame?)? = null)
    private val frames = ThreadLocal<MutableList<Entry<T>>>()
    val active: Boolean get() = !frames.get().isNullOrEmpty()
    val observation: T? get() = frames.get()?.lastOrNull()?.observation
    fun observe(value: T) { requireNotNull(frames.get()).last().observation = value }
    fun enter() { (frames.get() ?: mutableListOf<Entry<T>>().also(frames::set)).add(Entry()) }
    fun select(frame: Frame) { requireNotNull(frames.get()).last().frame = frame }
    fun current(vm: Any): Frame? = frames.get()?.lastOrNull()?.frame?.takeIf { it.vm === vm }
    /** Preparing an internal target must not expose its origin before the host strategy returns. */
    fun prepare(frame: Frame, validate: () -> Boolean) {
        requireNotNull(frames.get()).last().let { it.pending = frame; it.validate = validate }
    }
    /** The internal strategy must return before either target or origin is selected. */
    fun prepareNative(vm: Any, resolve: (Float) -> Frame?) {
        requireNotNull(frames.get()).last().let { it.nativeVm = vm; it.resolve = resolve }
    }
    fun commitInternal(vm: Any, nativeTarget: Float?): Frame? {
        val entry = frames.get()?.lastOrNull() ?: return null
        if (entry.nativeVm === vm) {
            val resolve = entry.resolve
            entry.nativeVm = null; entry.resolve = null
            val frame = try {
                if (nativeTarget != null && H4PositionPolicy.validTarget(nativeTarget)) resolve?.invoke(nativeTarget) else null
            } catch (error: Exception) { reject(); throw error }
              catch (error: LinkageError) { reject(); throw error }
            entry.frame = frame
            return frame
        }
        val candidate = entry.pending ?: return null
        if (candidate.vm !== vm) return null
        // Consume before running host reads: nested callbacks cannot reuse this pending decision.
        val validate = entry.validate
        entry.pending = null; entry.validate = null
        val valid = try { nativeTarget != null && H4PositionPolicy.validTarget(nativeTarget) && validate?.invoke() == true }
            catch (error: Exception) { reject(); throw error }
            catch (error: LinkageError) { reject(); throw error }
        if (!valid) { entry.frame = null; return null }
        entry.frame = candidate
        return candidate
    }
    fun reject() { frames.get()?.lastOrNull()?.let {
        it.frame = null; it.pending = null; it.validate = null; it.nativeVm = null; it.resolve = null
    } }
    fun exit() {
        frames.get()?.let { if (it.isNotEmpty()) it.removeAt(it.lastIndex); if (it.isEmpty()) frames.remove() }
    }
    fun clear() = frames.remove()
}
