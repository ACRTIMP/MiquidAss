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
}
