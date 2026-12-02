package com.forgetwolf.miquidass.hook.scroll.p0

import org.junit.Assert.*
import org.junit.Test

class P0ReadPolicyTest {
    private fun frame(type: String, method: String) = StackTraceElement(type, method, "host", 1)
    @Test fun directReadIsAllowedButSynchronousSubscriberIsNot() {
        val direct = arrayOf(frame("kotlinx.coroutines.flow.StateFlowImpl", "getValue"), frame(P0ReadPolicy.SSA, "resetViewStates"))
        assertTrue(P0ReadPolicy.directSsaRead(direct))
        assertFalse(P0ReadPolicy.directSsaRead(arrayOf(
            frame("com.miui.systemui.notification.data.repository.NotificationNumRepositoryImpl", "emit"), *direct)))
        assertFalse(P0ReadPolicy.directSsaRead(arrayOf(frame("another.module.Callback", "read"), *direct)))
    }
    @Test fun missingOrDifferentHostCallerDoesNotBorrowOuterSsaScope() {
        assertFalse(P0ReadPolicy.directSsaRead(emptyArray()))
        assertFalse(P0ReadPolicy.directSsaRead(arrayOf(frame(P0ReadPolicy.SSA, "updateViewWithShelf"), frame(P0ReadPolicy.SSA, "resetViewStates"))))
    }
    @Test fun equalSizeOldOrReorderedCollectionsAreRejected() {
        val a = Any(); val b = Any()
        assertEquals(2, P0ReadPolicy.indexBound(listOf(a, b), listOf(a, b)))
        assertEquals(0, P0ReadPolicy.indexBound(emptyList(), emptyList()))
        assertNull(P0ReadPolicy.indexBound(listOf(b, a), listOf(a, b)))
        assertNull(P0ReadPolicy.indexBound(listOf(Any(), Any()), listOf(a, b)))
        assertNull(P0ReadPolicy.indexBound(listOf(a), listOf(a, b)))
    }
    @Test fun failureRemainsDisabledAfterObservedRecovery() {
        val gate = P0Gate()
        assertTrue(gate.enabled)
        gate.fail("no_hit")
        gate.fail("other")
        assertEquals("no_hit", gate.reason)
        assertTrue(gate.recoveryPending)
        gate.recovered()
        assertFalse(gate.recoveryPending)
        assertFalse(gate.enabled)
    }
    @Test fun emptyStartupPassesCannotEndTheExperiment() {
        val misses = P0MissTracker()
        repeat(20) { assertFalse(misses.observe(true, true, 0, true)) }
        assertEquals(0, misses.count)
        assertFalse(misses.observe(true, false, 0, true))
        assertEquals(1, misses.count)
    }
    @Test fun onlyThreeConsecutiveEligibleNonemptyMissesReachTheLimit() {
        val misses = P0MissTracker()
        assertFalse(misses.observe(true, false, 0, true))
        assertFalse(misses.observe(true, false, 0, true))
        assertTrue(misses.observe(true, false, 0, true))
        assertEquals(3, misses.count)
    }
    @Test fun SuccessIneligibleEmptyAndUnreadyPassesBreakMissStreak() {
        val misses = P0MissTracker()
        listOf(
            { misses.observe(true, false, 2, true) },
            { misses.observe(false, false, 0, true) },
            { misses.observe(true, true, 0, true) },
            { misses.observe(true, false, 0, false) },
        ).forEach { reset ->
            misses.observe(true, false, 0, true)
            misses.observe(true, false, 0, true)
            assertFalse(reset())
            assertEquals(0, misses.count)
            assertFalse(misses.observe(true, false, 0, true))
            // Start the next case independently.
            misses.observe(false, false, 0, true)
        }
    }
    @Test fun rejectedCallerIsAvailableWithoutRelaxingTheAllowlist() {
        val trace = arrayOf(StackTraceElement("unknown.bridge.Hook", "invoke", "Bridge", 7),
            StackTraceElement(P0ReadPolicy.SSA, "resetViewStates", "R8", 21))
        assertEquals("unknown.bridge.Hook", P0ReadPolicy.firstCallerFrame(trace)?.className)
        assertNull(P0ReadPolicy.directSsaFrame(trace))
    }
    @Test fun verifiedObfuscatedChainFrameDoesNotHideTheDirectSsaCaller() {
        val trace = arrayOf(frame("kotlinx.coroutines.flow.StateFlowImpl", "getValue"),
            frame("j2", "b"), frame(P0ReadPolicy.SSA, "resetViewStates"))
        assertEquals("j2", P0ReadPolicy.firstCallerFrame(trace)?.className)
        assertEquals(P0ReadPolicy.SSA, P0ReadPolicy.firstHostFrame(trace)?.className)
        assertTrue(P0ReadPolicy.directSsaRead(trace, setOf("j2")))
        assertFalse(P0ReadPolicy.directSsaRead(trace)) // No hardcoded j2 exemption.
    }
    @Test fun frameworkBridgeCannotConcealANestedHostSubscriber() {
        val trace = arrayOf(frame("j2", "b"),
            frame("com.miui.systemui.notification.data.repository.NotificationNumRepositoryImpl", "emit"),
            frame(P0ReadPolicy.SSA, "resetViewStates"))
        assertFalse(P0ReadPolicy.directSsaRead(trace, setOf("j2")))
        assertEquals("com.miui.systemui.notification.data.repository.NotificationNumRepositoryImpl",
            P0ReadPolicy.firstHostFrame(trace)?.className)
    }
    @Test fun bridgeWithoutHostAndUnknownNonhostCallbacksRemainRejected() {
        assertFalse(P0ReadPolicy.directSsaRead(arrayOf(frame("j2", "b")), setOf("j2")))
        assertFalse(P0ReadPolicy.directSsaRead(arrayOf(frame("j2", "b"), frame("another.module.Callback", "read"),
            frame(P0ReadPolicy.SSA, "resetViewStates")), setOf("j2")))
        assertFalse(P0ReadPolicy.directSsaRead(arrayOf(frame("j2", "b"), frame("com.miui.other.Reader", "read"),
            frame(P0ReadPolicy.SSA, "resetViewStates")), setOf("j2")))
    }
    private open class ChainBase
    private class ChainChild : ChainBase()
    @Test fun runtimeHierarchyIncludesActualChainBasesWithoutObjectOrGuessedNames() {
        val classes = P0ReadPolicy.chainHierarchy(ChainChild::class.java)
        assertTrue(classes.contains(ChainChild::class.java.name))
        assertTrue(classes.contains(ChainBase::class.java.name))
        assertFalse(classes.contains("java.lang.Object"))
        assertFalse(classes.contains("j2"))
    }
    private fun marker(method: String = "getValue", line: Int = -4) =
        StackTraceElement("unresolved.runtime.Getter", method, "Dobby", line)
    private val chainFrame get() = frame("verified.Chain", "b")
    private val ssaFrame get() = frame(P0ReadPolicy.SSA, "resetViewStates")
    private fun decide(vararg frames: StackTraceElement) =
        P0ReadPolicy.callerDecision(arrayOf(*frames), setOf("verified.Chain"), null)

    @Test fun adjacentGetterTrampolineAfterVerifiedChainIsAcceptedWithEvidence() {
        val trace = arrayOf(chainFrame, marker(), ssaFrame)
        val decision = decide(*trace)
        assertTrue(decision.direct)
        assertEquals("none", decision.reason)
        assertTrue(decision.getterTrampolineSkipped)
        assertSame(trace[1], decision.getterTrampolineFrame)
        assertEquals("unresolved.runtime.Getter.getValue:-4:Dobby", P0ReadPolicy.frameSummary(decision.getterTrampolineFrame))
        assertTrue(P0ReadPolicy.callerTrace(trace).contains("0:verified.Chain.b:1:host|1:unresolved.runtime.Getter.getValue:-4:Dobby|2:"))
    }
    @Test fun leadingMarkerIsNoLongerAllowedEvenWithALaterVerifiedChain() {
        assertEquals("runtime_without_verified_framework", decide(marker(), chainFrame, ssaFrame).reason)
        assertEquals("runtime_without_verified_framework", decide(marker(), ssaFrame).reason)
    }
    @Test fun knownPrefixesAloneCannotProveFrameworkOwnership() {
        val wrappers = arrayOf(frame("java.lang.Thread", "getStackTrace"),
            frame("com.forgetwolf.miquidass.hook.scroll.p0.P0StageOneHook", "invoke"),
            frame("kotlinx.coroutines.flow.StateFlowImpl", "getValue"))
        assertEquals("runtime_without_verified_framework", decide(*wrappers, marker(), ssaFrame).reason)
        assertTrue(decide(*wrappers, chainFrame, marker(), ssaFrame).direct)
    }
    @Test fun unknownSourceNativeAndOtherNegativeLinesAreNotBlanketExemptions() {
        listOf(-1, -2, -3, -5, 0, 1).forEach { line ->
            assertFalse("line=$line", decide(chainFrame, marker(line = line), ssaFrame).direct)
        }
        assertFalse(decide(chainFrame, marker(method = "callback"), ssaFrame).direct)
    }
    @Test fun trampolineRequiresDobbyMarkerAsOneOfSeveralConditions() {
        listOf(null, "Unknown", "Dobby.java", "dobby").forEach { file ->
            val decision = decide(chainFrame, StackTraceElement("unknown.Getter", "getValue", file, -4), ssaFrame)
            assertFalse(decision.direct)
            assertFalse(decision.getterTrampolineSkipped)
            assertEquals("runtime_frame_marker_mismatch", decision.reason)
        }
        assertFalse(decide(marker(), ssaFrame).direct) // Dobby alone is insufficient.
    }
    @Test fun adjacencyIsPhysicalEvenForOtherwiseTransparentWrappers() {
        listOf(frame("unknown.Java", "read"), frame("kotlin.Wrapper", "invoke"), chainFrame).forEach { gap ->
            assertEquals("runtime_frame_not_adjacent_to_host", decide(chainFrame, marker(), gap, ssaFrame).reason)
        }
    }
    @Test fun multipleMarkersRejectBeforeAcceptingTheAdjacentOne() {
        val decision = decide(chainFrame, marker(), marker(), ssaFrame)
        assertFalse(decision.direct)
        assertFalse(decision.getterTrampolineSkipped)
        assertEquals("multiple_getter_trampolines", decision.reason)
    }
    @Test fun unknownOrNestedCallbacksAndMissingHostsStayRejected() {
        assertFalse(decide(chainFrame, frame("other.module.Callback", "read"), marker(), ssaFrame).direct)
        assertEquals("nested_host_caller", decide(chainFrame, marker(), frame("com.miui.Repository", "emit"), ssaFrame).reason)
        assertEquals("nested_host_caller", decide(chainFrame, marker(), frame(P0ReadPolicy.SSA, "updateViewWithShelf"), ssaFrame).reason)
        assertEquals("missing_host_frame", decide(chainFrame, marker()).reason)
    }
    @Test fun traceIsBoundedStopsAtFirstHostAndSanitizesTokens() {
        val trace = arrayOf(frame("other.bad name", "call with spaces"), chainFrame, ssaFrame, frame("after.Host", "unused"))
        val bounded = P0ReadPolicy.callerTrace(trace, 2)
        assertTrue(bounded.contains("callerTraceTruncated=true"))
        assertTrue(bounded.contains("callerTraceFrames=3"))
        assertTrue(bounded.contains("other.bad_name.call_with_spaces"))
        assertFalse(P0ReadPolicy.callerTrace(trace).contains("after.Host"))
        assertTrue(P0ReadPolicy.callerTrace(emptyArray()).contains("callerTraceHostPresent=false"))
    }
    @Test fun traceCharacterBudgetKeepsLogcatSummaryIntact() {
        val long = Array(24) { StackTraceElement("x".repeat(200), "m".repeat(200), "f".repeat(200), -4) }
        val diagnostic = P0ReadPolicy.callerTrace(long)
        assertTrue(diagnostic.length < 2700)
        assertTrue(diagnostic.contains("callerTraceTruncated=true"))
        assertTrue(diagnostic.contains("callerTraceHostPresent=false"))
    }
}
