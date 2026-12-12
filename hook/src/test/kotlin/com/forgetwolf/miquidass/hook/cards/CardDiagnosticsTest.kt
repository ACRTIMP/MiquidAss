package com.forgetwolf.miquidass.hook.cards

import com.forgetwolf.miquidass.hook.diagnostics.DiagnosticRecorder
import org.junit.Assert.*
import org.junit.Test

class CardDiagnosticsTest {
    @Test fun summaryRecoveryAndChangedParentRemainVisibleWithoutEntryNoise() {
        assertEquals(CardDiagnosticBucket.GROUP, CardDiagnosticRules.bucket("group-summary", "outcome=adapted"))
        val history = CardDiagnosticHistory()
        val root = Any()
        val first = "source=replace outcome=adapted slot=private group=10 start=167 target=167"
        assertTrue(history.changed(root, "group-summary", first))
        assertFalse(history.changed(root, "group-summary", first.replace("source=replace", "source=membership")))
        assertTrue(history.changed(root, "group-summary", "outcome=restored start=231"))
        assertTrue(history.changed(root, "group-summary", first))
        assertTrue(history.changed(root, "group-summary", first.replace("group=10", "group=11")))
    }

    @Test fun groupInputsHaveAnIndependentBudgetAndOnlyInputChangesBreakDeduplication() {
        assertEquals(CardDiagnosticBucket.GROUP, CardDiagnosticRules.bucket("group-input", "outcome=adapted"))
        val history = CardDiagnosticHistory()
        val root = Any()
        val detail = "source=wrap header=182 collapsed=153 additional=29 translation=-92 current=0 amount=1.0"
        assertTrue(history.changed(root, "group-input", detail))
        assertFalse(history.changed(root, "group-input", detail.replace("source=wrap", "source=bound")))
        assertTrue(history.changed(root, "group-input", detail.replace("current=0", "current=-46")))
    }

    @Test fun recoveryIsRetainedAcrossDifferentBucketsAndRootsStayIndependent() {
        val history = CardDiagnosticHistory()
        val root = Any()
        assertTrue(history.changed(root, "decision", "source=wrap outcome=adapted gen=0"))
        assertFalse(history.changed(root, "decision", "source=bound outcome=adapted gen=1"))
        assertTrue(history.changed(root, "decision", "source=bound outcome=skip reason=excluded gen=1"))
        assertTrue(history.changed(root, "decision", "source=bound outcome=adapted gen=2"))
        assertTrue(history.changed(Any(), "decision", "source=bound outcome=adapted gen=2"))
    }

    @Test fun repeatedEntryAndGenerationDoNotChangeDecisionKey() {
        val first = "source=wrap role=PRIVATE_CONTRACTED outcome=adapted secondLine=true gen=0"
        val next = "source=bound role=PRIVATE_CONTRACTED outcome=adapted secondLine=true gen=1"
        assertEquals(CardDiagnosticRules.key("decision", first), CardDiagnosticRules.key("decision", next))
        assertEquals(CardDiagnosticRules.key("geometry", first), CardDiagnosticRules.key("geometry", next))
    }

    @Test fun changedLayoutReasonOrRestorationIsNotSuppressed() {
        val key = "source=wrap role=PUBLIC_CONTRACTED outcome=skip reason=unsupported restored=true gen=0"
        for (changed in listOf(key.replace("PUBLIC", "PRIVATE"), key.replace("unsupported", "classification-unavailable"),
            key.replace("restored=true", "restored=false"), key.replace("outcome=skip", "outcome=host"))) {
            assertNotEquals(CardDiagnosticRules.key("decision", key), CardDiagnosticRules.key("decision", changed))
        }
        assertNotEquals(CardDiagnosticRules.key("geometry", "secondLine=true"),
            CardDiagnosticRules.key("geometry", "secondLine=false"))
    }

    @Test fun lifecycleIdentityAndFailureDetailsArePreserved() {
        assertNotEquals(CardDiagnosticRules.key("rebind", "phase=done gen=1 inflationId=3 accepted=true"),
            CardDiagnosticRules.key("rebind", "phase=done gen=2 inflationId=4 accepted=true"))
        assertNotEquals(CardDiagnosticRules.key("fallback", "source=wrap error=A restored=true"),
            CardDiagnosticRules.key("fallback", "source=bound error=B restored=false"))
    }

    @Test fun skipAndLifecycleHaveDedicatedBudgets() {
        assertEquals(CardDiagnosticBucket.SKIP, CardDiagnosticRules.bucket("decision", "source=wrap outcome=skip reason=x"))
        assertEquals(CardDiagnosticBucket.DECISION, CardDiagnosticRules.bucket("decision", "outcome=adapted reason=skip"))
        for (event in listOf("bound", "rebind", "rebind-unmatched"))
            assertEquals(CardDiagnosticBucket.LIFECYCLE, CardDiagnosticRules.bucket(event, ""))
        assertEquals(CardDiagnosticBucket.FAILURE, CardDiagnosticRules.bucket("fallback", ""))
    }

    @Test fun exhaustedStartupDoesNotBlockLaterLifecycleAndFailureEvidence() {
        val lines = mutableListOf<String>()
        val recorders = CardDiagnosticBucket.entries.associateWith { bucket ->
            DiagnosticRecorder(bucket.limit) { lines.add("${bucket.name} $it") }
        }
        fun record(event: String, detail: String) = recorders.getValue(CardDiagnosticRules.bucket(event, detail)).record(event, detail)
        repeat(500) { record("geometry", "sample=$it") }
        repeat(500) { record("decision", "outcome=skip reason=$it") }
        record("rebind", "phase=done gen=7")
        record("fallback", "error=Example restored=true")
        assertTrue(lines.any { it.startsWith("LIFECYCLE seq=1 event=rebind") })
        assertTrue(lines.any { it.startsWith("FAILURE seq=1 event=fallback") })
        assertEquals(1, lines.count { it.startsWith("DECISION capture-limit=") })
        assertEquals(1, lines.count { it.startsWith("SKIP capture-limit=") })
    }
}
