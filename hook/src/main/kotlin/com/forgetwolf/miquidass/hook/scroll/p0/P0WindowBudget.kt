package com.forgetwolf.miquidass.hook.scroll.p0

import java.lang.ref.WeakReference

/** A committed original-V budget. Host identities are weak, never an owned list of Views. */
internal class P0WindowBudget(
    val updateId: Long,
    val intrinsic: Float,
    val fullIntrinsic: Float,
    snapshot: P0ContentPolicy.Snapshot,
) {
    private sealed interface Input {
        fun matches(value: Any): Boolean
        class Value(private val value: Any) : Input {
            override fun matches(value: Any) = this.value == value
        }
        class Identity(value: Any) : Input {
            private val ref = WeakReference(value)
            override fun matches(value: Any) = ref.get() === value
        }
        class Values(values: List<*>) : Input {
            private val inputs = values.map { capture(requireNotNull(it)) }
            override fun matches(value: Any) = value is List<*> && value.size == inputs.size &&
                inputs.indices.all { i -> value[i]?.let { inputs[i].matches(it) } == true }
        }
    }
    private class Row(row: P0ContentPolicy.RowInput) {
        val ref = WeakReference(row.identity)
        val showable = row.showable
        val projected = row.windowValues != null
        val rawValues = row.values.map(::capture)
        val windowValues = row.windowValues?.map(::capture)
        fun mismatch(row: P0ContentPolicy.RowInput, allowPresentationChange: Boolean): String? {
            if (ref.get() !== row.identity) return "identity"
            if (showable != row.showable) return "showable"
            if (projected != (row.windowValues != null)) return "projection"
            val values = if (allowPresentationChange) windowValues ?: rawValues else rawValues
            val current = if (allowPresentationChange) row.windowValues ?: row.values else row.values
            if (values.size != current.size) return "value_count"
            return values.indices.firstOrNull { !values[it].matches(current[it]) }?.let { "value_$it" }
        }
    }
    private val rows = snapshot.rows.map(::Row)
    private val globals = snapshot.globals.map(::capture)
    private val validInputs = snapshot.inputIssue == null
    fun mismatch(snapshot: P0ContentPolicy.Snapshot, allowPresentationChange: Boolean = false): String? {
        if (!validInputs || snapshot.inputIssue != null) return "input_issue"
        if (rows.size != snapshot.rows.size) return "row_count"
        rows.indices.forEach { i -> rows[i].mismatch(snapshot.rows[i], allowPresentationChange)?.let { return "row_${i}_$it" } }
        if (globals.size != snapshot.globals.size) return "global_count"
        return globals.indices.firstOrNull { !globals[it].matches(snapshot.globals[it]) }?.let { "global_$it" }
    }
    fun matches(snapshot: P0ContentPolicy.Snapshot, allowPresentationChange: Boolean = false) =
        mismatch(snapshot, allowPresentationChange) == null

    fun rejection(snapshot: P0ContentPolicy.Snapshot, real: Float, ready: Boolean, pending: Boolean,
                  allowPresentationChange: Boolean = false): String? = when {
        !ready -> "scope_unready"
        pending -> "recovery_pending"
        real != fullIntrinsic -> "intrinsic"
        else -> mismatch(snapshot, allowPresentationChange)
    }

    fun canServe(snapshot: P0ContentPolicy.Snapshot, real: Float, ready: Boolean, pending: Boolean): Boolean =
        rejection(snapshot, real, ready, pending) == null

    companion object {
        private fun capture(value: Any): Input = when (value) {
            is Number, is Boolean, is String -> Input.Value(value)
            is List<*> -> Input.Values(value)
            else -> Input.Identity(value)
        }
    }
}
