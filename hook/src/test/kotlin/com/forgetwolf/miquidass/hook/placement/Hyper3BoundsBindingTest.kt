package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.compat.HostFlows
import com.forgetwolf.miquidass.hook.placement.port.Hyper3BoundsBinding
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

class Hyper3BoundsBindingTest {
    private data class Bounds(@JvmField val top: Float, @JvmField val bottom: Float, val animated: Boolean = false)
    private enum class Mode { LIST, STACK, NUMBER }

    @Test fun reconnectsOriginalClockBoundsAndRetainsTheirBottomAndAnimation() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val system = MutableStateFlow(Bounds(1602f, 1878f))
            val source = MutableStateFlow(Bounds(719f, 1800f, true))
            val showing = MutableStateFlow(true)
            val mode = MutableStateFlow(Mode.LIST)
            val failures = mutableListOf<Throwable>()
            val binding = Hyper3BoundsBinding(HostFlows(javaClass.classLoader!!), HostAccess(),
                onFailure = { _, error -> failures += error })
            @Suppress("UNCHECKED_CAST")
            val state = binding.bind(system, source, showing, mode, scope) as StateFlow<Bounds>
            suspend fun awaitValue(value: Bounds) = withTimeout(3000) { state.first { it == value } }
            assertSame(source.value, awaitValue(source.value))
            assertSame(source.value, binding.activeBounds())
            // Media/fingerprint/theme geometry is host-provided, not replaced with H4 bottom.
            repeat(3) {
                source.value = Bounds(719f + it * 100, 1800f - it * 20, it % 2 == 0)
                assertSame(source.value, awaitValue(source.value))
                assertSame(state.value, binding.activeBounds())
            }
            // There is intentionally no wake/AOD gate changing the origin during scaling.
            mode.value = Mode.STACK
            assertSame(system.value, awaitValue(system.value))
            assertNull(binding.activeBounds())
            mode.value = Mode.NUMBER
            yield()
            assertNull(binding.activeBounds())
            mode.value = Mode.LIST
            awaitValue(source.value)
            showing.value = false
            assertSame(system.value, awaitValue(system.value))
            assertNull(binding.activeBounds())
            showing.value = true
            awaitValue(source.value)
            source.value = Bounds(Float.NaN, 1800f)
            assertSame(system.value, awaitValue(system.value))
            assertNull(binding.activeBounds())
            assertTrue(failures.toString(), failures.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test fun freshSelectionWorksBeforeCollectionAndEqualValueModeChanges() {
        val access = HostAccess()
        val flow = HostFlows(javaClass.classLoader!!)
        val first = Hyper3BoundsBinding(flow, access, { _, error -> throw error })
        val second = Hyper3BoundsBinding(flow, access, { _, error -> throw error })
        val source = MutableStateFlow(Bounds(700f, 2000f))
        val mode = MutableStateFlow(Mode.LIST)
        first.prepare(source, MutableStateFlow(true), mode)
        second.prepare(MutableStateFlow(Bounds(900f, 2200f)), MutableStateFlow(true), MutableStateFlow(Mode.LIST))
        assertEquals(700f, access.number(first.activeBounds()!!, "top"))
        mode.value = Mode.NUMBER
        assertNull(first.activeBounds())
        assertEquals(900f, access.number(second.activeBounds()!!, "top"))
        mode.value = Mode.LIST
        source.value = Bounds(800f, 2100f)
        assertEquals(800f, access.number(first.activeBounds()!!, "top"))
    }

    @Test fun sessionFailurePublishesNativeWithoutAnotherGeometryEvent() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val system = MutableStateFlow(Bounds(1600f, 1900f))
            val binding = Hyper3BoundsBinding(HostFlows(javaClass.classLoader!!), HostAccess(), { _, error -> throw error })
            @Suppress("UNCHECKED_CAST")
            val state = binding.bind(system, MutableStateFlow(Bounds(700f, 2000f)),
                MutableStateFlow(true), MutableStateFlow(Mode.LIST), scope) as StateFlow<Bounds>
            withTimeout(3000) { state.first { it.top == 700f } }
            val otherSystem = MutableStateFlow(Bounds(1700f, 1950f))
            @Suppress("UNCHECKED_CAST")
            val other = binding.bind(otherSystem, MutableStateFlow(Bounds(700f, 2000f)),
                MutableStateFlow(true), MutableStateFlow(Mode.LIST), scope) as StateFlow<Bounds>
            withTimeout(3000) { other.first { it.top == 700f } }
            binding.invalidate()
            assertNull(binding.activeBounds())
            assertEquals(system.value, withTimeout(3000) { state.first { it == system.value } })
            assertEquals(otherSystem.value, withTimeout(3000) { other.first { it == otherSystem.value } })
        } finally { scope.cancel() }
    }
}
