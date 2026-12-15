package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class CardCleanupTest {
    @Test fun restoreFailureDoesNotStrandLaterHandlesOrDisableFlags() {
        val visited = mutableListOf<String>()
        val failures = mutableListOf<String>()
        val cleanup = CardCleanup { name, _ -> failures += name }
        cleanup.run("restore") { throw IllegalStateException("host field changed") }
        cleanup.run("unhook") { visited += "unhook" }
        cleanup.run("disabled") { visited += "disabled" }
        cleanup.run("other-capability") { throw NoSuchFieldError("removed") }
        cleanup.run("last") { visited += "last" }
        assertEquals(listOf("restore", "other-capability"), failures)
        assertEquals(listOf("unhook", "disabled", "last"), visited)
    }

    @Test fun diagnosticFailureDoesNotPreventRemainingCleanup() {
        var closed = false
        val cleanup = CardCleanup { _, _ -> throw IllegalStateException("logger unavailable") }
        cleanup.run("restore") { throw NoSuchMethodError("removed") }
        cleanup.run("unhook") { closed = true }
        assertTrue(closed)
    }
}
