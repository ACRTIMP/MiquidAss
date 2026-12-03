package com.forgetwolf.miquidass.hook.scroll.expand

import org.junit.Assert.*
import org.junit.Test

class HostCompletionCallbackTest {
    @Test fun actualHashSetContractQueuesAndRunsAlongsideHostCallbacks() {
        val host = HashSet<Runnable>()
        var ours = 0
        var theirs = 0
        host.add(Runnable { theirs++ })
        val callback = HostCompletionCallback(HostCompletionCallback.collection(host)) { ours++ }
        callback.enqueue()
        assertEquals(2, host.size)
        // Same iteration/clear shape as NSSL.runAnimationFinishedRunnables.
        host.forEach { it.run() }
        host.clear()
        callback.run()
        assertEquals(1, ours)
        assertEquals(1, theirs)
        assertTrue(host.isEmpty())
    }

    @Test fun cancellingBeforeHostCompletionRemovesOnlyOurCallback() {
        val host = HashSet<Runnable>()
        val other = Runnable {}
        host.add(other)
        var calls = 0
        val callback = HostCompletionCallback(HostCompletionCallback.collection(host)) { calls++ }
        callback.enqueue()
        callback.cancel()
        callback.cancel()
        callback.run() // Even a stale retained invocation is inert.
        assertEquals(setOf(other), host)
        assertEquals(0, calls)
    }

    @Test fun reentrantRunAndCancellationDoNotMutateAnActiveHostIterator() {
        val host = HashSet<Runnable>()
        var calls = 0
        lateinit var callback: HostCompletionCallback
        callback = HostCompletionCallback(HostCompletionCallback.collection(host)) {
            calls++
            callback.run()
            callback.cancel()
        }
        callback.enqueue()
        host.add(Runnable {})
        host.forEach { it.run() }
        assertEquals(1, calls)
        assertTrue(host.contains(callback)) // Host clears it after iteration, not us.
    }

    @Test fun hostMayDeferConsumptionWithoutOurCodeForcingIt() {
        val host = HashSet<Runnable>()
        var calls = 0
        val callback = HostCompletionCallback(HostCompletionCallback.collection(host)) { calls++ }
        callback.enqueue()
        assertEquals(0, calls)
        assertTrue(host.contains(callback))
        callback.cancel()
        assertTrue(host.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun incompatibleCollectionContractFailsBeforeQueueing() {
        HostCompletionCallback.collection(Any())
    }
}
