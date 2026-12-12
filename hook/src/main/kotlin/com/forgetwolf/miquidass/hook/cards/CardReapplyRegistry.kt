package com.forgetwolf.miquidass.hook.cards

import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Associate the existing host tracker/inflationId with a root. No scheduling or retry policy. */
internal class CardReapplyRegistry {
    class Pass(root: Any, wrapper: Any, tracker: Any, val inflationId: Int, val generation: Long) {
        val root = WeakReference(root)
        val wrapper = WeakReference(wrapper)
        val tracker = WeakReference(tracker)
        var withdrawn: Boolean = false
            internal set
    }
    private data class State(var generation: Long = 0, var current: Pass? = null)
    private val roots = WeakHashMap<Any, State>()
    private val trackers = WeakHashMap<Any, MutableMap<Int, Pass>>()
    private val listeners = WeakHashMap<Any, Pass?>()

    @Synchronized fun begin(root: Any, wrapper: Any, tracker: Any, inflationId: Int): Pass {
        val state = roots.getOrPut(root) { State() }
        val pass = Pass(root, wrapper, tracker, inflationId, ++state.generation)
        // A superseding host task must not erase an outstanding restoration obligation.
        pass.withdrawn = state.current?.withdrawn == true
        state.current = pass
        trackers.getOrPut(tracker) { mutableMapOf() }[inflationId] = pass
        return pass
    }
    @Synchronized fun find(tracker: Any, inflationId: Int): Pass? = trackers[tracker]?.get(inflationId)
    /** This host creates a fresh tracker per apply and dispatches each slot once.
     * Latch the first callback lookup, including rejection; never retarget a listener.
     * Cached bindings still require full current-operation and View identity checks.
     */
    @Synchronized fun resolveListener(listener: Any, isNewView: Boolean, tracker: Any,
                                      inflationId: Int, wrapper: Any?, root: Any?): Pass? {
        fun matches(pass: Pass) = !isNewView && wrapper != null && root != null &&
            current(pass) && pass.tracker.get() === tracker && pass.inflationId == inflationId &&
            find(tracker, inflationId) === pass && pass.wrapper.get() === wrapper && pass.root.get() === root
        if (!listeners.containsKey(listener)) {
            listeners[listener] = find(tracker, inflationId)?.takeIf(::matches)
        }
        return listeners[listener]?.takeIf(::matches)
    }
    @Synchronized fun current(pass: Pass): Boolean = pass.root.get()?.let { roots[it]?.current === pass } == true
    @Synchronized fun pending(root: Any): Boolean = roots[root]?.current != null
    @Synchronized fun generation(root: Any): Long = roots[root]?.generation ?: 0
    /** Called at the actual write boundary, never merely when async work is dispatched. */
    @Synchronized fun beginWrite(pass: Pass): Boolean {
        if (!current(pass) || pass.withdrawn) return false
        // Register before touching a View: even partial restore failures need terminal recovery.
        pass.withdrawn = true
        return true
    }
    @Synchronized fun canRecover(pass: Pass): Boolean = pass.withdrawn && pass.root.get()?.let {
        val state = roots[it]
        state?.generation == pass.generation && state.current == null
    } == true
    @Synchronized fun finish(pass: Pass): Boolean {
        val accepted = current(pass)
        pass.root.get()?.let { if (accepted) roots[it]?.current = null }
        pass.tracker.get()?.let { token ->
            trackers[token]?.let { entries ->
                if (entries[pass.inflationId] === pass) entries.remove(pass.inflationId)
                if (entries.isEmpty()) trackers.remove(token)
            }
        }
        return accepted
    }
    @Synchronized fun cancel(tracker: Any): List<Pass> {
        val passes = trackers.remove(tracker)?.values?.toList().orEmpty()
        passes.forEach(::finish)
        return passes
    }
    @Synchronized fun clear() { roots.clear(); trackers.clear(); listeners.clear() }
}
