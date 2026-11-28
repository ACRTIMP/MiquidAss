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
}
