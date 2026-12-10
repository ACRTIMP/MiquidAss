package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class CardClassificationTest {
    @Test fun readOnlyPredicateMatchesHostReturnForAllStickyDemotionCombinations() {
        for (sticky in listOf(false, true)) for (demoted in listOf(false, true)) {
            val flags = (if (sticky) 16384 else 0) or 2 // Other notification flags do not decide sticky.
            var hostDemoted = demoted
            if (!sticky && !hostDemoted) hostDemoted = true
            val hostResult = sticky && !hostDemoted
            assertEquals(hostResult, CardClassification.stickyAndNotDemoted(flags, demoted))
        }
    }
}
