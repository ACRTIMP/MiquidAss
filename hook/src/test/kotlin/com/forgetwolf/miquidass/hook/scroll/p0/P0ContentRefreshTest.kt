package com.forgetwolf.miquidass.hook.scroll.p0

import org.junit.Assert.*
import org.junit.Test

class P0ContentRefreshTest {
    @Test fun noWorkWithoutRequestOrInAnIneligiblePhase() {
        val r = P0ContentRefresh()
        assertEquals(0, r.onHostEvent(true) { error("unexpected update") })
        r.request()
        assertEquals(0, r.onHostEvent(false) { error("AOD must keep host behavior") })
        assertTrue(r.requested)
    }
    @Test fun currentHostUpdateCanSatisfyRequestWithoutExtraPass() {
        val r = P0ContentRefresh(); r.request(); r.observeReady()
        assertEquals(0, r.onHostEvent(true) { error("already current") })
    }
    @Test fun restoreThenFreshContentCompletesInOneHostEvent() {
        val r = P0ContentRefresh(); r.request()
        var calls = 0
        assertEquals(2, r.onHostEvent(true) {
            if (++calls == 1) P0ContentRefresh.Result.RETRY else P0ContentRefresh.Result.READY
        })
        assertEquals(2, calls); assertFalse(r.requested)
    }
    @Test fun healthyBudgetNeedsJustOneUpdate() {
        val r = P0ContentRefresh(); r.request()
        assertEquals(1, r.onHostEvent(true) { P0ContentRefresh.Result.READY })
        assertFalse(r.requested)
    }
    @Test fun repeatedBootstrapIsBoundedAndNeedsAnotherRealEvent() {
        val r = P0ContentRefresh(); r.request()
        assertEquals(2, r.onHostEvent(true) { P0ContentRefresh.Result.RETRY })
        assertTrue(r.requested)
        assertEquals(0, r.onHostEvent(true) { error("window frames cannot busy-retry") })
        r.onNativeContentUpdate()
        assertEquals(1, r.onHostEvent(true) { P0ContentRefresh.Result.BLOCKED })
        assertTrue(r.requested)
    }
    @Test fun failedSecondPassDoesNotClaimContentIsReady() {
        val r = P0ContentRefresh(); r.request(); var calls = 0
        assertEquals(2, r.onHostEvent(true) {
            if (++calls == 1) P0ContentRefresh.Result.RETRY else P0ContentRefresh.Result.BLOCKED
        })
        assertTrue(r.requested)
    }
    @Test fun recursiveWindowCallbacksCannotTriggerAnotherRefresh() {
        val r = P0ContentRefresh(); r.request()
        assertEquals(1, r.onHostEvent(true) {
            r.request()
            assertEquals(0, r.onHostEvent(true) { error("recursive content refresh") })
            r.observeReady()
            P0ContentRefresh.Result.READY
        })
        assertFalse(r.requested)
    }
    @Test fun hostThrowRetainsRequestAndReleasesRunningGuard() {
        val r = P0ContentRefresh(); r.request()
        try { r.onHostEvent(true) { throw IllegalStateException("host") }; fail() }
        catch (_: IllegalStateException) { }
        assertTrue(r.requested)
        assertEquals(0, r.onHostEvent(true) { error("do not repeat a throwing update on every frame") })
        r.onNativeContentUpdate()
        assertEquals(1, r.onHostEvent(true) { P0ContentRefresh.Result.READY })
    }
    @Test fun repeatedRequestsAndNestedUpdatesCannotRearmABlockedAttempt() {
        val r = P0ContentRefresh(); r.request()
        assertEquals(1, r.onHostEvent(true) {
            r.onNativeContentUpdate()
            P0ContentRefresh.Result.BLOCKED
        })
        r.request()
        assertEquals(0, r.onHostEvent(true) { error("same failed inputs") })
        r.onNativeContentUpdate()
        assertEquals(1, r.onHostEvent(true) { P0ContentRefresh.Result.READY })
    }
}
