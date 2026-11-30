package com.forgetwolf.miquidass.hook.placement.port

import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.compat.HostFlows

/** Reconnects the retained H3 source. H4 mode/scope selection is adapter code, not an H3 rule. */
class Hyper3BoundsBinding(
    private val flows: HostFlows,
    private val access: HostAccess,
    private val onFailure: (String, Throwable) -> Unit,
    private val canSelect: () -> Boolean = { true },
) {
    private var inputs: List<Any>? = null
    private val failureSignals = mutableListOf<Any>()
    @Volatile private var failed = false

    fun prepare(source: Any, showing: Any, mode: Any) { inputs = listOf(source, showing, mode) }

    fun bind(system: Any, source: Any, showing: Any, mode: Any, scope: Any): Any {
        prepare(source, showing, mode)
        fun select(values: List<Any?>): Any {
            val baseline = requireNotNull(values[0])
            if (failed) return baseline
            return try {
                val oldBounds = requireNotNull(values[1])
                val top = access.number(oldBounds, "top")
                val bottom = access.number(oldBounds, "bottom")
                val enabled = canSelect() && values[2] == true && (values[3] as? Enum<*>)?.name == "LIST" &&
                    top.isFinite() && bottom.isFinite() && top > 0f && bottom > top
                val result = if (enabled) oldBounds else baseline
                result
            } catch (error: Exception) {
                failed = true
                onFailure("hyper3.bounds", error)
                baseline
            } catch (error: LinkageError) {
                failed = true
                onFailure("hyper3.bounds-link", error)
                baseline
            }
        }
        val failure = synchronized(failureSignals) { flows.mutableState(failed).also { failureSignals.add(it) } }
        val input = listOf(system, source, showing, mode, failure)
        val state = flows.stateIn(flows.combine(input, ::select), scope, select(input.map(access::value)))
        return state
    }

    /** Fresh owner inputs, independent of asynchronous stateIn collection/publication. */
    fun activeBounds(): Any? {
        if (failed) return null
        val current = inputs ?: return null
        return try {
            val bounds = access.value(current[0])
            val top = access.number(bounds, "top")
            val bottom = access.number(bounds, "bottom")
            if (canSelect() && access.value(current[1]) == true && (access.value(current[2]) as? Enum<*>)?.name == "LIST" &&
                top.isFinite() && bottom.isFinite() && top > 0f && bottom > top) bounds else null
        } catch (error: Exception) { invalidate(); onFailure("hyper3.bounds-read", error); null }
        catch (error: LinkageError) { invalidate(); onFailure("hyper3.bounds-read-link", error); null }
    }

    fun invalidate() {
        failed = true
        val signals = synchronized(failureSignals) { failureSignals.toList() }
        signals.forEach { flows.setState(it, true) }
    }
}
