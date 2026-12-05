package com.forgetwolf.miquidass.hook.scroll.p0

import org.junit.Assert.*
import org.junit.Test

class P0PhaseDiagnosticsTest {
    @Test fun disabledAndIrrelevantReasonsNeverReadHost() {
        val p = P0PhaseDiagnostics()
        p.sample(false, "A_unready") { error("must not read") }
        p.sample(true, "applied") { error("must not read") }
    }
    @Test fun exhaustedReasonsNeverReadHostAndDoNotStarveUnready() {
        val p = P0PhaseDiagnostics()
        var reads = 0
        repeat(32) { p.sample(true, "no_op") { reads++; emptyMap() } }
        repeat(32) { p.sample(true, "W_branch_not_intrinsic") { reads++; emptyMap() } }
        repeat(64) { p.sample(true, "A_unready") { reads++; emptyMap() } }
        assertEquals(128, reads)
        for (reason in listOf("no_op", "W_branch_not_intrinsic", "A_unready"))
            assertEquals("phaseContext=limit", p.sample(true, reason) { error("quota exhausted") })
    }
    @Test fun failureConsumesAttemptAndCannotChangeFunctionalGate() {
        val p = P0PhaseDiagnostics()
        repeat(64) { assertTrue(p.sample(true, "A_unready") { throw LinkageError() }.contains("unknown")) }
        p.sample(true, "A_unready") { error("failure must consume quota") }
    }
    @Test fun valuesAreSanitizedAndLabeledAsExitSamples() {
        val s = P0PhaseDiagnostics().sample(true, "A_unready") {
            mapOf("dozing" to "true", "dozeAmount" to "0.5", "showing" to "unknown", "unsafe" to "private text\n")
        }
        assertTrue(s.contains("phaseAt=update_exit"))
        assertTrue(s.contains("dozeAmount=0.5"))
        assertTrue(s.contains("unsafe=unknown"))
        assertFalse(s.contains("private"))
    }
}
