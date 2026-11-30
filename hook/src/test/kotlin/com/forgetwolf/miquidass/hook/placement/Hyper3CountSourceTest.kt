package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.hook.placement.port.Hyper3CountSource
import org.junit.Assert.*
import org.junit.Test

class Hyper3CountSourceTest {
    interface Transform { fun invoke(raw: Any, native: Any, showing: Any, continuation: Any): Any }

    @Test fun ownersAndModesStayIndependentWhileCapacityCanChange() {
        var activeA = true
        var calls = 0
        val native = object : Transform {
            override fun invoke(raw: Any, native: Any, showing: Any, continuation: Any): Any {
                calls++
                return if (showing == true) native else raw
            }
        }
        val a = Hyper3CountSource(Transform::class.java, { activeA }, { throw it }).transform(native) as Transform
        val b = Hyper3CountSource(Transform::class.java, { false }, { throw it }).transform(native) as Transform
        assertEquals(5, a.invoke(5, 3, true, Any()))
        assertEquals(2, a.invoke(2, 3, true, Any()))
        assertEquals(3, b.invoke(5, 3, true, Any()))
        activeA = false
        assertEquals(3, a.invoke(5, 3, true, Any()))
        assertEquals(5, a.invoke(5, 3, false, Any()))
        assertEquals(3, calls)
    }

    @Test fun nativeSuspensionAndContinuationAreForwardedUnchanged() {
        val continuation = Any()
        val suspended = Any()
        val transform = Hyper3CountSource(Transform::class.java, { false }, { throw it })
            .transform(object : Transform {
                override fun invoke(raw: Any, native: Any, showing: Any, continuationArg: Any): Any {
                    assertSame(continuation, continuationArg)
                    return suspended
                }
            }) as Transform
        assertSame(suspended, transform.invoke(5, 3, true, continuation))
    }

    @Test fun nativeExceptionIsUnwrappedAndNeverReplayed() {
        var calls = 0
        val failure = IllegalStateException("native failure")
        val transform = Hyper3CountSource(Transform::class.java, { false }, { throw it })
            .transform(object : Transform {
                override fun invoke(raw: Any, native: Any, showing: Any, continuation: Any): Any {
                    calls++
                    throw failure
                }
            }) as Transform
        try { transform.invoke(5, 3, true, Any()); fail("Expected native failure") }
        catch (error: IllegalStateException) { assertSame(failure, error) }
        assertEquals(1, calls)
    }

    @Test fun eligibilityFailureFallsBackAndDisablesOnlyThisAdapter() {
        var probes = 0
        var reports = 0
        var nativeCalls = 0
        val transform = Hyper3CountSource(Transform::class.java,
            { probes++; error("owner unavailable") }, { reports++ })
            .transform(object : Transform {
                override fun invoke(raw: Any, native: Any, showing: Any, continuation: Any): Any {
                    nativeCalls++
                    return native
                }
            }) as Transform
        repeat(2) { assertEquals(3, transform.invoke(5, 3, true, Any())) }
        assertEquals(1, probes)
        assertEquals(1, reports)
        assertEquals(2, nativeCalls)
    }
}
