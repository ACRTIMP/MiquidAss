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
}
