package com.forgetwolf.miquidass.hook.placement.port

/** One Java invocation only. Emit and callback entries share a stack so nesting masks intent. */
internal class TopEventScope<T> {
    private sealed interface Entry
    private class Emit<T>(var intent: T? = null, var claimed: Boolean = false) : Entry
    data class Callback<T>(val refactor: Any?, val event: TopEventTargetPolicy.Event?,
                           val target: Float?, val intent: T?, var consumed: Boolean = false) : Entry
    private val entries = ThreadLocal<MutableList<Entry>>()

    private fun push(entry: Entry) { (entries.get() ?: mutableListOf<Entry>().also(entries::set)).add(entry) }
    fun enterEmit() = push(Emit<T>())
    fun select(intent: T) {
        @Suppress("UNCHECKED_CAST")
        val entry = entries.get()?.lastOrNull() as? Emit<T> ?: return
        entry.intent = intent
    }
    fun enterCallback() {
        @Suppress("UNCHECKED_CAST")
        val parent = entries.get()?.lastOrNull() as? Emit<T>
        val intent = if (parent != null && !parent.claimed) parent.intent else null
        // Even an unrelated callback claims/masks the emit; it cannot authorize a later sibling.
        if (parent != null) parent.claimed = true
        push(Callback(null, null, null, intent))
    }
    fun selectCallback(refactor: Any, event: TopEventTargetPolicy.Event, target: Float) {
        val stack = entries.get() ?: return
        @Suppress("UNCHECKED_CAST")
        val entry = stack.lastOrNull() as? Callback<T> ?: return
        stack[stack.lastIndex] = Callback(refactor, event, target,
            entry.intent.takeIf { event == TopEventTargetPolicy.Event.HANDS_UP })
    }
    fun consume(refactor: Any): Callback<T>? {
        @Suppress("UNCHECKED_CAST")
        val entry = entries.get()?.lastOrNull() as? Callback<T> ?: return null
        if (entry.consumed || entry.refactor !== refactor || entry.event == null) return null
        entry.consumed = true
        return entry
    }
    fun exit() {
        entries.get()?.let { if (it.isNotEmpty()) it.removeAt(it.lastIndex); if (it.isEmpty()) entries.remove() }
    }
    fun clear() = entries.remove()
}
