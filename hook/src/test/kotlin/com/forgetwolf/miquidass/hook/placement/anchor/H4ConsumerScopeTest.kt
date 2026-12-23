package com.forgetwolf.miquidass.hook.placement.anchor

import com.forgetwolf.miquidass.hook.engine.ScopedInvocation
import org.junit.Assert.*
import org.junit.Test

class H4ConsumerScopeTest {
    @Test fun deferredNativeTargetCommitsBothCoordinatesOnceAfterStrategyReturns() {
        val scope = H4ConsumerScope<Unit>(); val vm = Any(); var resolved = 0
        scope.enter()
        scope.prepareNative(vm) { target ->
            resolved++
            H4ConsumerScope.Frame(vm, Any(), H4PositionPolicy.coordinateOnly(769, target)!!, true)
        }
        assertNull(scope.current(vm))
        scope.enter()
        assertNull(scope.commitInternal(vm, 995f))
        scope.exit()
        assertNull(scope.commitInternal(Any(), 995f))
        val frame = scope.commitInternal(vm, 995f)!!
        assertEquals(-226, frame.position.desiredOwn)
        assertSame(frame, scope.current(vm))
        assertNull(scope.commitInternal(vm, 769f))
        assertSame(frame, scope.current(vm))
        assertEquals(1, resolved)
        scope.exit(); assertFalse(scope.active)
    }

    @Test fun invalidOrThrowingDeferredStrategyCannotLeakOriginOrRetry() {
        val scope = H4ConsumerScope<Unit>(); val vm = Any(); var calls = 0
        scope.enter()
        scope.prepareNative(vm) { calls++; error("failed owner recheck") }
        try { scope.commitInternal(vm, 995f); fail() } catch (_: IllegalStateException) { }
        assertNull(scope.current(vm)); assertNull(scope.commitInternal(vm, 995f))
        assertEquals(1, calls)
        scope.prepareNative(vm) { calls++; error("must not resolve invalid target") }
        assertNull(scope.commitInternal(vm, Float.MAX_VALUE))
        assertEquals(1, calls)
        scope.exit()
        scope.enter(); assertNull(scope.commitInternal(vm, 995f)); scope.exit()
    }
    @Test fun anotherThreadCannotBorrowTheCurrentConsumer() {
        val scope = H4ConsumerScope<Unit>(); val vm = Any()
        scope.enter()
        scope.select(H4ConsumerScope.Frame(vm, Any(), H4PositionPolicy.Position(300, 300f, 0), false))
        var otherActive = true
        Thread { otherActive = scope.active }.also { it.start(); it.join() }
        assertFalse(otherActive)
        scope.exit()
    }
    @Test fun rejectedNestedCallbackDoesNotBorrowOuterOrigin() {
        val scope = H4ConsumerScope<Unit>()
        val vm = Any()
        val frame = H4ConsumerScope.Frame(vm, Any(), H4PositionPolicy.Position(300, 300f, 0), false)
        scope.enter(); scope.select(frame)
        assertSame(frame, scope.current(vm))
        assertNull(scope.current(Any()))
        scope.enter()
        assertTrue(scope.active)
        assertNull(scope.current(vm))
        scope.exit()
        assertSame(frame, scope.current(vm))
        scope.exit()
        assertFalse(scope.active)
    }

    @Test fun failedArgumentConstructionCannotLeaveAnAdaptedOriginBehind() {
        val scope = H4ConsumerScope<Unit>()
        val vm = Any()
        var calls = 0
        ScopedInvocation.run<Unit>(enter = {
            scope.enter()
            error("host Pair construction failed before scope.select")
        }, proceed = {
            calls++
            assertTrue(scope.active)
            assertNull(scope.current(vm))
            null
        }, transform = { _, result -> result }, leave = { _, _ -> scope.exit() }, failed = { _, _ -> })
        assertEquals(1, calls)
        assertFalse(scope.active)
    }

    @Test fun hostExceptionStillCleansTheScopeWithoutRetryingTheHost() {
        val scope = H4ConsumerScope<Unit>()
        var calls = 0
        try {
            ScopedInvocation.run(enter = { scope.enter() }, proceed = {
                calls++
                throw IllegalStateException("host")
            }, transform = { _, result -> result }, leave = { _, _ -> scope.exit() }, failed = { _, _ -> })
            fail("host exception should propagate")
        } catch (_: IllegalStateException) { }
        assertEquals(1, calls)
        assertFalse(scope.active)
    }

    @Test fun invalidInternalTargetRejectsItsOriginAsWell() {
        val scope = H4ConsumerScope<Unit>(); val vm = Any()
        scope.enter()
        scope.select(H4ConsumerScope.Frame(vm, Any(), H4PositionPolicy.Position(300, 300f, 0), true))
        scope.reject()
        assertNull(scope.current(vm))
        assertTrue(scope.active)
        scope.exit()
    }
    @Test fun internalPreparationDoesNotPublishOriginUntilValidStrategyCommit() {
        val scope = H4ConsumerScope<Unit>(); val vm = Any()
        val frame = H4ConsumerScope.Frame(vm, Any(), H4PositionPolicy.Position(769, 769f, 0), true)
        scope.enter(); scope.prepare(frame) { true }
        assertNull(scope.current(vm))
        assertNull(scope.commitInternal(Any(), 1859f))
        assertNull(scope.current(vm))
        assertSame(frame, scope.commitInternal(vm, 1859f))
        assertSame(frame, scope.current(vm))
        assertNull(scope.commitInternal(vm, 1800f))
        assertSame(frame, scope.current(vm))
        scope.exit(); assertFalse(scope.active)
    }

    @Test fun invalidStrategyCannotReachOwnershipValidationOrPublishCoordinates() {
        for (native in listOf(null, Float.NaN, Float.POSITIVE_INFINITY, Float.MAX_VALUE)) {
            val scope = H4ConsumerScope<Unit>(); val vm = Any(); var reads = 0
            scope.enter()
            scope.prepare(H4ConsumerScope.Frame(vm, Any(), H4PositionPolicy.Position(300, 300f, 0), true)) {
                reads++; true
            }
            assertNull(scope.commitInternal(vm, native))
            assertEquals(0, reads)
            assertNull(scope.current(vm))
            scope.exit()
        }
    }

    @Test fun validStrategyCannotPublishCoordinatesAfterOwnerChanges() {
        val scope = H4ConsumerScope<Unit>(); val vm = Any(); var reads = 0
        scope.enter()
        scope.prepare(H4ConsumerScope.Frame(vm, Any(), H4PositionPolicy.Position(300, 300f, 0), true)) {
            reads++; false
        }
        assertNull(scope.commitInternal(vm, 500f))
        assertEquals(1, reads)
        assertNull(scope.current(vm))
        scope.exit()
    }

    @Test fun nestedCallbackAndFailedRecheckCannotBorrowOrLeakPendingGeometry() {
        val scope = H4ConsumerScope<Unit>(); val vm = Any()
        val frame = H4ConsumerScope.Frame(vm, Any(), H4PositionPolicy.Position(300, 300f, 0), true)
        scope.enter(); scope.prepare(frame) { true }
        scope.enter(); assertNull(scope.commitInternal(vm, 500f)); scope.exit()
        assertSame(frame, scope.commitInternal(vm, 500f))
        scope.exit()
        scope.enter(); scope.prepare(frame) { error("reentrant owner read") }
        try { scope.commitInternal(vm, 500f); fail("recheck exception") } catch (_: IllegalStateException) { }
        assertNull(scope.current(vm)); assertNull(scope.commitInternal(vm, 500f))
        scope.exit()
    }

}
