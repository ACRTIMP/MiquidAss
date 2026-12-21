package com.forgetwolf.miquidass.hook.fix

/** One synchronous initialization read; nested/resumed flows cannot inherit permission. */
internal class MaskStartupScope {
    private class Frame(var monitor: Any? = null)
    private val frames = ThreadLocal<MutableList<Frame>>()

    fun enter() {
        val stack = frames.get() ?: mutableListOf<Frame>().also { frames.set(it) }
        stack.add(Frame())
    }

    fun select(monitor: Any) { frames.get()?.lastOrNull()?.monitor = monitor }

    fun consume(monitor: Any): Boolean {
        val frame = frames.get()?.lastOrNull() ?: return false
        if (frame.monitor !== monitor) return false
        frame.monitor = null
        return true
    }

    fun leave() {
        val stack = frames.get() ?: return
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        if (stack.isEmpty()) frames.remove()
    }

    fun clear() = frames.remove()
}
