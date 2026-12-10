package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class CardFieldsTest {
    @Test fun hostHeightChangeDoesNotPreventMarginRestore() {
        val fields = CardFields<String>()
        val live = mutableMapOf("height" to 56, "start" to 52, "top" to 16)
        fields.applied("height", 72, 56)
        fields.applied("start", 72, 52)
        fields.applied("top", 24, 16)
        live["height"] = 90 // Host remeasures only height.
        assertTrue(fields.restore({ live.getValue(it) }, { key, value -> live[key] = value }))
        assertEquals(mapOf("height" to 90, "start" to 72, "top" to 24), live)
    }

    @Test fun reapplyDoesNotAdoptOurMarginAsTheHostBaseline() {
        val fields = CardFields<String>()
        fields.applied("start", 72, 52)
        fields.applied("height", 72, 56)
        fields.applied("start", 52, 40)
        fields.applied("height", 90, 60)
        val live = mutableMapOf("start" to 40, "height" to 60)
        fields.restore({ live.getValue(it) }, { key, value -> live[key] = value })
        assertEquals(mapOf("start" to 72, "height" to 90), live)
    }

    @Test fun undefinedRelativeMarginAndSeparateRulesSurviveRestore() {
        val fields = CardFields<String>()
        fields.applied("start", Int.MIN_VALUE, 16)
        fields.applied("centerVertical", 0, -1)
        val live = mutableMapOf("start" to 16, "left" to 77, "centerVertical" to -1, "below" to 456)
        fields.restore({ live.getValue(it) }, { key, value -> live[key] = value })
        assertEquals(Int.MIN_VALUE, live["start"])
        assertEquals(77, live["left"])
        assertEquals(0, live["centerVertical"])
        assertEquals(456, live["below"])
    }

    @Test fun hostOwnedAndUnchangedFieldsDoNotRequestLayout() {
        val fields = CardFields<String>()
        fields.applied("height", 72, 56)
        fields.applied("width", 24, 24)
        assertFalse(fields.restore({ key -> assertEquals("height", key); 90 }, { _, _ -> fail() }))
    }
}
