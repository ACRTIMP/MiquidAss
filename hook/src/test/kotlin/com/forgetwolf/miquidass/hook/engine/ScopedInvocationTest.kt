package com.forgetwolf.miquidass.hook.engine

import org.junit.Assert.*
import org.junit.Test

class ScopedInvocationTest {
    @Test fun voidOriginalStillProceedsAndCleansUpExactlyOnce() {
        var calls = 0; var leaves = 0
        val value = ScopedInvocation.run({ "frame" }, { calls++; null }, { _, original -> original },
            { _, completed -> assertTrue(completed); leaves++ }, { _, _ -> fail() })
        assertNull(value); assertEquals(1, calls); assertEquals(1, leaves)
    }
    @Test fun successfulReplacementStillProceedsOnceAndLeavesOnce() {
        var calls = 0; var leaves = 0
        val value = ScopedInvocation.run({ "frame" }, { calls++; 10 }, { c, v -> assertEquals("frame", c); (v as Int) + 2 },
            { _, completed -> assertTrue(completed); leaves++ }, { _, _ -> fail() })
        assertEquals(12, value); assertEquals(1, calls); assertEquals(1, leaves)
    }
    @Test fun transformFailurePreservesOriginalWithoutRetry() {
        var calls = 0; var leaves = 0; val errors = mutableListOf<String>()
        val value = ScopedInvocation.run({ "frame" }, { calls++; 10 }, { _, _ -> error("transform") },
            { _, completed -> assertTrue(completed); leaves++ }, { phase, _ -> errors += phase })
        assertEquals(10, value); assertEquals(1, calls); assertEquals(1, leaves); assertEquals(listOf("transform"), errors)
    }
    @Test fun hostExceptionSurvivesCleanupFailureAndIsNeverRetried() {
        var calls = 0; val failure = IllegalStateException("host")
        try {
            ScopedInvocation.run({ "frame" }, { calls++; throw failure }, { _, v -> v },
                { _, completed -> assertFalse(completed); error("cleanup") }, { phase, _ -> assertEquals("leave", phase) })
            fail()
        } catch (actual: IllegalStateException) { assertSame(failure, actual) }
        assertEquals(1, calls)
    }
    @Test fun setupFailureHasNullContextAndPreservesHostCall() {
        var calls = 0; var left = false
        val value = ScopedInvocation.run<String>({ error("setup") }, { calls++; 10 }, { c, v -> assertNull(c); v },
            { c, ok -> assertNull(c); assertTrue(ok); left = true }, { phase, _ -> assertEquals("enter", phase) })
        assertEquals(10, value); assertEquals(1, calls); assertTrue(left)
    }
    @Test fun linkageFailureAfterOriginalIsAlsoNotRetried() {
        var calls = 0
        assertEquals(10, ScopedInvocation.run({ "frame" }, { calls++; 10 }, { _, _ -> throw NoClassDefFoundError() },
            { _, ok -> assertTrue(ok) }, { phase, _ -> assertEquals("transform-link", phase) }))
        assertEquals(1, calls)
    }
}
