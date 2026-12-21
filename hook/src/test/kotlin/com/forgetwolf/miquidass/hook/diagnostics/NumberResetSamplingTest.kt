package com.forgetwolf.miquidass.hook.diagnostics

import org.junit.Assert.*
import org.junit.Test

class NumberResetSamplingTest {
    @Test fun unrelatedStartupDoesNotSpendCaptureEpochs() {
        val budget = NumberResetSampling()
        repeat(1000) {
            assertFalse(budget.begin(false))
            assertFalse(budget.arm(false))
            assertEquals(NumberResetSampling.Result.SKIP, budget.write(true))
        }
        assertEquals(0, budget.epoch)
        assertTrue(budget.arm(true))
        assertEquals(1, budget.epoch)
    }

    @Test fun tailKeysSurviveExhaustedFrameSampling() {
        val budget = NumberResetSampling()
        budget.arm(true)
        val frames = List(1000) { budget.write(false) }
        assertEquals(96, frames.count { it == NumberResetSampling.Result.LINE })
        assertEquals(1, frames.count { it == NumberResetSampling.Result.LIMIT })
        assertEquals(NumberResetSampling.Result.LINE, budget.write(true))
        repeat(15) { assertEquals(NumberResetSampling.Result.LINE, budget.write(true)) }
        assertEquals(NumberResetSampling.Result.SKIP, budget.write(true))
    }

    @Test fun newEpochRestoresAllowancesButCaptureRemainsBounded() {
        val budget = NumberResetSampling()
        repeat(16) { index ->
            assertTrue(budget.begin(index == 0))
            assertEquals(index + 1, budget.epoch)
            assertEquals(NumberResetSampling.Result.LINE, budget.write(false))
            repeat(500) { budget.write(true) }
        }
        assertFalse(budget.begin(true))
        repeat(20) {
            assertFalse(budget.begin(true)); assertFalse(budget.arm(true))
            assertEquals(NumberResetSampling.Result.SKIP, budget.write(true))
        }
        assertTrue(budget.exhausted)
    }
}
