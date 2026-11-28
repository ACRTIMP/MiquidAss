package com.forgetwolf.miquidass.hook.placement.port

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/** H4 adapter: normalize before native stateIn/distinct, rather than overriding clock output. */
class Hyper3StateSource(
    private val collectorType: Class<*>,
    private val listState: Any,
    private val numberState: Any,
    private val active: () -> Boolean,
    private val onCorrection: () -> Unit,
    private val onFailure: (Throwable) -> Unit = {},
) {
    @Volatile private var failed = false
    init {
        require(collectorType.isInterface)
        require(collectorType.methods.any { it.name == "emit" && it.parameterCount == 2 })
    }

    fun collector(downstream: Any): Any = Proxy.newProxyInstance(
        collectorType.classLoader, arrayOf(collectorType),
    ) { proxy, method, args ->
        when (method.name) {
            "emit" -> {
                val forwarded = requireNotNull(args).copyOf()
                if (!failed && forwarded[0] === numberState) {
                    // Guard adapter work only; downstream failures must never be retried.
                    try {
                        if (active()) { forwarded[0] = listState; onCorrection() }
                    } catch (error: Exception) {
                        failed = true; forwarded[0] = args[0]; onFailure(error)
                    } catch (error: LinkageError) {
                        failed = true; forwarded[0] = args[0]; onFailure(error)
                    }
                }
                // Keep the host continuation and suspension marker, and never retry emit.
                try { method.invoke(downstream, *forwarded) }
                catch (error: InvocationTargetException) { throw error.targetException }
            }
            "toString" -> "MiquidAssStateSource"
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.get(0)
            else -> error("Unexpected collector method: ${method.name}")
        }
    }
}
