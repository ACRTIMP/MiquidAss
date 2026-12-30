package com.forgetwolf.miquidass.hook.placement.anchor

import org.junit.Assert.*
import org.junit.Test

class NativePublicationRegistryTest {
    private data class Bounds(val top: Int)

    @Test fun equalBoundsAreDistinctPublicationIdentities() {
        val registry = NativePublicationRegistry<String>()
        val first = Bounds(769)
        val second = Bounds(769)
        assertEquals(first, second)
        assertTrue(registry.add(first, "applied"))
        assertTrue(registry.add(second, "candidate"))
        assertEquals("applied", registry.find(first))
        assertEquals("candidate", registry.find(second))
        assertNull(registry.find(Bounds(769)))
    }

    @Test fun repeatedEqualCandidatesDoNotEvictRetainedAppliedObject() {
        val registry = NativePublicationRegistry<String>(24)
        val applied = Bounds(769)
        val candidates = List(100) { Bounds(769) } // keep keys live; no GC-dependent assertions
        registry.add(applied, "applied")
        candidates.forEachIndexed { index, key ->
            assertTrue(registry.add(key, "candidate-$index") { it == "applied" })
        }
        assertEquals("applied", registry.find(applied))
        assertEquals(24, registry.snapshot().size)
        assertEquals("candidate-99", registry.find(candidates.last()))
        assertNull(registry.find(candidates.first()))
    }

    @Test fun allProtectedEntriesRejectCandidateWithoutEviction() {
        val registry = NativePublicationRegistry<Int>(2)
        val first = Any()
        val second = Any()
        registry.add(first, 1)
        registry.add(second, 2)
        assertFalse(registry.add(Any(), 3) { true })
        assertEquals(listOf(1, 2), registry.snapshot())
        assertFalse(registry.prune({ true }, 1))
        assertEquals(1, registry.find(first))
        assertEquals(2, registry.find(second))
    }

    @Test fun expiredProtectionAllowsEvictionAndExplicitRemovalAndCloseClear() {
        val registry = NativePublicationRegistry<Int>(2)
        val first = Any()
        val second = Any()
        val third = Any()
        registry.add(first, 1)
        registry.add(second, 2)
        assertTrue(registry.add(third, 3) { it == 2 })
        assertNull(registry.find(first))
        assertTrue(registry.remove(second))
        assertNull(registry.find(second))
        registry.clear()
        assertTrue(registry.snapshot().isEmpty())
        assertNull(registry.find(third))
    }
}
