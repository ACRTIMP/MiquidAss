package com.forgetwolf.miquidass.hook.scroll.p0

import org.junit.Assert.*
import org.junit.Test

class P0ContentPolicyTest {
    @Test fun onlyValidLargerFullHeightWithVerifiedSnapshotAndAIsApplied() {
        assertTrue(P0ContentPolicy.choose(30f, 65f, true, true).applied)
        assertEquals("no_op", P0ContentPolicy.choose(30f, 30f, true, true).reason)
        assertEquals("smaller_than_v", P0ContentPolicy.choose(30f, 29f, true, true).reason)
        assertEquals("snapshot_changed", P0ContentPolicy.choose(30f, 65f, false, true).reason)
        assertEquals("snapshot_unverified", P0ContentPolicy.choose(30f, 65f, null, true).reason)
        assertEquals("A_unready", P0ContentPolicy.choose(30f, 65f, true, false).reason)
    }
    @Test fun invalidFullAndOriginalHeightsCannotBeSubstituted() {
        listOf(null, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -1f).forEach { f ->
            assertFalse(P0ContentPolicy.choose(30f, f, true, true).applied)
        }
        listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f).forEach { v ->
            assertEquals("invalid_v", P0ContentPolicy.choose(v, 65f, true, true).reason)
        }
    }
    @Test fun noHalfPixelThresholdIsIntroduced() {
        assertTrue(P0ContentPolicy.choose(30f, 30.1f, true, true).applied)
    }
    @Test fun visibleIntrinsicUsesCurrentOriginalVAndHostIntegerOrder() {
        assertEquals(13f, P0ContentPolicy.visibleIntrinsic(3, 10.9f))
        assertNull(P0ContentPolicy.visibleIntrinsic(3, Float.NaN))
        assertNull(P0ContentPolicy.visibleIntrinsic(Int.MAX_VALUE, 4f))
    }
    @Test fun fullUsesExactlyOneCompleteTraversalAndSelectsHostColumnAndShelf() {
        var reads = 0
        val iterator = listOf(1, 2, 3).iterator()
        val full = P0ContentPolicy.full(iterator, { reads++; P0ContentPolicy.HeightItem((it as Int) * 10f, it * 5f, 2f) })
        assertEquals(3, reads); assertEquals(3, full.count); assertTrue(full.complete)
        assertEquals(32f, full.height(false)); assertEquals(17f, full.height(true))
    }
    @Test fun traversalLimitNeverTurnsAPartialItemIntoLast() {
        val full = P0ContentPolicy.full(listOf(1, 2, 3).iterator(), { P0ContentPolicy.HeightItem(10f, 5f, 0f) }, 2)
        assertFalse(full.complete); assertEquals(2, full.count); assertNull(full.last); assertNull(full.height(false))
    }
    @Test fun emptyAndInvalidItemsHaveNoUsableFullHeight() {
        assertNull(P0ContentPolicy.full(emptyList<Any>().iterator(), { error("unreachable") }).height(false))
        assertNull(P0ContentPolicy.HeightItem(10f, 5f, -2f).height(false))
        assertNull(P0ContentPolicy.HeightItem(Float.MAX_VALUE, 5f, Float.MAX_VALUE).height(false))
    }
    @Test fun iteratorFailurePropagatesWithoutReturningAPartialHeight() {
        val iterator = object : Iterator<Int> {
            var count = 0
            override fun hasNext() = true
            override fun next(): Int { if (count++ == 1) error("host_iteration"); return 1 }
        }
        try { P0ContentPolicy.full(iterator, { P0ContentPolicy.HeightItem(10f, 5f, 0f) }); fail() }
        catch (expected: IllegalStateException) { assertEquals("host_iteration", expected.message) }
    }
    private fun snap(vararg rows: P0ContentPolicy.RowInput, setting: Int = 1) = P0ContentPolicy.Snapshot(rows.toList(), listOf(setting))
    private fun row(obj: Any, height: Int = 10, show: Boolean = true) = P0ContentPolicy.RowInput(obj, show, listOf(height))
    @Test fun sameViewsWithChangedHeightCannotBeVerifiedAsSameInputs() {
        val a = Any(); val before = snap(row(a)); val after = snap(row(a, 20))
        assertTrue(before.collectionSame(after)); assertFalse(before.inputsSame(after))
        assertFalse(before.inputsSame(snap(row(a), setting = 2)))
    }
    @Test fun collectionComparisonUsesActualIdentityAndOrderNotEqualsOrCount() {
        val a = Any(); val b = Any()
        assertFalse(snap(row(a), row(b)).collectionSame(snap(row(b), row(a))))
        class Equal { override fun equals(other: Any?) = true; override fun hashCode() = 1 }
        assertFalse(snap(row(Equal())).collectionSame(snap(row(Equal()))))
    }
    @Test fun showableMembershipAndNonshowableChangesAreTrackedSeparately() {
        val a = Any(); val b = Any()
        val before = snap(row(a), row(b, show = false))
        assertFalse(before.collectionSame(snap(row(a), row(b, show = true))))
        val after = snap(row(a), row(b, height = 20, show = false))
        assertTrue(before.collectionSame(after)); assertFalse(before.inputsSame(after))
    }
}
