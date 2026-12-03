package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.compat.HostFlows
import com.forgetwolf.miquidass.hook.placement.port.Hyper3BoundsBinding
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

class Hyper3BoundsBindingTest {
    private data class Bounds(@JvmField val top: Float, @JvmField val bottom: Float,
        @JvmField val isAnimated: Boolean = false)
    private enum class Mode { LIST, STACK, NUMBER }

    @Test fun bottomUpdatesPublishWithoutClockChangesAndRestoreHostOutsideList() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val system = MutableStateFlow(Bounds(1602f, 1878f))
            val source = MutableStateFlow(Bounds(719f, 2605f, true))
            val bottom = MutableStateFlow(1889f)
            val showing = MutableStateFlow(true)
            val mode = MutableStateFlow(Mode.LIST)
            val binding = Hyper3BoundsBinding(HostFlows(javaClass.classLoader!!), HostAccess(),
                { _, error -> throw error })
            @Suppress("UNCHECKED_CAST")
            val state = binding.bind(system, source, showing, mode, bottom, scope) as StateFlow<Bounds>
            suspend fun expect(value: Bounds) {
                assertEquals(value, withTimeout(3000) { state.first { it == value } })
            }
            expect(Bounds(719f, 1889f, true))
            assertEquals(state.value, binding.activeBounds())
            assertSame(state.value, binding.activeBounds())
            bottom.value = 1800f
            expect(Bounds(719f, 1800f, true))
            source.value = Bounds(800f, 2605f, false)
            expect(Bounds(800f, 1800f, false))
            for (invalid in listOf(0f, 800f, 700f, Float.NaN, Float.POSITIVE_INFINITY)) {
                bottom.value = invalid
                expect(system.value)
                assertNull(binding.activeBounds())
            }
            bottom.value = 1900f
            expect(Bounds(800f, 1900f))
            for (other in listOf(Mode.STACK, Mode.NUMBER)) {
                mode.value = other
                expect(system.value)
                assertNull(binding.activeBounds())
            }
            mode.value = Mode.LIST
            expect(Bounds(800f, 1900f))
            showing.value = false
            expect(system.value)
            assertNull(binding.activeBounds())
            showing.value = true
            expect(Bounds(800f, 1900f))
            source.value = Bounds(Float.NaN, 2605f)
            expect(system.value)
            assertNull(binding.activeBounds())
        } finally { scope.cancel() }
    }

    @Test fun freshSelectionUsesCurrentOwnerBeforeCollection() {
        val access = HostAccess()
        val flows = HostFlows(javaClass.classLoader!!)
        val first = Hyper3BoundsBinding(flows, access, { _, e -> throw e })
        val second = Hyper3BoundsBinding(flows, access, { _, e -> throw e })
        val bottom = MutableStateFlow(1800f)
        val mode = MutableStateFlow(Mode.LIST)
        first.prepare(MutableStateFlow(Bounds(700f, 2605f)), MutableStateFlow(true), mode, bottom)
        second.prepare(MutableStateFlow(Bounds(900f, 2605f)), MutableStateFlow(true),
            MutableStateFlow(Mode.LIST), MutableStateFlow(2000f))
        assertEquals(Bounds(700f, 1800f), first.activeBounds())
        val previous = first.activeBounds()
        assertSame(previous, first.activeBounds())
        bottom.value = 1700f
        assertNotSame(previous, first.activeBounds())
        assertEquals(Bounds(700f, 1700f), first.activeBounds())
        assertEquals(Bounds(900f, 2000f), second.activeBounds())
        mode.value = Mode.NUMBER
        assertNull(first.activeBounds())
        assertNotNull(second.activeBounds())
    }

    @Test fun failurePublishesEachOriginalHostFlowWithoutAnotherGeometryEvent() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val system = MutableStateFlow(Bounds(1600f, 1900f))
            val binding = Hyper3BoundsBinding(HostFlows(javaClass.classLoader!!), HostAccess(), { _, e -> throw e })
            @Suppress("UNCHECKED_CAST")
            val state = binding.bind(system, MutableStateFlow(Bounds(700f, 2605f)),
                MutableStateFlow(true), MutableStateFlow(Mode.LIST), MutableStateFlow(1800f), scope) as StateFlow<Bounds>
            withTimeout(3000) { state.first { it.top == 700f } }
            val otherSystem = MutableStateFlow(Bounds(1700f, 1950f))
            @Suppress("UNCHECKED_CAST")
            val other = binding.bind(otherSystem, MutableStateFlow(Bounds(800f, 2605f)),
                MutableStateFlow(true), MutableStateFlow(Mode.LIST), MutableStateFlow(1850f), scope) as StateFlow<Bounds>
            withTimeout(3000) { other.first { it.top == 800f } }
            binding.invalidate()
            assertNull(binding.activeBounds())
            assertEquals(system.value, withTimeout(3000) { state.first { it == system.value } })
            assertEquals(otherSystem.value, withTimeout(3000) { other.first { it == otherSystem.value } })
        } finally { scope.cancel() }
    }
}
