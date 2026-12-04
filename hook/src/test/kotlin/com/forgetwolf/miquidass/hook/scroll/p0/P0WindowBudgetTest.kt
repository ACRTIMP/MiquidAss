package com.forgetwolf.miquidass.hook.scroll.p0

import org.junit.Assert.*
import org.junit.Test

class P0WindowBudgetTest {
    private val owner = Any()
    private val row = Any()
    private fun snapshot(height: Int = 20, config: String = "portrait", identity: Any = row,
                         globalsOwner: Any = owner, show: Boolean = true) = P0ContentPolicy.Snapshot(
        listOf(P0ContentPolicy.RowInput(identity, show, listOf(height, 0))),
        listOf(globalsOwner, config, listOf(1f, 2f), 4, true))

    @Test fun committedBudgetUsesOriginalVAndRequiresActualFullIntrinsic() {
        val b = P0WindowBudget(12L, 100f, 250f, snapshot())
        assertEquals(100f, b.intrinsic)
        assertEquals(12L, b.updateId)
        assertTrue(b.canServe(snapshot(), 250f, true, false))
        assertFalse(b.canServe(snapshot(), 100f, true, false)) // F has not yet been written.
        assertFalse(b.canServe(snapshot(), Float.NaN, true, false))
    }
    @Test fun changedRowHeightConfigurationAndMembershipInvalidateBudget() {
        val b = P0WindowBudget(1L, 100f, 250f, snapshot())
        assertFalse(b.matches(snapshot(height = 30)))
        assertFalse(b.matches(snapshot(config = "landscape")))
        assertFalse(b.matches(snapshot(show = false)))
        assertFalse(b.matches(P0ContentPolicy.Snapshot(emptyList(), snapshot().globals)))
    }
    @Test fun EqualObjectsCannotStandInForActualHostIdentity() {
        class Equal { override fun equals(other: Any?) = true; override fun hashCode() = 1 }
        val host = Equal(); val view = Equal()
        val b = P0WindowBudget(1L, 100f, 250f, snapshot(identity = view, globalsOwner = host))
        assertTrue(b.matches(snapshot(identity = view, globalsOwner = host)))
        assertFalse(b.matches(snapshot(identity = Equal(), globalsOwner = host)))
        assertFalse(b.matches(snapshot(identity = view, globalsOwner = Equal())))
    }
    @Test fun scopeExitAndPendingRecoveryNeverServeCachedBudget() {
        val b = P0WindowBudget(1L, 100f, 250f, snapshot())
        assertFalse(b.canServe(snapshot(), 250f, false, false))
        assertFalse(b.canServe(snapshot(), 250f, true, true))
    }
    @Test fun orderAndNonshowableRowsAreStillChecked() {
        val a = P0ContentPolicy.RowInput(Any(), true, listOf(20))
        val b = P0ContentPolicy.RowInput(Any(), false, listOf(0))
        val initial = P0ContentPolicy.Snapshot(listOf(a, b), emptyList())
        val budget = P0WindowBudget(1L, 100f, 250f, initial)
        assertTrue(budget.matches(initial.copy()))
        assertFalse(budget.matches(initial.copy(rows = listOf(b, a))))
        assertFalse(budget.matches(initial.copy(rows = listOf(a, b.copy(values = listOf(1))))))
    }

    private fun presented(visibility: Int, height: Float = 20f, show: Boolean = true) =
        P0ContentPolicy.Snapshot(listOf(P0ContentPolicy.RowInput(row, show,
            listOf(visibility, height, 10f, 20f),
            if (show && visibility in listOf(0, 4)) listOf(height, 10f, 20f) else null)), listOf(owner))

    @Test fun stackingVisibilityDoesNotInvalidateWindowButRawFCheckStaysStrict() {
        val visible = presented(0); val invisible = presented(4)
        val budget = P0WindowBudget(1L, 100f, 250f, visible)
        assertTrue(budget.matches(invisible, allowPresentationChange = true))
        assertFalse(budget.matches(invisible))
        assertFalse(visible.inputsSame(invisible))
        assertTrue(P0WindowBudget(2L, 100f, 250f, invisible).matches(visible, allowPresentationChange = true))
    }

    @Test fun projectionNeverHidesHeightEligibilityOrUnknownVisibilityChanges() {
        val budget = P0WindowBudget(1L, 100f, 250f, presented(0))
        assertEquals("row_0_value_0", budget.mismatch(presented(4, height = 21f), allowPresentationChange = true))
        assertEquals("row_0_showable", budget.mismatch(presented(8, show = false)))
        assertEquals("row_0_projection", budget.mismatch(presented(1)))
        assertFalse(budget.matches(presented(0).copy(rows = listOf(presented(0).rows[0].copy(identity = Any())))))
        assertFalse(budget.matches(presented(0).copy(globals = listOf(Any()))))
    }

    @Test fun rejectionDistinguishesPhaseActualIntrinsicAndSnapshot() {
        val budget = P0WindowBudget(1L, 100f, 250f, presented(0))
        assertEquals("scope_unready", budget.rejection(presented(0), 250f, false, false))
        assertEquals("recovery_pending", budget.rejection(presented(0), 250f, true, true))
        assertEquals("intrinsic", budget.rejection(presented(0), 100f, true, false))
        assertEquals("global_0", budget.rejection(presented(0).copy(globals = listOf(Any())), 250f, true, false))
        assertNull(budget.rejection(presented(4), 250f, true, false, allowPresentationChange = true))
    }
}
