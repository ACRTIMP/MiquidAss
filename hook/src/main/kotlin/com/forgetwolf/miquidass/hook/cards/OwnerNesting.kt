package com.forgetwolf.miquidass.hook.cards

import java.util.IdentityHashMap

/** Call nesting only; different roots/buttons on the same thread are independent. */
internal class OwnerNesting {
    private val depths = ThreadLocal<IdentityHashMap<Any, Int>>()
    fun enter(owner: Any): Boolean {
        val map = depths.get() ?: IdentityHashMap<Any, Int>().also(depths::set)
        val before = map[owner] ?: 0
        map[owner] = before + 1
        return before == 0
    }
    fun active(owner: Any): Boolean = (depths.get()?.get(owner) ?: 0) > 0
    fun leave(owner: Any): Boolean {
        val map = depths.get() ?: return false
        val before = map[owner] ?: return false
        if (before > 1) { map[owner] = before - 1; return false }
        map.remove(owner)
        if (map.isEmpty()) depths.remove()
        return true
    }
    fun clear() = depths.remove()
}
