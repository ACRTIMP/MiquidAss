package com.forgetwolf.miquidass.hook.diagnostics

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Per-callback correlation only. Never participates in placement or feedback decisions. */
internal class H4ScreenTrace(private val limit: Int = 256, private val sink: (String) -> Unit) {
    internal class Call(val id: Long, private val capture: Boolean) {
        var screen: Boolean? = null
        var protocol: String? = null
        var stage = "callback"
        private val fields = linkedMapOf<String, Any?>()
        fun put(key: String, value: Any?) { if (capture) fields[key] = value }
        fun reject(reason: String) { if (capture) fields.putIfAbsent("reason", reason) }
        fun line(): String = "call=$id stage=$stage " + fields.entries.joinToString(" ") { "${it.key}=${it.value}" }
        fun probe(block: () -> Unit) {
            if (!capture) return
            val decisionStage = stage
            try { block() }
            catch (error: Exception) { put("probeError", error.javaClass.simpleName) }
            catch (error: LinkageError) { put("probeError", error.javaClass.simpleName) }
            finally { stage = decisionStage }
        }
    }

    private val sequence = AtomicLong()
    private val records = AtomicInteger()
    // The consumer invocation owns the observation. No second stack can pop an outer call.
    fun begin(): Call = Call(sequence.incrementAndGet(), records.get() < limit)

    /** Finish the explicit observation, never a parent's implicit thread-local frame. */
    fun finish(call: Call?, completed: Boolean) {
        if (call == null) return
        if (call.screen == false && call.protocol == null) return
        call.put("callback", call.protocol ?: if (call.screen == true) "screen" else "unclassified")
        call.put("hostCompleted", completed)
        val index = records.incrementAndGet()
        if (index <= limit) deliver(call.line())
        else if (index == limit + 1) deliver("event=truncated limit=$limit")
    }

    private fun deliver(line: String) {
        try { sink(line) }
        catch (_: Exception) { /* A logging failure must not affect the invocation. */ }
        catch (_: LinkageError) { }
    }
}
