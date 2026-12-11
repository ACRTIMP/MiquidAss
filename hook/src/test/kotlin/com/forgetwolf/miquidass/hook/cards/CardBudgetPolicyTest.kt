package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class CardBudgetPolicyTest {
    @Test fun equalNumbersDoNotGrantEligibility() {
        assertNull(CardBudgetPolicy.replacement(72, 72, 106, false))
        assertNull(CardBudgetPolicy.replacement(92, 72, 106, true))
        assertNull(CardBudgetPolicy.replacement(72, 72, 0, true))
        assertEquals(106, CardBudgetPolicy.replacement(72, 72, 106, true))
    }
    @Test fun everyCallUsesFreshHostInputs() {
        assertEquals(137, CardBudgetPolicy.replacement(93, 93, 137, true))
        assertNull(CardBudgetPolicy.replacement(150, 93, 137, true))
        assertEquals(168, CardBudgetPolicy.replacement(114, 114, 168, true))
    }
    @Test fun normalPublicationConsumesPendingRefresh() {
        val row = Any(); val batch = CardBudgetBatch()
        batch.enter(row)
        assertFalse(batch.request(row))
        batch.published(row)
        assertFalse(batch.leave(row))
        assertTrue(batch.request(row))
    }
    @Test fun missingPublicationRetainsObligationUntilOutermostExit() {
        val row = Any(); val batch = CardBudgetBatch()
        batch.enter(row); batch.enter(row)
        assertFalse(batch.request(row))
        assertFalse(batch.leave(row))
        assertTrue(batch.leave(row))
        assertFalse(batch.leave(row))
    }
    @Test fun nestedDifferentRowsDoNotConsumeEachOthersRefresh() {
        val a = Any(); val b = Any(); val batch = CardBudgetBatch()
        batch.enter(a); batch.enter(b)
        batch.request(a); batch.request(b)
        batch.published(b)
        assertFalse(batch.leave(b))
        assertTrue(batch.leave(a))
    }
    @Test fun partialContentPublicationDoesNotCompleteRow() {
        val row = Any(); val batch = CardBudgetBatch()
        batch.enter(row)
        batch.request(row)
        // Private setHeights succeeds, public setHeights throws: no successful
        // updateLimits completion is reported, so the outer exit must refresh.
        assertTrue(batch.leave(row))
        batch.enter(row)
        batch.request(row)
        batch.published(row) // Both content views published by updateLimits.
        assertFalse(batch.leave(row))
    }
}
