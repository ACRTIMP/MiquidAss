package com.forgetwolf.miquidass.hook.cards

/** Undo only our last write. A newer host value becomes the baseline on the next adaptation. */
internal class CardProperty<T>(private var original: T, private var last: T,
                               private val equal: (T, T) -> Boolean = { a, b -> a == b }) {
    fun owns(current: T) = equal(current, last)
    fun appliedValue(): T = last
    fun applied(current: T, replacement: T) {
        if (!owns(current)) original = current
        last = replacement
    }
    fun restore(current: T, write: (T) -> Unit) {
        if (owns(current)) write(original)
    }
}
