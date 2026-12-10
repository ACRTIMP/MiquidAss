package com.forgetwolf.miquidass.hook.fix.color

import org.junit.Assert.*
import org.junit.Test

class ColorRecoveryRegistryTest {
    private val registry = ColorRecoveryRegistry()
    private val row = Any()
    private val controller = Any()
    private val entry = Any()
    private val sbn = Any()
    private val root = Any()
    private val wrapper = Any()

    private fun paint() = registry.painted(row, controller, entry, sbn, "Contracted", root, wrapper)

    @Test fun repeatedPublicationCannotCancelAndRestartTheSameRecovery() {
        paint()
        val record = registry.candidates(controller).single().second
        assertTrue(registry.submit(row, record))
        assertFalse(registry.submit(row, record))
        assertFalse(paint())
        assertFalse(registry.submit(row, record))
        assertTrue(registry.completed(row, entry, sbn, 1))
        assertTrue(registry.candidates(controller).isEmpty())
    }

    @Test fun errorKeepsObligationButAllowsNextRealPublicationWithoutATimer() {
        paint()
        val record = registry.candidates(controller).single().second
        assertTrue(registry.submit(row, record))
        assertTrue(registry.failed(row, entry))
        assertSame(record, registry.candidates(controller).single().second)
        assertTrue(registry.submit(row, record))
        registry.release(row, record)
        assertTrue(registry.submit(row, record))
    }

    @Test fun oldRecordCannotSubmitDiscardOrReleaseNewNotification() {
        paint()
        val old = registry.candidates(controller).single().second
        val newEntry = Any()
        registry.painted(row, controller, newEntry, sbn, "Contracted", root, wrapper)
        val current = registry.candidates(controller).single().second
        assertFalse(registry.submit(row, old))
        registry.discard(row, old)
        assertTrue(registry.submit(row, current))
        registry.release(row, old)
        assertFalse(registry.submit(row, current))
        assertFalse(registry.completed(row, entry, sbn, 1))
        assertFalse(registry.failed(row, entry))
        assertTrue(registry.completed(row, newEntry, sbn, 1))
    }

    @Test fun sbnReplacementIsANewPaintGenerationEvenWhenEntryIsReused() {
        paint()
        val old = registry.candidates(controller).single().second
        registry.painted(row, controller, entry, Any(), "Contracted", root, wrapper)
        assertNotSame(old, registry.candidates(controller).single().second)
        assertFalse(registry.submit(row, old))
    }

    @Test fun rootReplacementDoesNotAccumulateOldSlots() {
        paint()
        val latest = Any()
        registry.painted(row, controller, entry, sbn, "Contracted", latest, wrapper)
        val record = registry.candidates(controller).single().second
        assertEquals(1, record.roots.size)
        assertSame(latest, record.roots.single().root.get())
        assertTrue(registry.candidates(Any()).isEmpty())
    }

    @Test fun completionIsClearedBeforeAnyNewPaintFromOnNotificationUpdated() {
        paint()
        registry.completed(row, entry, sbn, 1)
        paint()
        assertTrue(registry.submit(row, registry.candidates(controller).single().second))
        registry.clear()
        assertTrue(registry.candidates(controller).isEmpty())
    }

    @Test fun replacementCancellationDoesNotReleaseTheRequestBeingQueued() {
        paint()
        val record = registry.candidates(controller).single().second
        assertTrue(registry.submit(row, record))
        assertFalse(registry.cancelled(row, entry))
        registry.submissionReturned(row, record)
        assertFalse(registry.submit(row, record))
        assertTrue(registry.cancelled(row, entry))
        assertSame(record, registry.candidates(controller).single().second)
        assertTrue(registry.submit(row, record))
    }

    @Test fun unrelatedEntryCancellationCannotReleaseAnotherRecovery() {
        paint()
        val record = registry.candidates(controller).single().second
        registry.submit(row, record)
        registry.submissionReturned(row, record)
        assertFalse(registry.cancelled(row, Any()))
        assertFalse(registry.submit(row, record))
    }

    @Test fun headsUpOnlyCompletionCannotSettleContractedOrExpandedPaint() {
        paint()
        registry.painted(row, controller, entry, sbn, "Expanded", Any(), Any())
        val record = registry.candidates(controller).single().second
        registry.submit(row, record)
        registry.submissionReturned(row, record)
        assertFalse(registry.completed(row, entry, sbn, 4))
        assertEquals(setOf("Contracted", "Expanded"), record.roots.map { it.slot }.toSet())
        assertTrue(registry.submit(row, record))
    }

    @Test fun partialCompletionPreservesRemainingSlotsUntilTheirOwnBindCompletes() {
        paint()
        registry.painted(row, controller, entry, sbn, "Expanded", Any(), Any())
        registry.painted(row, controller, entry, sbn, "HeadsUp", Any(), Any())
        val record = registry.candidates(controller).single().second
        registry.submit(row, record)
        assertTrue(registry.completed(row, entry, sbn, 1 or 4))
        assertEquals(listOf("Expanded"), record.roots.map { it.slot })
        assertTrue(registry.submit(row, record))
        assertTrue(registry.completed(row, entry, sbn, 2))
        assertFalse(registry.hasRecords())
    }

    @Test fun oldNotificationCompletionCannotClearReusedEntry() {
        paint()
        val replacement = Any()
        registry.painted(row, controller, entry, replacement, "Contracted", root, wrapper)
        assertFalse(registry.completed(row, entry, sbn, 7))
        assertTrue(registry.hasRecords())
        assertTrue(registry.completed(row, entry, replacement, 1))
    }

    @Test fun unrelatedFlagsAndUnknownSlotsDoNotCountAsRestored() {
        paint()
        registry.painted(row, controller, entry, sbn, "FutureSlot", Any(), Any())
        assertFalse(registry.completed(row, entry, sbn, 16 or 128))
        assertTrue(registry.completed(row, entry, sbn, 7))
        assertEquals(listOf("FutureSlot"), registry.candidates(controller).single().second.roots.map { it.slot })
    }
}
