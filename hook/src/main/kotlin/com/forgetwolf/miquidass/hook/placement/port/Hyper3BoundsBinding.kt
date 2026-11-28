package com.forgetwolf.miquidass.hook.placement.port

import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.compat.HostFlows

/** Reconnects the retained H3 source. H4 mode/scope selection is adapter code, not an H3 rule. */
class Hyper3BoundsBinding(
    private val flows: HostFlows,
    private val access: HostAccess,
    private val onFailure: (String, Throwable) -> Unit,
    private val onSelection: (Boolean) -> Unit = {},
) {
    private val legacyValues = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Any, Boolean>())
    @Volatile private var published: Any? = null
    @Volatile private var failed = false

    fun bind(system: Any, source: Any, showing: Any, mode: Any, scope: Any): Any {
        fun select(values: List<Any?>): Any {
            val baseline = requireNotNull(values[0])
            if (failed) return baseline
            return try {
                val oldBounds = requireNotNull(values[1])
                val top = access.number(oldBounds, "top")
                val bottom = access.number(oldBounds, "bottom")
                val enabled = values[2] == true && (values[3] as? Enum<*>)?.name == "LIST" &&
                    top.isFinite() && bottom.isFinite() && top > 0f && bottom > top
                val result = if (enabled) oldBounds else baseline
                legacyValues[result] = enabled
                onSelection(enabled)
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
        val input = listOf(system, source, showing, mode)
        val state = flows.stateIn(flows.combine(input, ::select), scope, select(input.map(access::value)))
        published = state
        return state
    }

    fun activeBounds(): Any? {
        if (failed) return null
        val state = published ?: return null
        val value = access.value(state)
        return if (legacyValues[value] == true) value else null
    }
}
