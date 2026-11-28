package com.forgetwolf.miquidass.hook.compat

import com.forgetwolf.miquidass.core.PlacementEnvironment
import com.forgetwolf.miquidass.core.PlacementPolicy
import com.forgetwolf.miquidass.core.SettingsSnapshot
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

class HostFlowsTest {
    private data class Bounds(val top: Float, val bottom: Float)
    private data class Scene(val awake: Boolean, val aod: Boolean, val locked: Boolean)

    @Test fun wakesRecomputeEvenWhenOriginalBoundsNeverEmit() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val bridge = HostFlows(javaClass.classLoader!!)
            val original = MutableStateFlow(Bounds(1602f, 1878f))
            val clock = MutableStateFlow(Bounds(719f, 1878f))
            val awake = MutableStateFlow(true)
            val aod = MutableStateFlow(false)
            val locked = MutableStateFlow(true)
            val mode = MutableStateFlow("LIST")
            val scenes = bridge.combine(listOf(awake, aod, locked)) {
                Scene(it[0] as Boolean, it[1] as Boolean, it[2] as Boolean)
            }
            val combined = bridge.combine(listOf(original, scenes, mode, clock)) {
                val baseline = it[0] as Bounds
                val scene = it[1] as Scene
                val anchor = it[3] as Bounds
                val top = PlacementPolicy.target(SettingsSnapshot(topDown = true), PlacementEnvironment(
                    scene.locked, scene.awake, scene.aod, it[2] == "LIST", anchor.top, anchor.bottom, 19f))
                if (top == null) baseline else baseline.copy(top = top)
            }
            @Suppress("UNCHECKED_CAST")
            val state = bridge.stateIn(combined, scope, original.value) as StateFlow<Bounds>
            suspend fun awaitTop(top: Float) = withTimeout(3000) { state.first { it.top == top } }
            awaitTop(700f)
            repeat(3) {
                aod.value = true
                awake.value = false
                assertSame(original.value, awaitTop(1602f))
                awake.value = true
                yield()
                assertEquals(1602f, state.value.top, 0f)
                aod.value = false
                awaitTop(700f) // No original.value assignment: this is the reported failure.
            }
            clock.value = clock.value.copy(top = 1019f)
            awaitTop(1000f)
            mode.value = "STACK"
            assertSame(original.value, awaitTop(1602f))
            mode.value = "LIST"
            awaitTop(1000f)
            locked.value = false
            assertSame(original.value, awaitTop(1602f))
            assertEquals(1602f, original.value.top, 0f)
        } finally {
            scope.cancel()
        }
    }
}
