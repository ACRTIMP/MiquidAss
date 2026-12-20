package com.forgetwolf.miquidass.hook.placement.anchor

import com.forgetwolf.miquidass.hook.diagnostics.H4ScreenTrace
import org.junit.Assert.*
import org.junit.Test

class H4ScreenTraceTest {
    @Test fun nestedObservationFailureCannotBorrowOrFinishOuterCall() {
        val lines = mutableListOf<String>()
        val trace = H4ScreenTrace(sink = lines::add)
        val scope = H4ConsumerScope<H4ScreenTrace.Call>()
        scope.enter()
        val outer = trace.begin().apply { screen = true }
        scope.observe(outer)
        scope.enter()
        val failed = H4FailureIsolation.attempt<H4ScreenTrace.Call> { throw LinkageError("observation init") }
        if (failed != null) scope.observe(failed)
        assertNull(scope.observation)
        val inner = scope.observation
        scope.exit()
        trace.finish(inner, true)
        assertTrue(lines.isEmpty())
        assertSame(outer, scope.observation)
        scope.exit()
        trace.finish(outer, true)
        assertEquals(1, lines.size)
    }

    @Test fun callbackFailureBeforeClassificationIsStillVisible() {
        val lines = mutableListOf<String>()
        val trace = H4ScreenTrace(sink = lines::add)
        val call = trace.begin().apply { stage = "callback.identity"; put("enterError", "NoSuchFieldException") }
        trace.finish(call, true)
        assertTrue(lines.single().contains("NoSuchFieldException"))
        assertTrue(lines.single().contains("hostCompleted=true"))
    }

    @Test fun probeFailureAndLogFailurePreserveDecisionStageAndFirstReason() {
        val trace = H4ScreenTrace { throw IllegalStateException("sink unavailable") }
        val call = trace.begin().apply { screen = true; stage = "decision"; reject("showing") }
        call.probe { call.stage = "probe.read"; throw NoSuchFieldException("supplemental") }
        call.reject("selection")
        assertTrue(call.line().contains("reason=showing"))
        assertTrue(call.line().contains("probeError=NoSuchFieldException"))
        assertEquals("decision", call.stage)
        trace.finish(call, false)
    }

    @Test fun boundedOutputHasOneTruncationMarker() {
        val lines = mutableListOf<String>()
        val trace = H4ScreenTrace(2, lines::add)
        repeat(5) { trace.finish(trace.begin().apply { screen = true }, true) }
        assertEquals(3, lines.size)
        assertEquals("event=truncated limit=2", lines.last())
    }

    @Test fun exhaustedBudgetStopsSupplementalHostReads() {
        val trace = H4ScreenTrace(1) { }
        trace.finish(trace.begin().apply { screen = true }, true)
        var reads = 0
        val call = trace.begin().apply { screen = true; probe { reads++ } }
        trace.finish(call, true)
        assertEquals(0, reads)
    }
    @Test fun fullAodContentIsRecordedWithoutClaimingScreenOwnership() {
        val lines = mutableListOf<String>()
        val trace = H4ScreenTrace(sink = lines::add)
        trace.finish(trace.begin().apply { screen = false }, true)
        assertTrue(lines.isEmpty())
        val content = trace.begin().apply { screen = false; protocol = "full-aod-content" }
        trace.finish(content, true)
        assertFalse(content.screen!!)
        assertTrue(lines.single().contains("callback=full-aod-content"))
        assertTrue(lines.single().contains("hostCompleted=true"))
    }

}
