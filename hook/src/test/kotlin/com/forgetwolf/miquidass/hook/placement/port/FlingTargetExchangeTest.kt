package com.forgetwolf.miquidass.hook.placement.port

import org.junit.Assert.*
import org.junit.Test

class FlingTargetExchangeTest {
    private val animation = FlingTargetExchange.Phase.ANIMATION
    private val feedback = FlingTargetExchange.Phase.FEEDBACK
    private val tracking = FlingTargetExchange.Phase.TRACKING

    @Test fun oneCandidateReachesBothConsumersBeforeCompletion() {
        val exchange = FlingTargetExchange()
        assertTrue(exchange.animation(790, 0))
        exchange.finish(animation, true)
        assertTrue(exchange.feedback(790f, true))
        assertEquals(0, exchange.target)
        exchange.finish(feedback, true)
        assertTrue(exchange.tracking(790, "FLING"))
        exchange.finish(tracking, true)
        assertEquals(FlingTargetExchange.Phase.DONE, exchange.phase)
        assertFalse(exchange.animation(790, 312))
    }

    @Test fun nestedCallbacksCannotConsumeLaterStepsBeforeHostReturns() {
        val exchange = FlingTargetExchange()
        assertTrue(exchange.animation(790, 312))
        assertFalse(exchange.feedback(790f, true))
        assertFalse(exchange.tracking(790, "FLING"))
        exchange.finish(animation, true)
        assertTrue(exchange.feedback(790f, true))
        assertFalse(exchange.feedback(790f, true))
        assertFalse(exchange.tracking(790, "FLING"))
        exchange.finish(feedback, true)
        assertTrue(exchange.tracking(790, "FLING"))
        assertFalse(exchange.tracking(790, "FLING"))
    }

    @Test fun unrelatedFeedbackAndTrackingRemainHostOwned() {
        val exchange = FlingTargetExchange()
        assertTrue(exchange.animation(790, 312))
        exchange.finish(animation, true)
        assertFalse(exchange.feedback(790f, false))
        assertFalse(exchange.feedback(408f, true))
        assertTrue(exchange.feedback(790f, true))
        exchange.finish(feedback, true)
        assertFalse(exchange.tracking(790, "STATE_CHANGED"))
        assertFalse(exchange.tracking(408, "FLING"))
        assertTrue(exchange.tracking(790, "FLING"))
    }

    @Test fun hostFailureCannotPublishAnotherStepOrLeakIntoNextEmit() {
        val exchange = FlingTargetExchange()
        assertTrue(exchange.animation(790, 0))
        exchange.finish(animation, false)
        assertEquals(FlingTargetExchange.Phase.FAILED, exchange.phase)
        assertFalse(exchange.feedback(790f, true))
        assertFalse(exchange.tracking(790, "FLING"))
        assertFalse(FlingTargetExchange().committed)
    }
}
