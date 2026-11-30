package com.forgetwolf.miquidass.hook.compat

import java.lang.reflect.Proxy

/** Keep coroutine objects in the host class loader instead of casting across Kotlin runtimes. */
class HostFlows(private val loader: ClassLoader) {
    private val flow = loader.loadClass("kotlinx.coroutines.flow.Flow")
    private val facade = loader.loadClass("kotlinx.coroutines.flow.FlowKt")

    fun combine(inputs: List<Any>, transform: (List<Any?>) -> Any?): Any {
        require(inputs.size in 3..5)
        val function = loader.loadClass("kotlin.jvm.functions.Function${inputs.size + 1}")
        val callback = Proxy.newProxyInstance(loader, arrayOf(function)) { proxy, method, args ->
            when (method.name) {
                "invoke" -> transform(requireNotNull(args).take(inputs.size))
                "toString" -> "MiquidAssBoundsTransform"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.get(0)
                else -> error("Unexpected function method: ${method.name}")
            }
        }
        return requireNotNull(facade.getMethod("combine", *(List(inputs.size) { flow } + function).toTypedArray())
            .invoke(null, *(inputs + callback).toTypedArray()))
    }

    fun mutableState(initial: Any): Any = requireNotNull(loader.loadClass("kotlinx.coroutines.flow.StateFlowKt")
        .getMethod("MutableStateFlow", Any::class.java).invoke(null, initial))

    fun setState(state: Any, value: Any) {
        state.javaClass.getMethod("setValue", Any::class.java).apply { isAccessible = true }.invoke(state, value)
    }

    fun stateIn(source: Any, scope: Any, initial: Any): Any {
        val sharing = loader.loadClass("kotlinx.coroutines.flow.SharingStarted")
        val companion = loader.loadClass("kotlinx.coroutines.flow.SharingStarted\$Companion")
        val lazily = try {
            // R8 flattens the companion property in the inspected SystemUI.
            companion.getDeclaredField("Lazily").apply { isAccessible = true }.get(null)
        } catch (_: NoSuchFieldException) {
            companion.getMethod("getLazily").invoke(sharing.getField("Companion").get(null))
        }
        return requireNotNull(facade.getMethod("stateIn", flow,
            loader.loadClass("kotlinx.coroutines.CoroutineScope"), sharing, Any::class.java)
            .invoke(null, source, scope, lazily, initial))
    }
}
