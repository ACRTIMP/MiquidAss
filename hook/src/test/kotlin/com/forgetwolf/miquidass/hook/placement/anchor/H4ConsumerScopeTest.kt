package com.forgetwolf.miquidass.hook.placement.anchor

import com.forgetwolf.miquidass.hook.engine.ScopedInvocation
import org.junit.Assert.*
import org.junit.Test

class H4ConsumerScopeTest {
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
}
