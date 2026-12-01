package com.forgetwolf.miquidass.core.legacy

import org.junit.Assert.*
import org.junit.Test

class H3BuilderRulesTest {
    @Test fun progressMaySuppressTextButStillRequiresSecondLine() {
        val plan = H3BuilderRules.lines(H3BuilderRules.Input(false, 100, false, true, false))
        assertTrue(plan.showProgress)
        assertFalse(plan.showText)
        assertTrue(plan.hasSecondLine)
    }
    @Test fun hidingProgressRestoresTextEligibility() {
        val plan = H3BuilderRules.lines(H3BuilderRules.Input(true, 100, true, true, false))
        assertFalse(plan.showProgress)
        assertTrue(plan.showText)
        assertTrue(plan.hasSecondLine)
    }
    @Test fun indeterminateAndAllowedTextFollowBuilderConditions() {
        val plan = H3BuilderRules.lines(H3BuilderRules.Input(false, 0, true, true, true))
        assertTrue(plan.showProgress)
        assertTrue(plan.showText)
        assertFalse(H3BuilderRules.lines(H3BuilderRules.Input(false, 0, false, false, true)).hasSecondLine)
    }
}
