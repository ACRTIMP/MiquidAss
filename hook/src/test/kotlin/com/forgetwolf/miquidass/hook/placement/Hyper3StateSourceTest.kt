package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.hook.placement.port.Hyper3StateSource
import org.junit.Assert.*
import org.junit.Test

class Hyper3StateSourceTest {
    enum class State { LIST, STACK, NUMBER }
    interface Collector { fun emit(value: Any, continuation: Any): Any }

    @Test fun normalizesAtEmissionAndPreservesSuspensionAndContinuation() {
        var active = false
        var corrections = 0
        val continuation = Any()
        val suspended = Any()
        val values = mutableListOf<Any>()
        val downstream = object : Collector {
            override fun emit(value: Any, continuationArg: Any): Any {
                assertSame(continuation, continuationArg)
                values += value
                return suspended
            }
        }
        val source = Hyper3StateSource(Collector::class.java, State.LIST, State.NUMBER,
            { active }, { corrections++ })
        val collector = source.collector(downstream) as Collector
        assertSame(suspended, collector.emit(State.NUMBER, continuation))
        active = true
        assertSame(suspended, collector.emit(State.NUMBER, continuation))
        collector.emit(State.STACK, continuation)
        collector.emit(State.LIST, continuation)
        active = false
        collector.emit(State.NUMBER, continuation)
        assertEquals(listOf(State.NUMBER, State.LIST, State.STACK, State.LIST, State.NUMBER), values)
        assertEquals(1, corrections)
    }

    @Test fun downstreamFailureIsUnwrappedAndNeverReplayed() {
        val error = IllegalStateException("host failure")
        var calls = 0
        val collector = Hyper3StateSource(Collector::class.java, State.LIST, State.NUMBER,
            { true }, {}).collector(object : Collector {
                override fun emit(value: Any, continuation: Any): Any { calls++; throw error }
            }) as Collector
        try { collector.emit(State.NUMBER, Any()); fail("Expected host failure") }
        catch (actual: IllegalStateException) { assertSame(error, actual) }
        assertEquals(1, calls)
    }

    @Test fun adapterFailureFallsBackToHostAndStopsProbing() {
        var probes = 0
        var failures = 0
        val values = mutableListOf<Any>()
        val collector = Hyper3StateSource(Collector::class.java, State.LIST, State.NUMBER,
            { probes++; error("scope unavailable") }, {}, { failures++ })
            .collector(object : Collector {
                override fun emit(value: Any, continuation: Any): Any { values += value; return value }
            }) as Collector
        repeat(2) { assertSame(State.NUMBER, collector.emit(State.NUMBER, Any())) }
        assertEquals(listOf(State.NUMBER, State.NUMBER), values)
        assertEquals(1, probes)
        assertEquals(1, failures)
    }
}
