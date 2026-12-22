package com.forgetwolf.miquidass.hook.placement.port

import com.forgetwolf.miquidass.hook.engine.ScopedInvocation
import org.junit.Assert.*
import org.junit.Test

class NormalWakeExchangeTest {
    @Test fun syncConsumesRestorePermissionBeforeCompletionReentry() {
        val x = NormalWakeExchange()
        assertTrue(x.suppress())
        assertTrue(x.synchronize())
        assertFalse(x.restore(true, true))
        assertTrue(x.synchronized())
        assertFalse(x.synchronize())
        assertFalse(x.restore(true, true))
        x.abandon()
        assertEquals(NormalWakeExchange.Phase.SYNCED, x.phase)
    }

    @Test fun aMissedNativeUpdateRestoresOnceOnlyOnNormalOwnedExit() {
        val x = NormalWakeExchange()
        assertTrue(x.suppress())
        assertTrue(x.restore(true, true))
        assertFalse(x.restore(true, true))
        assertFalse(x.synchronize())
        assertTrue(x.restored())
        assertEquals(NormalWakeExchange.Phase.RESTORED, x.phase)
    }

    @Test fun hostThrowOrOwnershipLossNeverRestartsAnObsoleteTransition() {
        for ((normal, owned) in listOf(false to true, true to false, false to false)) {
            val x = NormalWakeExchange()
            x.suppress()
            assertFalse(x.restore(normal, owned))
            assertFalse(x.restore(true, true))
            assertFalse(x.synchronize())
            assertEquals(NormalWakeExchange.Phase.ABANDONED, x.phase)
        }
    }

    @Test fun partialSyncAndPartialRestoreCannotFallBackOrCompleteAgain() {
        for (sync in listOf(true, false)) {
            val x = NormalWakeExchange()
            x.suppress()
            if (sync) x.synchronize() else x.restore(true, true)
            x.fail()
            x.abandon() // A reentrant unrelated transform cannot erase terminal failure.
            assertFalse(x.synchronize())
            assertFalse(x.synchronized())
            assertFalse(x.restore(true, true))
            assertFalse(x.restored())
            assertEquals(NormalWakeExchange.Phase.FAILED, x.phase)
        }
    }

    @Test fun scopedNativeThrowIsPropagatedAndNeverRecoveredAsAMissedUpdate() {
        val x = NormalWakeExchange()
        x.suppress()
        val expected = IllegalStateException("native layout partially wrote")
        var calls = 0
        try {
            ScopedInvocation.run({ check(x.synchronize()); x },
                { calls++; throw expected }, { _, original -> original },
                { t, completed -> if (!completed) t!!.fail() },
                { _, error -> throw AssertionError(error) })
            fail("Host exception must propagate")
        } catch (actual: IllegalStateException) { assertSame(expected, actual) }
        assertEquals(1, calls)
        assertFalse(x.restore(false, true))
        assertFalse(x.restore(true, true))
    }

    @Test fun completionFailureDoesNotRepeatNativeLayoutOrRestoreTheOldAnimation() {
        val x = NormalWakeExchange()
        x.suppress()
        var layoutCalls = 0
        var completionCalls = 0
        ScopedInvocation.run({ check(x.synchronize()); x }, { layoutCalls++; null },
            { _, original -> original }, { t, completed ->
                check(completed && t!!.synchronized())
                try { completionCalls++; throw IllegalStateException("colour update") }
                catch (_: IllegalStateException) { t!!.fail() }
            }, { _, error -> throw AssertionError(error) })
        assertEquals(1, layoutCalls)
        assertEquals(1, completionCalls)
        assertFalse(x.restore(true, true))
        assertFalse(x.synchronize())
    }

    @Test fun unqualifiedAndSupersededDisplaysDoNotAcquireRecoveryPermission() {
        val untouched = NormalWakeExchange()
        assertFalse(untouched.restore(true, true))
        assertFalse(untouched.synchronize())
        val replaced = NormalWakeExchange()
        replaced.suppress()
        replaced.abandon()
        assertFalse(replaced.restore(true, true))
        assertFalse(replaced.synchronize())
    }

    @Test fun nullScopesMaskNestedCallsAndUnwindAfterExceptions() {
        val scope = NormalWakeScope<Any>()
        val outer = Any()
        scope.enter()
        scope.select(outer)
        try {
            scope.enter() // Failed reflection/nested unowned producer.
            assertNull(scope.current)
            throw IllegalStateException("host")
        } catch (_: IllegalStateException) {
            assertNull(scope.leave())
        }
        assertSame(outer, scope.current)
        assertSame(outer, scope.leave())
        assertFalse(scope.active)
        scope.enter()
        assertNull(scope.current) // The next display cannot inherit the preceding frame.
        scope.clear()
        assertFalse(scope.active)
    }
}
