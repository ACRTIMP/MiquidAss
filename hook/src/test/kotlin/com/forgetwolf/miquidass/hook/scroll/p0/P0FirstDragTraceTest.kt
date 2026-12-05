package com.forgetwolf.miquidass.hook.scroll.p0

import com.forgetwolf.miquidass.hook.diagnostics.P0FirstDragTrace
import org.junit.Assert.*
import org.junit.Test

class P0FirstDragTraceTest {
    @Test fun firstMoveDumps32EntriesEvenWithoutAnotherTrueSetter() {
        val trace = P0FirstDragTrace(); val output = mutableListOf<String>()
        (1..40).forEach { trace.record(7, "update=$it", output::add) }
        assertTrue(output.isEmpty())
        trace.begin(7, "nativeDragged=true", output::add)
        assertEquals(33, output.size)
        assertTrue(output[1].endsWith("update=9")); assertTrue(output.last().endsWith("update=40"))
        trace.begin(7, "again", output::add)
        assertEquals(33, output.size)
    }
    @Test fun captureNeverMixesOwnersOrRearmsAfterEnd() {
        val trace = P0FirstDragTrace(); val output = mutableListOf<String>()
        trace.record(8, "other", output::add); trace.begin(7, "", output::add)
        trace.record(8, "other", output::add); trace.end(8, "up", output::add)
        assertFalse(output.any { it.contains("other") })
        trace.end(7, "up", output::add)
        repeat(16) { trace.record(7, "tail=$it", output::add) }
        val count = output.size
        trace.begin(8, "again", output::add); trace.record(7, "late", output::add)
        assertEquals(count, output.size); assertTrue(trace.exhausted)
        assertTrue(output.last().contains("reason=tail_limit"))
    }
    @Test fun firstMoveExitIsOnceAndHostThrowReleasesCapture() {
        val trace = P0FirstDragTrace(); val output = mutableListOf<String>()
        trace.begin(7, "", output::add)
        trace.moveExit(7, false, output::add); trace.moveExit(7, true, output::add)
        trace.end(7, "cancel", output::add)
        assertEquals(1, output.count { it.contains("event=first_move_exit") })
        assertEquals(1, output.count { it.contains("event=touch_end") })
        assertTrue(output.last().contains("reason=host_throw"))
    }
    @Test fun hardQuotaCountsAllMarkersAndThrowingSinkAttempts() {
        val trace = P0FirstDragTrace(); var attempts = 0
        val sink: (String) -> Unit = { attempts++; throw IllegalStateException() }
        repeat(32) { trace.record(7, "history=$it", sink) }
        trace.begin(7, "", sink)
        repeat(200) { trace.record(7, "active=$it", sink) }
        assertEquals(128, attempts)
    }
    @Test fun independentInstanceNeedsNoGeneralDiagnosticQuota() {
        val trace = P0FirstDragTrace(); val output = mutableListOf<String>()
        trace.begin(7, "", output::add); trace.record(7, "commit=true", output::add)
        assertTrue(output.last().contains("commit=true"))
    }
}
