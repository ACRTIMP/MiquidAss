package com.forgetwolf.miquidass.hook.fix

import org.junit.Assert.*
import org.junit.Test

class WallpaperCycleTest {
    @Test fun oldTaskCannotCancelOrMarkANewCycle() {
        val state = WallpaperCycle()
        val old = state.id
        state.miss(old)
        assertTrue(state.queue(old))
        state.reset()
        val current = state.id
        state.miss(old)
        assertFalse(state.eligible(current))
        state.miss(current)
        assertTrue(state.queue(current))
        state.cancel(old)
        state.resolve(old)
        assertFalse(state.attempt(old))
        assertTrue(state.active(current))
    }

    @Test fun cancellationAllowsEventDrivenRetryButOnlyOneAttempt() {
        val state = WallpaperCycle()
        val token = state.id
        assertFalse(state.queue(token))
        state.miss(token)
        assertTrue(state.queue(token))
        assertFalse(state.queue(token))
        state.cancel(token)
        assertTrue(state.queue(token))
        assertTrue(state.attempt(token))
        state.cancel(token)
        state.miss(token)
        assertFalse(state.queue(token))
        state.reset()
        state.miss(state.id)
        assertTrue(state.queue(state.id))
    }

    @Test fun baselineLoggingDoesNotConsumePendingOrQueueWork() {
        val state = WallpaperCycle()
        state.miss(state.id)
        assertTrue(state.logWould(state.id))
        assertFalse(state.logWould(state.id))
        assertFalse(state.active(state.id))
        assertTrue(state.eligible(state.id))
        state.resolve(state.id)
        assertFalse(state.eligible(state.id))
    }
}
