package com.forgetwolf.miquidass.hook.scroll.p0

import org.junit.Assert.*
import org.junit.Test

class P0FrameworkFramesTest {
    private val parent = javaClass.classLoader!!
    private val one = "p0fixtures.bridge.DispatcherOne"
    private val two = "p0fixtures.bridge.DispatcherTwo"
    private fun frame(type: String, method: String) = StackTraceElement(type, method, "host", 1)
    private fun policy(loader: ClassLoader, limit: Int = 128) = P0FrameworkFrames(loader, parent, parent, limit)
    private fun fixtureLoader(vararg names: String): ClassLoader = object : ClassLoader(parent) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> = synchronized(this) {
            if (name !in names) return@synchronized super.loadClass(name, resolve)
            val loaded = findLoadedClass(name) ?: run {
                val bytes = parent.getResourceAsStream(name.replace('.', '/') + ".class")!!.use { it.readBytes() }
                defineClass(name, bytes, 0, bytes.size)
            }
            if (resolve) resolveClass(loaded)
            loaded
        }
    }

    @Test fun bothFrameworkDispatcherLayersAreAcceptedByActualLoaderOwnership() {
        val resolver = policy(fixtureLoader(one, two))
        val trace = arrayOf(frame("kotlinx.coroutines.flow.StateFlowImpl", "getValue"),
            frame(one, "b"), frame(two, "callback"), frame(P0ReadPolicy.SSA, "resetViewStates"))
        val first = P0ReadPolicy.callerDecision(trace, emptySet(), resolver)
        assertTrue(first.direct)
        assertNull(first.blocker)
        assertEquals(2, resolver.resolutionAttempts)
        assertTrue(P0ReadPolicy.callerDecision(trace, emptySet(), resolver).direct)
        assertEquals(2, resolver.resolutionAttempts)
        assertEquals(2, resolver.cacheHits)
        assertEquals(setOf(one, two), resolver.ownedNames().toSet())
    }

    @Test fun parentDelegatedAndMissingClassesAreRejectedAndNegativelyCached() {
        val resolver = policy(fixtureLoader())
        val delegated = arrayOf(frame(one, "read"), frame(P0ReadPolicy.SSA, "resetViewStates"))
        assertEquals("different_loader", P0ReadPolicy.callerDecision(delegated, emptySet(), resolver).reason)
        assertFalse(P0ReadPolicy.callerDecision(delegated, emptySet(), resolver).direct)
        val missing = arrayOf(frame("not.available.FrameworkCallback", "read"), frame(P0ReadPolicy.SSA, "resetViewStates"))
        assertEquals("resolution_failed", P0ReadPolicy.callerDecision(missing, emptySet(), resolver).reason)
        assertFalse(P0ReadPolicy.callerDecision(missing, emptySet(), resolver).direct)
        assertEquals(2, resolver.resolutionAttempts)
        assertEquals(2, resolver.cacheHits)
    }

    @Test fun sameClassNameCannotBorrowAnotherLoadersPositiveCache() {
        val owner = policy(fixtureLoader(one))
        val other = policy(fixtureLoader())
        assertEquals(P0FrameworkFrames.Verdict.OWNED, owner.classify(one))
        assertEquals(P0FrameworkFrames.Verdict.DIFFERENT, other.classify(one))
        assertEquals(1, owner.cacheSize)
        assertEquals(1, other.cacheSize)
    }

    @Test fun classResolutionDoesNotRunInitializers() {
        val property = "miquidass.p0.test.bridgeInitialized"
        System.clearProperty(property)
        try {
            val loader = fixtureLoader(one)
            assertEquals(P0FrameworkFrames.Verdict.OWNED, policy(loader).classify(one))
            assertNull(System.getProperty(property))
            Class.forName(one, true, loader) // Positive control: the fixture really has an initializer.
            assertEquals("yes", System.getProperty(property))
        } finally { System.clearProperty(property) }
    }

    @Test fun nestedHostMissingHostAndFramesAfterHostAreNotScanned() {
        val resolver = policy(fixtureLoader(one, two))
        val nested = arrayOf(frame(one, "b"), frame("com.miui.systemui.notification.Repository", "emit"), frame(P0ReadPolicy.SSA, "resetViewStates"))
        assertEquals("nested_host_caller", P0ReadPolicy.callerDecision(nested, emptySet(), resolver).reason)
        assertEquals("missing_host_frame", P0ReadPolicy.callerDecision(arrayOf(frame(two, "callback")), emptySet(), resolver).reason)
        assertTrue(P0ReadPolicy.callerDecision(arrayOf(frame(P0ReadPolicy.SSA, "resetViewStates"), frame("not.available.AfterHost", "call")), emptySet(), resolver).direct)
        assertEquals(0, resolver.resolutionAttempts)
    }

    @Test fun bootstrapSharedLoadersAndCacheExhaustionFailClosed() {
        assertEquals(P0FrameworkFrames.Verdict.UNAVAILABLE, P0FrameworkFrames(null, parent, parent).classify(one))
        assertEquals(P0FrameworkFrames.Verdict.UNISOLATED, P0FrameworkFrames(parent, parent, parent).classify(one))
        val resolver = policy(fixtureLoader(one, two), 1)
        assertEquals(P0FrameworkFrames.Verdict.OWNED, resolver.classify(one))
        assertEquals(P0FrameworkFrames.Verdict.LIMIT, resolver.classify(two))
        assertEquals(1, resolver.resolutionAttempts)
        assertEquals(1, resolver.cacheSize)
    }
    @Test fun loaderVerifiedDispatcherAloneProvesTheFrameworkBoundaryBeforeTrampoline() {
        val resolver = policy(fixtureLoader(one))
        val marker = StackTraceElement("unknown.Runtime", "getValue", "Dobby", -4)
        val host = frame(P0ReadPolicy.SSA, "resetViewStates")
        val accepted = P0ReadPolicy.callerDecision(arrayOf(frame(one, "callback"), marker, host), emptySet(), resolver)
        assertTrue(accepted.direct)
        assertTrue(accepted.getterTrampolineSkipped)
        assertEquals("runtime_without_verified_framework", P0ReadPolicy.callerDecision(
            arrayOf(marker, frame(one, "callback"), host), emptySet(), resolver).reason)
    }
    @Test fun parentDelegationDoesNotProveFrameworkForTrampoline() {
        val resolver = policy(fixtureLoader())
        val trace = arrayOf(frame(one, "callback"), StackTraceElement("unknown.Runtime", "getValue", "Dobby", -4),
            frame(P0ReadPolicy.SSA, "resetViewStates"))
        val rejected = P0ReadPolicy.callerDecision(trace, emptySet(), resolver)
        assertFalse(rejected.direct)
        assertEquals("different_loader", rejected.reason)
        assertFalse(rejected.getterTrampolineSkipped)
    }
    @Test fun observedDiag6ShapePassesWithoutHardcodingRuntimeClassNamesInPolicy() {
        val resolver = policy(fixtureLoader(one, two))
        val trace = arrayOf(frame("dalvik.system.VMStack", "getThreadStackTrace"),
            frame("java.lang.Thread", "getStackTrace"),
            frame("com.forgetwolf.miquidass.hook.engine.BaseHook", "intercept"),
            frame(one, "b"), frame(one, "proceed"), frame(two, "callback"),
            StackTraceElement("Vector_", "getValue", "Dobby", -4),
            frame(P0ReadPolicy.SSA, "resetViewStates"))
        val decision = P0ReadPolicy.callerDecision(trace, setOf(one), resolver)
        assertTrue(decision.direct)
        assertEquals("none", decision.reason)
        assertEquals("Vector_", decision.getterTrampolineFrame?.className)
        assertEquals(setOf(two), resolver.ownedNames().toSet())
    }
}
