package com.forgetwolf.miquidass.hook.cards

import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Ownership of one padding component only; no notification or animation state. */
internal class GroupSummaryPadding {
    private data class Entry(val group: WeakReference<Any>, val start: CardProperty<Int>)
    private val entries = WeakHashMap<Any, Entry>()

    fun tracked(root: Any) = entries.containsKey(root)

    fun apply(root: Any, group: Any, target: Int, read: () -> Int, write: (Int) -> Unit): Boolean {
        require(target >= 0)
        entries[root]?.takeIf { it.group.get() !== group }?.let { restore(root, read(), write) }
        val before = read()
        if (before == target) return false
        val entry = entries[root]
        val property = entry?.start ?: CardProperty(before, target)
        if (entry != null) property.applied(before, target)
        // Register first; a failed write must not discard the rollback obligation.
        entries[root] = Entry(WeakReference(group), property)
        write(target)
        return true
    }

    fun restore(root: Any, current: Int, write: (Int) -> Unit) {
        val entry = entries[root] ?: return
        entry.start.restore(current, write)
        entries.remove(root)
    }

    fun roots(group: Any? = null): List<Any> = entries.entries
        .filter { group == null || it.value.group.get() === group }.map { it.key }
}

internal object GroupBoundaryRules {
    fun minimizedChanged(current: Boolean, requested: Boolean) = current != requested
}
