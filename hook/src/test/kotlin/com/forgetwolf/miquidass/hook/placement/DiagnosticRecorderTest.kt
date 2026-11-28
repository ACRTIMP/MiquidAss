package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.hook.diagnostics.DiagnosticRecorder
import org.junit.Assert.*
import org.junit.Test

class DiagnosticRecorderTest {
    @Test fun unchangedHeightSnapshotsDoNotSpendTheCaptureBudget() {
        val lines = mutableListOf<String>()
        val recorder = DiagnosticRecorder(3, lines::add)
        repeat(20) { recorder.record("height", "same", true) }
        recorder.record("notification.before", "same")
        recorder.record("notification.after", "same")
        assertEquals(3, lines.size)
        assertFalse(recorder.exhausted)
        assertTrue(lines[2].contains("seq=3"))
    }

    @Test fun exhaustedCaptureEmitsOneMarkerAndStops() {
        val lines = mutableListOf<String>()
        val recorder = DiagnosticRecorder(2, lines::add)
        repeat(30) { recorder.record("event", "value=$it") }
        assertTrue(recorder.exhausted)
        assertEquals(3, lines.size)
        assertTrue(lines.last().startsWith("capture-limit=2"))
    }
}
