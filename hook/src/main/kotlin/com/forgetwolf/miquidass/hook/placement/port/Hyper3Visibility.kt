package com.forgetwolf.miquidass.hook.placement.port

/** Scoped removal of H4 NUMBER-mode alpha. Preserve host requests for leaving legacy mode. */
class Hyper3Visibility(private val normal: (Any, Float, Boolean) -> Unit,
    private val number: (Any, Float) -> Unit) {
    private val normals = java.util.WeakHashMap<Any, Pair<Float, Boolean>>()
    private val numbers = java.util.WeakHashMap<Any, Float>()
    private var replaying = false
    var enabled = false
        private set

    @Synchronized fun normalArguments(owner: Any, alpha: Float, animate: Boolean): Array<Any?>? {
        if (replaying) return null
        normals[owner] = alpha to animate
        return if (enabled) arrayOf(1f, animate) else null
    }

    @Synchronized fun numberArguments(owner: Any, alpha: Float): Array<Any?>? {
        if (replaying) return null
        numbers[owner] = alpha
        return if (enabled) arrayOf(0f) else null
    }

    @Synchronized fun enable() {
        if (enabled) return
        enabled = true
        replay { normals.keys.toList().forEach { normal(it, 1f, false) }
            numbers.keys.toList().forEach { number(it, 0f) } }
    }

    @Synchronized fun disable() {
        if (!enabled) return
        enabled = false
        replay { normals.toMap().forEach { (owner, request) -> normal(owner, request.first, false) }
            numbers.toMap().forEach { (owner, alpha) -> number(owner, alpha) } }
    }

    private fun replay(block: () -> Unit) {
        replaying = true
        try { block() } finally { replaying = false }
    }
}
