package com.forgetwolf.miquidass.hook.placement.anchor

/** Synchronous call identity only; never retain an owner across Flow suspension. */
internal class H4StrategyOwnerScope {
    private data class Frame(val vm: Any, val strategy: Any, val inputs: List<Any?>)
    private val frames = ThreadLocal<MutableList<Frame?>>()

    fun enter() { (frames.get() ?: mutableListOf<Frame?>().also(frames::set)).add(null) }
    fun select(vm: Any, strategy: Any, inputs: List<Any?>) {
        val stack = requireNotNull(frames.get())
        stack[stack.lastIndex] = Frame(vm, strategy, inputs)
    }
    fun owner(strategy: Any, inputs: List<Any?>): Any? {
        val frame = frames.get()?.lastOrNull() ?: return null
        return frame.vm.takeIf {
            frame.strategy === strategy && frame.inputs.size == inputs.size &&
                frame.inputs.indices.all { frame.inputs[it] === inputs[it] }
        }
    }
    fun exit() {
        val stack = frames.get() ?: return
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        if (stack.isEmpty()) frames.remove()
    }
    fun clear() { frames.remove() }
}
