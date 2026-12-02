package com.forgetwolf.miquidass.hook.scroll.p0

import org.junit.Assert.*
import org.junit.Test

class P0ContentRecoveryTest {
    @Test fun noAppliedHeightNeedsNoFakeRestore() {
        val r = P0ContentRecovery(); r.invalidate("exit")
        assertFalse(r.pending); assertFalse(r.observeHostRestore(true))
    }
    @Test fun failureAfterFWaitsForObservedHostRecovery() {
        val r = P0ContentRecovery(); r.applied(); r.invalidate("A_failed")
        assertTrue(r.dirty); assertTrue(r.pending); assertEquals("A_failed", r.cause)
        assertFalse(r.observeHostRestore(false)); assertTrue(r.pending)
        assertTrue(r.observeHostRestore(true)); assertFalse(r.dirty); assertFalse(r.pending)
    }
    @Test fun aNewOwnerInheritsOnlyTheNeedToRestoreNotNumericBudgets() {
        val old = P0ContentRecovery(); old.applied()
        val fresh = P0ContentRecovery(); fresh.inherit(old)
        assertTrue(fresh.pending); assertEquals("owner_changed", fresh.cause)
        assertTrue(old.dirty); assertFalse(old.pending)
    }
    @Test fun healthyFDoesNotEnterRecoveryAndVerifiedRecoveryCanBeFollowedByNewF() {
        val r = P0ContentRecovery(); r.applied()
        assertFalse(r.pending); assertFalse(r.observeHostRestore(true))
        r.invalidate("snapshot_changed"); assertTrue(r.observeHostRestore(true))
        r.applied(); assertTrue(r.dirty); assertFalse(r.pending)
    }
}
