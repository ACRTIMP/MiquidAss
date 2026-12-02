package com.forgetwolf.miquidass.hook.scroll.p0

import com.forgetwolf.miquidass.hook.diagnostics.P0Fingerprint
import org.junit.Assert.*
import org.junit.Test

class P0FingerprintTest {
    @Test fun changingCallIdsAndTimingsDoNotDefeatEventDeduplication() {
        assertEquals(P0Fingerprint.event("p0.exit", "gateEnabled=true lastASsaCallId=12 guardNanos=100"),
            P0Fingerprint.event("p0.exit", "gateEnabled=true lastASsaCallId=13 guardNanos=250"))
        assertNotEquals(P0Fingerprint.event("p0.a", "changedTotal=0"), P0Fingerprint.event("p0.a", "changedTotal=1"))
        assertEquals(P0Fingerprint.event("p0.a", "frameworkCacheHits=1 frameworkResolveAttempts=2"),
            P0Fingerprint.event("p0.a", "frameworkCacheHits=200 frameworkResolveAttempts=2"))
    }
    @Test fun inactiveCounterNoiseAndWindowAnimationDoNotFillTheCapture() {
        assertEquals(P0Fingerprint.event("p0.a", "eligible=false finalCollectionSize=0 getValueCallsSeen=3 receiverMatchedCount=0"),
            P0Fingerprint.event("p0.a", "eligible=false finalCollectionSize=0 getValueCallsSeen=20 receiverMatchedCount=1"))
        assertNotEquals(P0Fingerprint.event("p0.a", "eligible=true getValueCallsSeen=3"),
            P0Fingerprint.event("p0.a", "eligible=true getValueCallsSeen=20"))
        assertEquals(P0Fingerprint.event("p0.exit", "finalContent=100 finalStackEnd=50.0"),
            P0Fingerprint.event("p0.exit", "finalContent=100 finalStackEnd=98.2"))
    }
    @Test fun yOnlyAnimationDoesNotBecomeStructuralSummaryChanges() {
        val before = "visibility=0 hidden=false inShelf=false y=100.0 height=182 isLastNotif=true layoutIndex=2"
        val after = before.replace("y=100.0", "y=230.75")
        assertEquals(P0Fingerprint.structuralRow(before), P0Fingerprint.structuralRow(after))
        assertNotEquals(before, after) // The actual Y sample is still available for output.
    }
    @Test fun heightVisibilityAndLastChangesRemainObservable() {
        val baseline = "visibility=0 hidden=false inShelf=false y=1.0 height=182 isLastNotif=true layoutIndex=2"
        listOf("height=182" to "height=300", "hidden=false" to "hidden=true",
            "isLastNotif=true" to "isLastNotif=false", "layoutIndex=2" to "layoutIndex=3").forEach { (old, new) ->
            assertNotEquals(P0Fingerprint.structuralRow(baseline), P0Fingerprint.structuralRow(baseline.replace(old, new)))
        }
    }
    @Test fun runtimeHostLineIsRawEvidenceNotADecompiledReadSiteLabel() {
        val trace = arrayOf(StackTraceElement(P0ReadPolicy.SSA, "resetViewStates", "R8", 21))
        assertEquals(21, P0ReadPolicy.directSsaFrame(trace)?.lineNumber)
    }
    @Test fun stageTwoTimingAndRecoveryAssociationDoNotFloodStableEvents() {
        assertEquals(P0Fingerprint.event("p0.compute.f", "extraTraversalMs=1.2 fHeight=20 recoveryRound=5 recoveryUpdateCallId=7"),
            P0Fingerprint.event("p0.compute.f", "extraTraversalMs=2.3 fHeight=20 recoveryRound=6 recoveryUpdateCallId=8"))
        assertNotEquals(P0Fingerprint.event("p0.compute.f", "fHeight=20"), P0Fingerprint.event("p0.compute.f", "fHeight=21"))
    }
    @Test fun movingBoundsAloneDoNotHideStructuralVisibilityChanges() {
        assertEquals(P0Fingerprint.event("p0.row", "visibility=0 screenBounds=0,0,10,10 globalRect=0,0,10,10"),
            P0Fingerprint.event("p0.row", "visibility=0 screenBounds=0,1,10,11 globalRect=0,1,10,11"))
        assertNotEquals(P0Fingerprint.event("p0.row", "visibility=0"), P0Fingerprint.event("p0.row", "visibility=4"))
    }
}
