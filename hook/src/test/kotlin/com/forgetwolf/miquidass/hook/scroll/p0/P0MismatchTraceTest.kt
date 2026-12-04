package com.forgetwolf.miquidass.hook.scroll.p0

import com.forgetwolf.miquidass.hook.diagnostics.P0MismatchTrace
import org.junit.Assert.*
import org.junit.Test

class P0MismatchTraceTest {
    private fun sample(id: Long, miss: String = "none", field: String = "none", session: Long = 1) =
        P0MismatchTrace.Sample(id, 42, 7, session, null, id, true, miss,
            "committed_original_v", false, field, "intrinsic", false)

    @Test fun normalWindowsOnlyBufferAndFirstMismatchDumpsLast32InOrder() {
        val trace = P0MismatchTrace(); val output = mutableListOf<String>()
        (1L..39L).forEach { trace.record(sample(it), output::add) }
        assertTrue(output.isEmpty())
        trace.record(sample(40, "W_inputs_or_phase_changed", "row_3_value_0"), output::add)
        assertEquals(34, output.size)
        assertTrue(output.first().startsWith("event=trace_begin bucket=trace"))
        val rows = output.filter { it.startsWith("event=trace ") }
        assertEquals(32, rows.size)
        assertTrue(rows.first().contains("stackEndCallId=9 "))
        assertTrue(rows.last().contains("stackEndCallId=40 "))
        assertTrue(rows.last().contains("wInputMismatch=row_3_value_0"))
        assertTrue(output.last().startsWith("event=trace_end bucket=trace"))
    }

    @Test fun sameMismatchDoesNotDumpContinuouslyButNewSessionOrFieldDoes() {
        val trace = P0MismatchTrace(); val output = mutableListOf<String>()
        trace.record(sample(1, "W_inputs_or_phase_changed", "intrinsic"), output::add)
        val first = output.size
        trace.record(sample(2), output::add)
        trace.record(sample(3, "W_inputs_or_phase_changed", "intrinsic"), output::add)
        assertEquals(first, output.size)
        trace.record(sample(4, "W_inputs_or_phase_changed", "global_16"), output::add)
        trace.record(sample(5, "W_inputs_or_phase_changed", "global_16", session = 2), output::add)
        assertEquals(3, output.count { it.startsWith("event=trace_begin ") })
    }

    @Test fun unrelatedMissDoesNotTriggerDump() {
        val trace = P0MismatchTrace(); val output = mutableListOf<String>()
        trace.record(sample(1, "W_scope_unready"), output::add)
        assertTrue(output.isEmpty())
    }

    @Test fun allMarkersAndSamplesShareHard128LineLimit() {
        val trace = P0MismatchTrace(); val output = mutableListOf<String>()
        (1L..32L).forEach { trace.record(sample(it), output::add) }
        (33L..200L).forEach { trace.record(sample(it, "W_inputs_or_phase_changed", "intrinsic", session = it), output::add) }
        assertEquals(128, output.size)
        assertEquals("event=diag.limit pid=42 bucket=trace capture-limit=128", output.last())
    }

    @Test fun throwingSinkCannotEscapeAndStillConsumesQuota() {
        val trace = P0MismatchTrace(); var attempts = 0
        (1L..200L).forEach { id ->
            trace.record(sample(id, "W_inputs_or_phase_changed", "intrinsic", session = id)) {
                attempts++
                if (attempts % 2 == 0) throw LinkageError("test") else throw IllegalStateException("test")
            }
        }
        assertEquals(128, attempts)
    }
}
