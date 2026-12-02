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
}
