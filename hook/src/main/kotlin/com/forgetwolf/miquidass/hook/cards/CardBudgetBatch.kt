package com.forgetwolf.miquidass.hook.cards

import java.util.IdentityHashMap

/** Synchronous host-call batching only; no cached height, timer or queued work. */
internal class CardBudgetBatch {
    private class Frame(var depth: Int = 1, var dirty: Boolean = false)
    private val frames = ThreadLocal<IdentityHashMap<Any, Frame>>()
    fun enter(row: Any) {
        val map = frames.get() ?: IdentityHashMap<Any, Frame>().also(frames::set)
        val frame = map[row]
        if (frame == null) map[row] = Frame() else frame.depth++
    }
    /** True means outside the host batch: refresh synchronously now. */
    fun request(row: Any): Boolean {
        val frame = frames.get()?.get(row) ?: return true
        frame.dirty = true
        return false
    }
    fun published(row: Any) { frames.get()?.get(row)?.dirty = false }
    /** A host exception/early return before publication still leaves a refresh obligation. */
    fun leave(row: Any): Boolean {
        val map = frames.get() ?: return false
        val frame = map[row] ?: return false
        if (--frame.depth > 0) return false
        map.remove(row)
        if (map.isEmpty()) frames.remove()
        return frame.dirty
    }
    fun clear() = frames.remove()
}
