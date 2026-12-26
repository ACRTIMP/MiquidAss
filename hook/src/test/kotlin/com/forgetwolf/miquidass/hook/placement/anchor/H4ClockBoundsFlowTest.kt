package com.forgetwolf.miquidass.hook.placement.anchor

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

class H4ClockBoundsFlowTest {
    // Coroutine debug stack recovery can copy standard exceptions. A payload-bearing sentinel
    // keeps identity observable so this test checks adapter propagation, not recovery behavior.
    private class DownstreamFailure(val marker: Any) : IllegalStateException("downstream")
    @Suppress("UNCHECKED_CAST")
    @Test fun modeChangesRestoreNativeBoundsWithoutGeometryChange() = runBlocking {
        val loader = requireNotNull(javaClass.classLoader)
        val raw = MutableStateFlow(1859f)
        val mode = MutableStateFlow("LIST")
        val source = H4ClockBoundsFlow.combineTrigger(loader, raw, mode)
        val combined = H4ClockBoundsFlow.combineInputs(loader, source, MutableStateFlow(769f),
            MutableStateFlow(true)) { native, minimum, _ -> if (mode.value == "LIST") minimum else native } as Flow<Float>
        val results = Channel<Float>(Channel.UNLIMITED)
        val job = launch { combined.collect { results.send(it) } }
        try {
            assertEquals(769f, withTimeout(3000) { results.receive() }, 0f)
            mode.value = "NUMBER"
            assertEquals(1859f, withTimeout(3000) { results.receive() }, 0f)
            mode.value = "STACK"
            assertEquals(1859f, withTimeout(3000) { results.receive() }, 0f)
            mode.value = "LIST"
            assertEquals(769f, withTimeout(3000) { results.receive() }, 0f)
        } finally { job.cancelAndJoin(); results.close() }
    }

    @Suppress("UNCHECKED_CAST")
    @Test fun minimumAndTemplateChangesPublishWithoutPlaceholderChange() = runBlocking {
        val raw = MutableStateFlow(648f)
        val minimum = MutableStateFlow(769f)
        val template = MutableStateFlow(true)
        val combined = H4ClockBoundsFlow.combineInputs(requireNotNull(javaClass.classLoader), raw, minimum, template) { k, c, eligible ->
            H4AnchorPolicy.resolveSpace(k as Float, 1878f, eligible, c)!!.top
        } as Flow<Float>
        val results = Channel<Float>(Channel.UNLIMITED)
        val job = launch { combined.collect { results.send(it) } }
        try {
            assertEquals(769f, withTimeout(3000) { results.receive() }, 0f)
            minimum.value = 800f
            assertEquals(800f, withTimeout(3000) { results.receive() }, 0f)
            template.value = false
            assertEquals(648f, withTimeout(3000) { results.receive() }, 0f)
        } finally { job.cancelAndJoin(); results.close() }
    }

    @Suppress("UNCHECKED_CAST")
    @Test fun downstreamFailureIsNotRetried() = runBlocking {
        val combined = H4ClockBoundsFlow.combineInputs(requireNotNull(javaClass.classLoader),
            MutableStateFlow(648f), MutableStateFlow(769f), MutableStateFlow(true)) { k, _, _ -> k } as Flow<Float>
        val expected = DownstreamFailure(Any())
        var calls = 0
        try {
            combined.collect { calls++; throw expected }
            fail("Expected downstream failure")
        } catch (actual: IllegalStateException) { assertSame(expected, actual) }
        assertEquals(1, calls)
    }
}
