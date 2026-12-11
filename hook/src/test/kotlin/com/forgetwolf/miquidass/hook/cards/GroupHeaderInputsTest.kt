package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class GroupHeaderInputsTest {
    @Test fun headerAndTranslationAreDerivedFromTheSameConfiguredInputs() {
        // Deliberately not the source package's default dimensions.
        val inputs = GroupHeaderInputs.from(collapsed = 153, additional = 29, contentMargin = 61)
        assertEquals(182, inputs.header)
        assertEquals(29, inputs.header - inputs.collapsed)
        assertEquals(-92, inputs.translation)
    }

    @Test fun negativeTranslationAndZeroAdditionalAreValid() {
        val inputs = GroupHeaderInputs.from(5, 0, 0)
        assertEquals(5, inputs.header)
        assertEquals(-5, inputs.translation)
        assertEquals(3, GroupHeaderInputs.from(5, 4, 8).translation)
    }

    @Test fun invalidResourceInputsCannotPublishAnOverflowedHeader() {
        for ((collapsed, additional, margin) in listOf(Triple(0, 1, 1), Triple(-1, 1, 1),
            Triple(1, -1, 1), Triple(1, 1, -1))) {
            assertThrows(IllegalArgumentException::class.java) { GroupHeaderInputs.from(collapsed, additional, margin) }
        }
        assertThrows(ArithmeticException::class.java) { GroupHeaderInputs.from(Int.MAX_VALUE, 1, 0) }
    }
}
