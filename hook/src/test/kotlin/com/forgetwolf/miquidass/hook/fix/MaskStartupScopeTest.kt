package com.forgetwolf.miquidass.hook.fix

import org.junit.Assert.*
import org.junit.Test

class MaskStartupScopeTest {
    @Test fun onlySelectedMonitorCanConsumeOnce() {
        val scope = MaskStartupScope(); val monitor = Any()
        assertFalse(scope.consume(monitor))
        scope.enter(); scope.select(monitor)
        assertFalse(scope.consume(Any()))
        assertTrue(scope.consume(monitor))
        assertFalse(scope.consume(monitor))
        scope.leave(); assertFalse(scope.consume(monitor))
    }

    @Test fun resumedOrFailedNestedEntryMasksOuterPermission() {
        val scope = MaskStartupScope(); val monitor = Any()
        scope.enter(); scope.select(monitor)
        scope.enter()
        assertFalse(scope.consume(monitor))
        scope.leave(); assertTrue(scope.consume(monitor))
        scope.leave()
    }

    @Test fun nestedOwnersDoNotStealEachOthersSample() {
        val scope = MaskStartupScope(); val first = Any(); val second = Any()
        scope.enter(); scope.select(first)
        scope.enter(); scope.select(second)
        assertFalse(scope.consume(first)); assertTrue(scope.consume(second))
        scope.leave(); assertTrue(scope.consume(first)); scope.leave()
    }

    @Test fun scopeDoesNotCrossThreadsOrOutliveClear() {
        val scope = MaskStartupScope(); val monitor = Any()
        scope.enter(); scope.select(monitor)
        var otherThreadConsumed = true
        val thread = Thread { otherThreadConsumed = scope.consume(monitor) }
        thread.start(); thread.join()
        assertFalse(otherThreadConsumed)
        scope.clear(); assertFalse(scope.consume(monitor)); scope.leave()
    }
}
