package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.hook.placement.port.Hyper3GeometryAdapter
import com.forgetwolf.miquidass.hook.placement.port.Hyper3GeometryAdapter.Geometry
import org.junit.Assert.*
import org.junit.Test

class Hyper3GeometryAdapterTest {
    @Test fun scopeIsReadAtEachOperationAndNeverLeaksAcrossOwners() {
        val owner = Any()
        val other = Any()
        var selected: Geometry? = Geometry(719f, 2605f, true)
        val adapter = Hyper3GeometryAdapter { if (it === owner) selected else null }
        assertEquals(719f, adapter.origin(owner)!!, 0f)
        assertEquals(adapter.origin(owner), adapter.target(owner))
        assertTrue(adapter.snapshot(owner)!!.ordinaryKeyguard)
        assertNull(adapter.origin(other))
        assertNull(adapter.snapshot(other))
        selected = null
        assertNull(adapter.target(owner))
        assertTrue(adapter.snapshot(owner)?.ordinaryKeyguard != true)
    }

    @Test fun boundsRefreshAndAodDoNotRequireSyntheticHeight() {
        val owner = Any()
        var selected = Geometry(719.5f, 2605f, true)
        val adapter = Hyper3GeometryAdapter { selected }
        val start = adapter.snapshot(owner)!!
        assertEquals(0, (start.top.toInt() - start.top).toInt())
        selected = Geometry(840f, 2500f, false)
        assertEquals(840f, adapter.target(owner)!!, 0f)
        assertEquals(2500f, adapter.snapshot(owner)!!.bottom, 0f)
        assertTrue(adapter.snapshot(owner)?.ordinaryKeyguard != true)
    }

    @Test fun invalidOrUninitializedGeometryFallsBack() {
        val owner = Any()
        var selected = Geometry(0f, 2605f, true)
        val adapter = Hyper3GeometryAdapter { selected }
        for (invalid in listOf(selected, Geometry(Float.NaN, 2605f, true),
            Geometry(719f, Float.POSITIVE_INFINITY, true), Geometry(719f, 719f, true))) {
            selected = invalid
            assertNull(adapter.snapshot(owner))
            assertNull(adapter.target(owner))
            assertTrue(adapter.snapshot(owner)?.ordinaryKeyguard != true)
        }
    }
}
