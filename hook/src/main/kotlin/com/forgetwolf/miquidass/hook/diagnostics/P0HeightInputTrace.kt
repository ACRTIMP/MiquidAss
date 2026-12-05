package com.forgetwolf.miquidass.hook.diagnostics

import com.forgetwolf.miquidass.hook.scroll.p0.P0ContentPolicy

/** Diagnostic comparison only. Copies scalars/IDs, never retains a View or a functional budget. */
internal class P0HeightInputTrace {
    private data class Inputs(val update: Long, val phase: String, val rows: List<String>, val heightRows: List<String>,
                              val globals: List<String>, val count: Int)
    private var previous: Inputs? = null
    private var gap = false
    var changed = false
        private set

    fun observe(update: Long, phase: String, snapshot: P0ContentPolicy.Snapshot?): String {
        changed = false
        if (snapshot == null || snapshot.inputIssue != null) {
            gap = true
            return "inputDelta=unavailable inputPhase=$phase"
        }
        val now = Inputs(update, phase, snapshot.rows.take(64).mapIndexed { i, row ->
            "$i:${System.identityHashCode(row.identity)}:${row.showable}:${row.values.joinToString(",") { scalar(it) }}"
        }, snapshot.rows.take(64).mapIndexed { i, row ->
            "$i:${System.identityHashCode(row.identity)}:${row.showable}:${(row.windowValues ?: row.values).joinToString(",") { scalar(it) }}"
        }, snapshot.globals.mapIndexed { i, value ->
            // Configuration is compared without emitting its complete device description.
            if (i == 17 && value is String) value else scalar(value)
        }, snapshot.rows.size)
        val old = previous
        previous = now
        val missing = gap; gap = false
        if (old == null) return "inputDelta=baseline inputPhase=$phase inputRows=${now.count} inputTruncated=${now.count > 64}"
        val changes = mutableListOf<String>()
        if (old.count != now.count) changes += "rows:${old.count}>${now.count}"
        for (i in 0 until maxOf(old.rows.size, now.rows.size)) {
            if (old.rows.getOrNull(i) != now.rows.getOrNull(i))
                changes += "r$i:${old.rows.getOrNull(i) ?: "absent"}>${now.rows.getOrNull(i) ?: "absent"}"
        }
        for (i in 0 until maxOf(old.globals.size, now.globals.size)) {
            if (old.globals.getOrNull(i) != now.globals.getOrNull(i))
                changes += if (i == 17) "g17:changed" else "g$i:${old.globals.getOrNull(i)}>${now.globals.getOrNull(i)}"
        }
        // Don't spend the height-change quota on normal stacking's pure VISIBLE/INVISIBLE switch.
        // Raw changes remain in inputDelta for the first-MOVE ring.
        changed = old.count != now.count || old.heightRows != now.heightRows || old.globals != now.globals
        return "inputFrom=${old.update} inputTo=$update inputPhase=$phase inputPreviousPhase=${old.phase} " +
            "inputGap=$missing inputTruncated=${old.count > 64 || now.count > 64} " +
            "inputChanges=${changes.size} inputDelta=${changes.take(8).joinToString(";").ifEmpty { "same" }} " +
            "inputChangesOmitted=${(changes.size - 8).coerceAtLeast(0)}"
    }

    private fun scalar(value: Any?): String = when (value) {
        null -> "null"
        is Number, is Boolean -> value.toString()
        is String -> if (value == "no_shelf") value else "string"
        is List<*> -> value.take(64).joinToString(",", "[", if (value.size > 64) ",truncated]" else "]") { scalar(it) }
        else -> "id${System.identityHashCode(value)}"
    }

    class Output {
        private var attempts = 0
        @Synchronized fun record(detail: String, sink: (String) -> Unit) {
            if (attempts >= 128) return
            attempts++
            try { sink(if (attempts == 128) "event=diag.limit bucket=height_inputs capture-limit=128"
                else "event=height_input_change bucket=height_inputs $detail") }
            catch (_: Exception) { } catch (_: LinkageError) { }
        }
    }
    companion object { val output by lazy { Output() } }
}
