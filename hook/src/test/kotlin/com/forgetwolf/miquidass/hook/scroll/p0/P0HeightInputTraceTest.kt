package com.forgetwolf.miquidass.hook.scroll.p0

import com.forgetwolf.miquidass.hook.diagnostics.P0HeightInputTrace
import org.junit.Assert.*
import org.junit.Test

class P0HeightInputTraceTest {
    private val row = Any()
    private fun snapshot(height: Int = 100) = P0ContentPolicy.Snapshot(
        listOf(P0ContentPolicy.RowInput(row, true, listOf(0, height, 50, height))), listOf(true, 1f))

    @Test fun adjacentSnapshotsIdentifyHeightAndMembershipChanges() {
        val trace = P0HeightInputTrace()
        assertTrue(trace.observe(268, "full_exit", snapshot(1515)).contains("inputDelta=baseline"))
        val result = trace.observe(269, "full_exit", snapshot(1130))
        assertTrue(result.contains("inputFrom=268 inputTo=269"))
        assertTrue(result.contains("1515")); assertTrue(result.contains("1130"))
        assertTrue(result.contains("inputChanges=1"))
        assertTrue(trace.changed)
        assertTrue(trace.observe(270, "full_exit", snapshot().copy(rows = emptyList())).contains("rows:1>0"))
    }
    @Test fun changeOutputHasItsOwnHardQuotaAndCountsFailedWrites() {
        val output = P0HeightInputTrace.Output(); var attempts = 0
        repeat(200) { output.record("test") { attempts++; throw LinkageError() } }
        assertEquals(128, attempts)
    }
    @Test fun presentationOnlyChangesDoNotSpendHeightOutputQuota() {
        val trace = P0HeightInputTrace()
        val a = snapshot().copy(rows = listOf(P0ContentPolicy.RowInput(row, true, listOf(0, 100, 50, 100), listOf(100, 50, 100))))
        trace.observe(1, "full_exit", a)
        val b = a.copy(rows = listOf(a.rows[0].copy(values = listOf(4, 100, 50, 100))))
        assertTrue(trace.observe(2, "full_exit", b).contains("inputChanges=1"))
        assertFalse(trace.changed)
    }
    @Test fun missingSnapshotIsReportedAsGapRatherThanUnchangedInput() {
        val trace = P0HeightInputTrace(); trace.observe(1, "full_exit", snapshot())
        assertTrue(trace.observe(2, "entry_only", null).contains("unavailable"))
        val result = trace.observe(3, "entry_only", snapshot())
        assertTrue(result.contains("inputGap=true")); assertTrue(result.contains("inputPreviousPhase=full_exit"))
    }
    @Test fun metadataLimitsAreExplicitAndArbitraryStringsNeverLeak() {
        val trace = P0HeightInputTrace()
        val many = snapshot().copy(rows = List(70) { P0ContentPolicy.RowInput(Any(), true, listOf("secret-title")) })
        assertTrue(trace.observe(1, "full_exit", many).contains("inputTruncated=true"))
        val result = trace.observe(2, "full_exit", snapshot())
        assertFalse(result.contains("secret-title")); assertTrue(result.contains("inputChangesOmitted="))
    }
    @Test fun changedConfigurationIsFlaggedWithoutPrintingDeviceDescription() {
        val trace = P0HeightInputTrace()
        val a = snapshot().copy(globals = List(17) { 0 } + "old config secret")
        trace.observe(1, "full_exit", a)
        val result = trace.observe(2, "full_exit", a.copy(globals = List(17) { 0 } + "new config secret"))
        assertTrue(result.contains("g17:changed")); assertFalse(result.contains("secret"))
    }
}
