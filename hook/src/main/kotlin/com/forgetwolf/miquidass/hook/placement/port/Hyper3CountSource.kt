package com.forgetwolf.miquidass.hook.placement.port

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/** Owner-scoped H3 capacity at H4's three-flow resolver, preserving native continuation. */
class Hyper3CountSource(
    private val functionType: Class<*>,
    private val active: () -> Boolean,
    private val onFailure: (Throwable) -> Unit,
) {
    @Volatile private var failed = false

    init {
        require(functionType.isInterface)
        require(functionType.methods.any { it.name == "invoke" && it.parameterCount == 4 })
    }

    fun transform(original: Any): Any = Proxy.newProxyInstance(
        functionType.classLoader, arrayOf(functionType),
    ) { proxy, method, args ->
        when (method.name) {
            "invoke" -> {
                val parameters = requireNotNull(args)
                val selected = if (!failed && parameters[2] == true) {
                    try { active() }
                    catch (error: Exception) { failed = true; onFailure(error); false }
                    catch (error: LinkageError) { failed = true; onFailure(error); false }
                } else false
                if (selected) parameters[0] else {
                    // Do not catch downstream failures as eligibility failures and replay them.
                    try { method.invoke(original, *parameters) }
                    catch (error: InvocationTargetException) { throw error.targetException }
                }
            }
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.get(0)
            "toString" -> "MiquidAssOwnedCapacity"
            else -> error("Unexpected capacity transform ${method.name}")
        }
    }
}
