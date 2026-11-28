package com.forgetwolf.miquidass.hook.compat

import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/** Only explicit, inspected contracts; no fuzzy field-name or numeric-resource guessing. */
class HostAccess {
    private data class Key(val owner: Class<*>, val name: String)
    private val fields = ConcurrentHashMap<Key, Field>()
    private val getters = ConcurrentHashMap<Key, Method>()

    private fun member(owner: Any, name: String): Field = fields.getOrPut(Key(owner.javaClass, name)) {
        var type: Class<*>? = owner.javaClass
        var found: Field? = null
        while (type != null && found == null) {
            found = try { type.getDeclaredField(name) } catch (_: NoSuchFieldException) { null }
            type = type.superclass
        }
        requireNotNull(found) { "Missing ${owner.javaClass.name}.$name" }.apply { isAccessible = true }
    }

    fun nullableField(owner: Any, name: String): Any? = member(owner, name).get(owner)
    fun field(owner: Any, name: String): Any = nullableField(owner, name)
        ?: error("Null ${owner.javaClass.name}.$name")
    fun setField(owner: Any, name: String, value: Any?) = member(owner, name).set(owner, value)

    fun call(owner: Any, name: String): Any = getters.getOrPut(Key(owner.javaClass, name)) {
        owner.javaClass.getMethod(name).apply { isAccessible = true }
    }.invoke(owner) ?: error("Null ${owner.javaClass.name}.$name()")

    fun value(flow: Any): Any = call(flow, "getValue")
    fun lazy(value: Any): Any = call(value, "get")
    fun number(owner: Any, name: String): Float = (field(owner, name) as Number).toFloat()
}
