package com.forgetwolf.miquidass.hook.cards

import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Associate the existing host tracker/inflationId with a root. No scheduling or retry policy. */
internal class CardReapplyRegistry {
    class Pass(root: Any, wrapper: Any, tracker: Any, val inflationId: Int, val generation: Long) {
        val root = WeakReference(root)
        val wrapper = WeakReference(wrapper)
        val tracker = WeakReference(tracker)
    }
    private data class State(var generation: Long = 0, var current: Pass? = null)
    private val roots = WeakHashMap<Any, State>()
    private val trackers = WeakHashMap<Any, MutableMap<Int, Pass>>()

    @Synchronized fun begin(root: Any, wrapper: Any, tracker: Any, inflationId: Int): Pass {
        val state = roots.getOrPut(root) { State() }
        val pass = Pass(root, wrapper, tracker, inflationId, ++state.generation)
        state.current = pass
        trackers.getOrPut(tracker) { mutableMapOf() }[inflationId] = pass
        return pass
    }
    @Synchronized fun find(tracker: Any, inflationId: Int): Pass? = trackers[tracker]?.get(inflationId)
    @Synchronized fun current(pass: Pass): Boolean = pass.root.get()?.let { roots[it]?.current === pass } == true
    @Synchronized fun pending(root: Any): Boolean = roots[root]?.current != null
    @Synchronized fun generation(root: Any): Long = roots[root]?.generation ?: 0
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
    @Synchronized fun clear() { roots.clear(); trackers.clear() }
}
