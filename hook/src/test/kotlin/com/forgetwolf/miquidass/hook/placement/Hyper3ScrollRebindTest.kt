package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.hook.placement.port.Hyper3ScrollRebind
import org.junit.Assert.*
import org.junit.Test

class Hyper3ScrollRebindTest {
    private class Fixture {
        val queue = ArrayDeque<() -> Unit>()
        var published = true
        var idle = true
        var subscribers = true
        var calls = 0
        val errors = mutableListOf<Throwable>()
        val rebind = Hyper3ScrollRebind(queue::addLast, { published }, { idle },
            { if (!subscribers) false else { calls++; true } }, errors::add)
        fun drain() { while (queue.isNotEmpty()) queue.removeFirst()() }
    }

    @Test fun waitsForPublicationAndRecalculatesOncePerActivation() {
        val f = Fixture()
        f.published = false
        f.rebind.selection(true)
        f.drain()
        assertEquals(0, f.calls)
        assertTrue(f.queue.isEmpty()) // No polling/repost loop while unpublished.
        f.published = true
        f.rebind.hostEvent()
        f.drain()
        repeat(10) { f.rebind.selection(true); f.rebind.hostEvent() }
        f.drain()
        assertEquals(1, f.calls) // Later drag/layout events do not reset user scroll.
    }

    @Test fun leavingScopeInvalidatesQueuedWorkAndReentryGetsOneNewRequest() {
        val f = Fixture()
        f.rebind.selection(true)
        f.rebind.selection(false)
        f.drain()
        assertEquals(0, f.calls)
        f.rebind.selection(true)
        f.rebind.selection(false)
        f.rebind.selection(true)
        f.drain()
        assertEquals(1, f.calls)
    }

    @Test fun busyTransitionKeepsPendingUntilARealIdleEvent() {
        val f = Fixture()
        f.idle = false
        f.rebind.selection(true)
        f.drain()
        assertEquals(0, f.calls)
        assertTrue(f.queue.isEmpty())
        f.idle = true
        f.rebind.hostEvent()
        f.drain()
        assertEquals(1, f.calls)
    }

    @Test fun absentSubscriberDoesNotConsumeRequest() {
        val f = Fixture()
        f.subscribers = false
        f.rebind.selection(true)
        f.drain()
        assertEquals(0, f.calls)
        f.subscribers = true
        f.rebind.hostEvent()
        f.drain()
        assertEquals(1, f.calls)
    }

    @Test fun nativeReentryDoesNotQueueAnotherReset() {
        val queue = ArrayDeque<() -> Unit>()
        var calls = 0
        lateinit var rebind: Hyper3ScrollRebind
        rebind = Hyper3ScrollRebind(queue::addLast, { true }, { true },
            { calls++; rebind.hostEvent(); true }, { throw AssertionError(it) })
        rebind.selection(true)
        queue.removeFirst()()
        assertEquals(1, calls)
        assertTrue(queue.isEmpty())
    }

    @Test fun failureIsReportedWithoutRepeatedHostCalls() {
        val queue = ArrayDeque<() -> Unit>()
        var calls = 0
        val errors = mutableListOf<Throwable>()
        val failure = IllegalStateException("native event unavailable")
        val rebind = Hyper3ScrollRebind(queue::addLast, { true }, { true },
            { calls++; throw failure }, errors::add)
        rebind.selection(true)
        queue.removeFirst()()
        rebind.hostEvent()
        assertEquals(1, calls)
        assertEquals(listOf(failure), errors)
        assertTrue(queue.isEmpty())
    }
}
