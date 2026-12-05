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
    private var composedSource: Any? = null
    private var composedBottom = Float.NaN
    private var composedBounds: Any? = null

    fun prepare(source: Any, showing: Any, mode: Any, safeBottom: Any) {
        inputs = listOf(source, showing, mode, safeBottom)
    }

    /** Passive input observation: never compose/select bounds or publish failure signals. */
    internal fun diagnosticFields(): Map<String, String> {
        val current = inputs
        fun number(block: () -> Float): String = try {
            block().let { if (it.isFinite()) it.toString() else "unknown" }
        } catch (_: Exception) { "unknown" } catch (_: LinkageError) { "unknown" }
        return mapOf("boundsFailed" to failed.toString(), "boundsPrepared" to (current != null).toString(),
            "boundsSourceTop" to if (current == null) "unknown" else number { access.number(access.value(current[0]), "top") },
            "boundsSafeBottom" to if (current == null) "unknown" else number { (access.value(current[3]) as Number).toFloat() })
    }

    /** Retained clock top and animation, with the current owner's H4 effective bottom. */
    @Synchronized private fun compose(source: Any, bottom: Any): Any? {
        val top = access.number(source, "top")
        val end = (bottom as Number).toFloat()
        if (!top.isFinite() || top <= 0f || !end.isFinite() || end <= top) return null
        // Event adapters use bounds identity to reject a changed selection mid-call.
        // Host bounds are immutable; reuse only while both current inputs still match.
        if (source === composedSource && end == composedBottom) return composedBounds
        val result = source.javaClass.getDeclaredConstructor(Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
            .newInstance(top, end, access.field(source, "isAnimated"))
        composedSource = source
        composedBottom = end
        composedBounds = result
        return result
    }

    fun bind(system: Any, source: Any, showing: Any, mode: Any, safeBottom: Any, scope: Any): Any {
        prepare(source, showing, mode, safeBottom)
        fun select(values: List<Any?>): Any {
            val baseline = requireNotNull(values[0])
            if (failed) return baseline
            return try {
                val oldBounds = values[1] ?: return baseline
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
        // Keep the host's combine arities (3..5); bottom updates publish even if top is unchanged.
        val geometry = flows.combine(listOf(source, safeBottom, showing)) { values ->
            try {
                if (values[2] == true) compose(requireNotNull(values[0]), requireNotNull(values[1])) else null
            } catch (error: Exception) { invalidate(); onFailure("hyper3.bounds-compose", error); null }
            catch (error: LinkageError) { invalidate(); onFailure("hyper3.bounds-compose-link", error); null }
        }
        val input = listOf(system, geometry, showing, mode, failure)
        val initial = select(listOf(access.value(system), activeBounds(), access.value(showing), access.value(mode), failed))
        val state = flows.stateIn(flows.combine(input, ::select), scope, initial)
        return state
    }

    /** Fresh owner inputs, independent of asynchronous stateIn collection/publication. */
    fun activeBounds(): Any? {
        if (failed) return null
        val current = inputs ?: return null
        return try {
            if (!canSelect() || access.value(current[1]) != true ||
                (access.value(current[2]) as? Enum<*>)?.name != "LIST") null
            else compose(access.value(current[0]), access.value(current[3]))
        } catch (error: Exception) { invalidate(); onFailure("hyper3.bounds-read", error); null }
        catch (error: LinkageError) { invalidate(); onFailure("hyper3.bounds-read-link", error); null }
    }

    fun invalidate() {
        failed = true
        val signals = synchronized(failureSignals) { failureSignals.toList() }
        signals.forEach { flows.setState(it, true) }
    }
}
