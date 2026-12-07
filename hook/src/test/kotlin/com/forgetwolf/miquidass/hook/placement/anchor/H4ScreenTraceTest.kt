package com.forgetwolf.miquidass.hook.placement.anchor

import com.forgetwolf.miquidass.hook.diagnostics.H4ScreenTrace
import org.junit.Assert.*
import org.junit.Test

class H4ScreenTraceTest {
    @Test fun nestedNonScreenMasksAndRestoresOuterCall() {
        val lines = mutableListOf<String>()
        val trace = H4ScreenTrace(sink = lines::add)
        val outer = trace.enter().apply { screen = true }
        trace.enter().apply { screen = false }
        assertNotSame(outer, trace.current())
        trace.finish(true)
        assertSame(outer, trace.current())
        trace.finish(true)
        assertNull(trace.current())
        assertEquals(1, lines.size)
    }

    @Test fun callbackFailureBeforeClassificationIsStillVisible() {
        val lines = mutableListOf<String>()
        val trace = H4ScreenTrace(sink = lines::add)
        trace.enter().apply { stage = "callback.identity"; put("enterError", "NoSuchFieldException") }
        trace.finish(true)
        assertTrue(lines.single().contains("NoSuchFieldException"))
        assertTrue(lines.single().contains("hostCompleted=true"))
    }

    @Test fun probeFailureAndLogFailureDoNotLeakScopeOrChangeFirstReason() {
        val trace = H4ScreenTrace { throw IllegalStateException("sink unavailable") }
        val call = trace.enter().apply { screen = true; stage = "decision"; reject("showing") }
        call.probe { call.stage = "probe.read"; throw NoSuchFieldException("supplemental") }
        call.reject("selection")
        assertTrue(call.line().contains("reason=showing"))
        assertTrue(call.line().contains("probeError=NoSuchFieldException"))
        assertEquals("decision", call.stage)
        trace.finish(false)
        assertNull(trace.current())
    }

    @Test fun boundedOutputHasOneTruncationMarkerAndDoesNotRetainFrames() {
        val lines = mutableListOf<String>()
        val trace = H4ScreenTrace(2, lines::add)
        repeat(5) { trace.enter().screen = true; trace.finish(true) }
        assertEquals(3, lines.size)
        assertEquals("event=truncated limit=2", lines.last())
        assertNull(trace.current())
    }

    @Test fun exhaustedBudgetStopsSupplementalHostReads() {
        val trace = H4ScreenTrace(1) { }
        trace.enter().screen = true
        trace.finish(true)
        var reads = 0
        trace.enter().apply { screen = true; probe { reads++ } }
        trace.finish(true)
        assertEquals(0, reads)
    }
}
