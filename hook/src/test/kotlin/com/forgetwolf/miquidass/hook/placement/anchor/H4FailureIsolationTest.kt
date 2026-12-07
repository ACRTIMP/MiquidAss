package com.forgetwolf.miquidass.hook.placement.anchor

import com.forgetwolf.miquidass.hook.engine.ScopedInvocation
import org.junit.Assert.*
import org.junit.Test

class H4FailureIsolationTest {
    @Test fun registrationAndItsErrorReporterCannotDiscardPreparedPosition() {
        val scope = H4ConsumerScope<Unit>()
        val policy = H4StateFeedbackPolicy()
        val old = policy.begin(Any(), true).also { policy.complete(it, true) }
        val vm = Any()
        val frame = H4ConsumerScope.Frame(vm, Any(), H4PositionPolicy.Position(413, 413f, 0), false)
        var originalCalls = 0
        val result = ScopedInvocation.run(enter = {
            scope.enter()
            val ticket = H4FailureIsolation.attempt(failed = { throw LinkageError("report failed too") }) {
                policy.beginResolvingOwner(false) { throw NoSuchFieldException("source") }
            }
            assertNull(ticket)
            scope.select(frame)
            frame.position
        }, proceed = {
            originalCalls++
            assertSame(frame, scope.current(vm))
            "host result"
        }, transform = { _, original -> original }, leave = { _, _ -> scope.exit() }, failed = { _, _ -> fail("feedback escaped") })
        assertEquals("host result", result)
        assertEquals(1, originalCalls)
        assertFalse(scope.active)
        assertNull(policy.current())
        assertFalse(policy.reserve(old, true, true))
    }

    @Test fun failedOldOwnerResolutionCannotCancelANewerTicket() {
        val policy = H4StateFeedbackPolicy()
        policy.begin(Any(), true)
        var fresh: H4StateFeedbackPolicy.Ticket? = null
        val result = H4FailureIsolation.attempt {
            policy.beginResolvingOwner(false) {
                fresh = policy.begin(Any(), false)
                throw LinkageError("owner failure after reentry")
            }
        }
        assertNull(result)
        assertSame(fresh, policy.current())
        policy.complete(fresh!!, true)
        assertTrue(policy.reserve(fresh!!, false, true))
    }

    @Test fun optionalReportingFailureLeavesCreatedTicketCompletable() {
        val policy = H4StateFeedbackPolicy()
        val ticket = policy.beginResolvingOwner(true) { Any() }
        H4FailureIsolation.attempt { throw IllegalStateException("framework log") }
        policy.complete(ticket, true)
        assertTrue(policy.reserve(ticket, true, true))
    }

    @Test fun everyFinishStageRunsEvenWhenCleanupCompletionAndReportingFail() {
        val stages = mutableListOf<String>()
        H4FailureIsolation.finish(cleanup = {
            stages += "cleanup"; throw IllegalStateException("cleanup")
        }, complete = {
            stages += "complete"; throw LinkageError("complete")
        }, observe = {
            stages += "observe"
        }, failed = { phase, _ -> stages += "report.$phase"; throw IllegalStateException("error reporter") })
        assertEquals(listOf("cleanup", "report.cleanup", "complete", "report.complete", "observe"), stages)
    }

    @Test fun finishFailuresDoNotReplaceHostExceptionOrRetryHost() {
        val originalError = IllegalArgumentException("host")
        val stages = mutableListOf<String>()
        var calls = 0
        try {
            ScopedInvocation.run(enter = { Unit }, proceed = {
                calls++; throw originalError
            }, transform = { _, original -> original }, leave = { _, completed ->
                assertFalse(completed)
                H4FailureIsolation.finish(
                    { stages += "cleanup"; throw IllegalStateException("cleanup") },
                    { stages += "complete"; throw LinkageError("complete") },
                    { stages += "observe"; throw IllegalStateException("sink") },
                    { _, _ -> throw IllegalStateException("reporter") })
            }, failed = { _, _ -> fail("leave must not escape") })
            fail("host exception must propagate")
        } catch (error: IllegalArgumentException) { assertSame(originalError, error) }
        assertEquals(1, calls)
        assertEquals(listOf("cleanup", "complete", "observe"), stages)
    }

    @Test fun nestedPreparationFailureRestoresOuterPositionAndObservation() {
        val scope = H4ConsumerScope<String>()
        val vm = Any()
        val outer = H4ConsumerScope.Frame(vm, Any(), H4PositionPolicy.Position(413, 413f, 0), false)
        scope.enter(); scope.select(outer); scope.observe("outer observation")
        ScopedInvocation.run<Unit>(enter = {
            scope.enter()
            H4FailureIsolation.attempt<Unit> { throw LinkageError("observation constructor") }
            throw NoSuchMethodException("Pair")
        }, proceed = {
            assertNull(scope.current(vm))
            assertNull(scope.observation)
            Unit
        }, transform = { _, original -> original }, leave = { _, _ -> scope.exit() }, failed = { _, _ -> })
        assertSame(outer, scope.current(vm))
        assertEquals("outer observation", scope.observation)
        scope.exit()
        assertFalse(scope.active)
    }
}
