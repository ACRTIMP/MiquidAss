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
        val values = row.values.map(::capture)
        fun matches(row: P0ContentPolicy.RowInput) = ref.get() === row.identity && showable == row.showable &&
            values.size == row.values.size && values.indices.all { values[it].matches(row.values[it]) }
    }
    private val rows = snapshot.rows.map(::Row)
    private val globals = snapshot.globals.map(::capture)
    private val validInputs = snapshot.inputIssue == null
    fun matches(snapshot: P0ContentPolicy.Snapshot) = validInputs && snapshot.inputIssue == null && rows.size == snapshot.rows.size &&
        rows.indices.all { rows[it].matches(snapshot.rows[it]) } && globals.size == snapshot.globals.size &&
        globals.indices.all { globals[it].matches(snapshot.globals[it]) }

    fun canServe(snapshot: P0ContentPolicy.Snapshot, real: Float, ready: Boolean, pending: Boolean): Boolean =
        ready && !pending && real == fullIntrinsic && matches(snapshot)

    companion object {
        private fun capture(value: Any): Input = when (value) {
            is Number, is Boolean, is String -> Input.Value(value)
            is List<*> -> Input.Values(value)
            else -> Input.Identity(value)
        }
    }
}
