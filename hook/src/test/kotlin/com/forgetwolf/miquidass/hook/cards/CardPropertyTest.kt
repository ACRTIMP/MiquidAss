package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class CardPropertyTest {
    @Test fun hostWriteAfterAdaptationIsPreserved() {
        val property = CardProperty(10, 20)
        var actual = 30
        property.restore(actual) { actual = it }
        assertEquals(30, actual)
    }
    @Test fun repeatedAdaptationRestoresLatestHostBaseline() {
        val property = CardProperty(10, 20)
        property.applied(30, 40)
        var actual = 40
        property.restore(actual) { actual = it }
        assertEquals(30, actual)
    }
    @Test fun repeatedOwnedWritesKeepOriginalBaseline() {
        val property = CardProperty(10, 20)
        property.applied(20, 40)
        var actual = 40
        property.restore(actual) { actual = it }
        assertEquals(10, actual)
    }
}
