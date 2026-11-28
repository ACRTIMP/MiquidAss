package com.forgetwolf.miquidass.core.legacy

import org.junit.Assert.*
import org.junit.Test

class Hyper3CapacityTest {
    @Test fun usesViewBottomAndLargestReservedRegion() {
        assertEquals(1100f, Hyper3Capacity.available(2600f, 2600f, 700f, 1800f, 100f, 2400f), 0f)
        assertEquals(900f, Hyper3Capacity.available(2600f, 2600f, 700f, 1800f, 1000f, 2400f), 0f)
        assertEquals(1900f, Hyper3Capacity.available(2600f, 2600f, 700f, null, 0f, null), 0f)
    }

    @Test fun ordinaryRowsUseLockscreenMinimumRatherThanExpandedHeight() {
        val rows = listOf(Hyper3Capacity.Row(600f, 100f, 0f), Hyper3Capacity.Row(500f, 100f, 20f))
        assertEquals(Hyper3Capacity.Result(2, false), Hyper3Capacity.count(rows, 230f, 30f, false, true, -1))
    }

    @Test fun compactPassRetainsOriginalMediaMinimumThreshold() {
        val rows = listOf(Hyper3Capacity.Row(200f, 80f, 0f, true), Hyper3Capacity.Row(200f, 80f, 10f, true))
        assertEquals(Hyper3Capacity.Result(2, true), Hyper3Capacity.count(rows, 180f, 20f, false, true, -1))
        assertEquals(Hyper3Capacity.Result(1, false), Hyper3Capacity.count(rows, 230f, 20f, false, false, -1))
    }

    @Test fun nextRowsGapAndShelfAreIncludedUntilTheLastRow() {
        val rows = List(3) { Hyper3Capacity.Row(100f, 100f, if (it == 0) 0f else 10f) }
        assertEquals(1, Hyper3Capacity.count(rows, 240f, 40f, false, false, -1).count)
        assertEquals(2, Hyper3Capacity.count(rows, 240f, 40f, true, false, -1).count)
        assertEquals(3, Hyper3Capacity.count(rows, 320f, 40f, false, false, -1).count)
    }

    @Test fun respectsResourceMaximumAndDoesNotForceAllNotificationsVisible() {
        val rows = List(5) { Hyper3Capacity.Row(100f, 100f, 0f) }
        assertEquals(2, Hyper3Capacity.count(rows, 1000f, 20f, false, false, 2).count)
        assertEquals(0, Hyper3Capacity.count(rows, 0f, 20f, false, true, -1).count)
    }
}
