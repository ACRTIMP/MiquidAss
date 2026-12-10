package com.forgetwolf.miquidass.hook.cards

/** Independent ownership: a host write to one field never adopts our other fields as baseline. */
internal class CardFields<K> {
    private val values = linkedMapOf<K, CardProperty<Int>>()

    fun applied(key: K, before: Int, after: Int) {
        if (before == after) return
        val old = values[key]
        if (old == null) values[key] = CardProperty(before, after) else old.applied(before, after)
    }

    fun restore(read: (K) -> Int, write: (K, Int) -> Unit): Boolean {
        var changed = false
        values.forEach { (key, property) ->
            val current = read(key)
            property.restore(current) { original ->
                if (original != current) { write(key, original); changed = true }
            }
        }
        return changed
    }
}
