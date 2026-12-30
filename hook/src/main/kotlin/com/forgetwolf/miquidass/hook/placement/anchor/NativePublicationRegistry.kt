package com.forgetwolf.miquidass.hook.placement.anchor

import java.lang.ref.WeakReference

/** Bounded, main-thread registry. Values must not strongly retain their weak keys.
 * Equality of bounds is deliberately irrelevant: StateFlow may retain an older equal object.
 */
internal class NativePublicationRegistry<V>(private val capacity: Int = 24) {
    private class Entry<V>(key: Any, val value: V) { val key = WeakReference(key) }
    private val entries = ArrayList<Entry<V>>()
    init { require(capacity > 0) }

    fun find(key: Any): V? {
        removeDead()
        return entries.firstOrNull { it.key.get() === key }?.value
    }

    /** Never evicts protected current publications to admit a speculative candidate. */
    fun add(key: Any, value: V, protected: (V) -> Boolean = { false }): Boolean {
        removeDead()
        val index = entries.indexOfFirst { it.key.get() === key }
        if (index >= 0) {
            entries[index] = Entry(key, value)
            return true
        }
        if (!prune(protected, capacity - 1)) return false
        entries += Entry(key, value)
        return true
    }

    fun snapshot(): List<V> {
        removeDead()
        return entries.map { it.value }
    }

    /** False means protected entries exceed the requested limit; none of those are removed. */
    fun prune(protected: (V) -> Boolean, limit: Int = capacity): Boolean {
        require(limit in 0..capacity)
        removeDead()
        while (entries.size > limit) {
            val index = entries.indexOfFirst { !protected(it.value) }
            if (index < 0) return false
            entries.removeAt(index)
        }
        return true
    }

    fun remove(key: Any): Boolean = entries.removeAll { it.key.get() == null || it.key.get() === key }
    fun clear() = entries.clear()
    private fun removeDead() { entries.removeAll { it.key.get() == null } }
}
