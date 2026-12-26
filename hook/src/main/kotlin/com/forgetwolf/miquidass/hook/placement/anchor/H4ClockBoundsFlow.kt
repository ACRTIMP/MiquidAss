package com.forgetwolf.miquidass.hook.placement.anchor

import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/** Add clock inputs BEFORE the existing host stateIn. No second scope/job or polling. */
internal class H4ClockBoundsFlow(private val loader: ClassLoader) : AutoCloseable {
    companion object {
        internal fun combineInputs(loader: ClassLoader, original: Any, minimum: Any, template: Any,
                                   transform: (Any, Float, Boolean) -> Any): Any {
            val flow = loader.loadClass("kotlinx.coroutines.flow.Flow")
            val function = loader.loadClass("kotlin.jvm.functions.Function4")
            val combine = loader.loadClass("kotlinx.coroutines.flow.FlowKt")
                .getDeclaredMethod("combine", flow, flow, flow, function)
            val callback = Proxy.newProxyInstance(function.classLoader, arrayOf(function)) { proxy, method, args ->
                when (method.name) {
                    "invoke" -> transform(requireNotNull(args?.get(0)), (args[1] as Number).toFloat(), args[2] as Boolean)
                    "equals" -> proxy === args?.get(0)
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "MiquidAssClockBounds"
                    else -> error("Unexpected clock bounds callback ${method.name}")
                }
            }
            return try { requireNotNull(combine.invoke(null, original, minimum, template, callback)) }
                catch (error: InvocationTargetException) { throw error.targetException }
        }
    }
    @Volatile private var enabled = true
    private val bounds = loader.loadClass("com.android.systemui.common.shared.model.NotificationContainerBounds")
    private val flow = loader.loadClass("kotlinx.coroutines.flow.Flow")
    private val function = loader.loadClass("kotlin.jvm.functions.Function4")
    private val flowKt = loader.loadClass("kotlinx.coroutines.flow.FlowKt")
    // Preflight the exact host overload before any hooks are installed.
    private val combine = flowKt.getDeclaredMethod("combine", flow, flow, flow, function)
    private val stateIn = flowKt.getDeclaredMethod("stateIn", flow,
        loader.loadClass("kotlinx.coroutines.CoroutineScope"),
        loader.loadClass("kotlinx.coroutines.flow.SharingStarted"), Any::class.java)
    private data class Context(val scope: Any, val minimum: Any, val template: Any,
                               val transform: (Any, Float, Boolean) -> Any, var wrapped: Boolean = false)
    private val active = ThreadLocal<Context?>()

    fun install(installation: BaseHook.Installation, factory: Class<*>,
                inputs: (Any) -> Triple<Any, Any, Any>,
                transform: (Any, Any, Float, Boolean) -> Any) {
        installation.arguments(stateIn, "clock-inputs-before-state-in") { chain ->
            val current = active.get()
            if (!enabled || current == null || current.wrapped || chain.getArg(1) !== current.scope ||
                !bounds.isInstance(chain.getArg(3))) null else {
                val combined = combineInputs(loader, requireNotNull(chain.getArg(0)), current.minimum, current.template) { original, c, template ->
                    if (enabled) current.transform(original, c, template) else original
                }
                current.wrapped = true
                arrayOf(combined, chain.getArg(1), chain.getArg(2), chain.getArg(3))
            }
        }
        installation.scopedAfter(factory.getDeclaredMethod("invoke"), "clock-bounds-factory",
            enter = { chain ->
                val previous = active.get()
                val instance = requireNotNull(chain.thisObject)
                val (minimum, template, scope) = inputs(instance)
                active.set(Context(scope, minimum, template, { bounds, c, enabled ->
                    transform(instance, bounds, c, enabled)
                }))
                previous
            },
            transform = { _, _, original -> original },
            leave = { _, previous, _ -> if (previous == null) active.remove() else active.set(previous) })
    }

    override fun close() { enabled = false; active.remove() }
}
