package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class CardActionIndentTest {
    @Test fun adaptedBodyControlsStartInsteadOfHostResource() {
        assertEquals(117, CardActionIndent.compute(169, 0, 0, 13, 39, 1069, 183))
        assertEquals(182, CardActionIndent.compute(234, 0, 0, 13, 39, 1069, 183))
    }
    @Test fun parentAndButtonInsetsAreIncludedOnce() {
        assertEquals(55, CardActionIndent.compute(150, 30, 10, 15, 40, 700, 300))
    }
    @Test fun longActionsKeepHostsSpaceFallbackIncludingEquality() {
        assertEquals(0, CardActionIndent.compute(150, 0, 0, 10, 40, 400, 300))
        assertEquals(0, CardActionIndent.compute(150, 0, 0, 10, 40, 400, 350))
        assertEquals(100, CardActionIndent.compute(150, 0, 0, 10, 40, 400, 299))
    }
    @Test fun invalidOrNegativeIndentDoesNotMoveActions() {
        assertNull(CardActionIndent.compute(20, 0, 0, 10, 40, 400, 100))
        assertNull(CardActionIndent.compute(150, 0, 0, 10, 40, 100, 101))
        assertNull(CardActionIndent.compute(150, 0, 0, -1, 40, 400, 100))
    }
    @Test fun largeCoordinatesAndZeroIndentDoNotOverflow() {
        assertEquals(Int.MAX_VALUE - 1, CardActionIndent.compute(Int.MAX_VALUE - 1,
            0, 0, 0, 0, Int.MAX_VALUE, 0))
        assertEquals(0, CardActionIndent.compute(52, 0, 0, 13, 39, 400, 100))
    }
    @Test fun restoresOnlyTheLastWriteStillOwnedByAdapter() {
        assertEquals(182, CardActionIndentWrite(182, 117).restore(117))
        assertEquals(80, CardActionIndentWrite(182, 117).restore(80))
        assertEquals(90, CardActionIndentWrite(90, 65).restore(65))
    }

    @Test fun actionsShareTheTemplateOuter() {
        val root = Any()
        val outer = Any()
        for (template in listOf(CardTemplate.BIG_TEXT, CardTemplate.BIG_PICTURE)) {
            assertTrue(CardActionParent.matches(template, root, outer, root, outer, null))
            assertFalse(CardActionParent.matches(template, root, outer, root, Any(), null))
            assertFalse(CardActionParent.matches(template, root, outer, Any(), outer, null))
        }
        assertTrue(CardActionParent.matches(CardTemplate.EXPANDED, root, outer, root, null, outer))
        assertFalse(CardActionParent.matches(CardTemplate.EXPANDED, root, outer, root, outer, null))
        assertFalse(CardActionParent.matches(CardTemplate.HEADERLESS, root, outer, root, outer, outer))
    }
}
