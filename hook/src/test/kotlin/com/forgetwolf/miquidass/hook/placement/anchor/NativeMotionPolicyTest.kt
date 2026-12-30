package com.forgetwolf.miquidass.hook.placement.anchor

import org.junit.Assert.*
import org.junit.Test

class NativeMotionPolicyTest {
    private fun geometry(p: Int = 1602, h: Int = 769, range: Int = 1000,
                         padding: Int = p, revision: Long = 1) =
        NativeMotionPolicy.Geometry(p, h, range, padding, revision)

    @Test fun nativeCoordinatesRetainOrdinaryDownwardTravel() {
        val q = NativeMotionPolicy.qualify(geometry())!!
        assertEquals(833, q.restOwn)
        val p = NativeMotionPolicy.listTarget(q, 1, "LIST")!!
        assertEquals(769f, p.origin - p.desiredOwn.toFloat(), 0f)
        assertEquals(833, (p.origin - p.target).toInt())
        assertEquals(0L, NativeMotionPolicy.baselineResidual(q, 833))
        assertEquals(-833L, NativeMotionPolicy.baselineResidual(q, 0))
    }

    @Test fun rangeRatherThanNotificationCountDeterminesGeometryCapacity() {
        assertTrue(NativeMotionPolicy.eligible("LIST", "LIST", true, 1, true))
        assertNotNull(NativeMotionPolicy.qualify(geometry(range = 833)))
        assertNull(NativeMotionPolicy.qualify(geometry(range = 832)))
        assertNull(NativeMotionPolicy.qualify(geometry(range = -1)))
    }

    @Test fun currentNumberAndStackNeverAcquireListTarget() {
        val q = NativeMotionPolicy.qualify(geometry())!!
        for (state in listOf("NUMBER", "STACK")) {
            assertFalse(NativeMotionPolicy.eligible("LIST", state, true, 5, true))
            assertFalse(NativeMotionPolicy.eligible(state, "LIST", true, 5, true))
            assertNull(NativeMotionPolicy.listTarget(q, 1, state))
        }
        // Motion endpoint zero has no state identity: a NUMBER event stays unadapted.
        assertNull(NativeMotionPolicy.listTarget(q, 1, "NUMBER"))
    }

    @Test fun mediaEmptyAndTransitionsRemainHost() {
        assertFalse(NativeMotionPolicy.eligible("LIST", "LIST", false, 5, true))
        assertFalse(NativeMotionPolicy.eligible("LIST", "LIST", true, 0, true))
        assertFalse(NativeMotionPolicy.eligible("LIST", "LIST", true, 5, false))
    }

    @Test fun publicationMustMatchActualPaddingAndUseSameLocalSpace() {
        assertNull(NativeMotionPolicy.qualify(geometry(padding = 769)))
        assertNull(NativeMotionPolicy.qualify(geometry(h = 1603)))
        assertNull(NativeMotionPolicy.qualify(geometry(p = -1)))
        assertNull(NativeMotionPolicy.qualify(geometry(h = -1)))
        // A margin converts root P/H once; both local coordinates translate together.
        val local = NativeMotionPolicy.qualify(geometry(p = 1563, h = 730))!!
        assertEquals(833, local.restOwn)
        assertEquals(730f, NativeMotionPolicy.listTarget(local, 1, "LIST")!!.target, 0f)
    }

    @Test fun changedContentRequiresNewQualifiedRevision() {
        val old = NativeMotionPolicy.qualify(geometry())!!
        assertNull(NativeMotionPolicy.listTarget(old, 2, "LIST"))
        val next = NativeMotionPolicy.qualify(geometry(range = 900, revision = 2))!!
        assertNotNull(NativeMotionPolicy.listTarget(next, 2, "LIST"))
        assertNull(NativeMotionPolicy.qualify(geometry(range = 800, revision = 3)))
        assertNull(NativeMotionPolicy.qualify(geometry(revision = -1)))
    }

    @Test fun exactFloatProtocolRejectsRoundingAtLargeCoordinates() {
        assertNull(NativeMotionPolicy.qualify(geometry(p = 16777217, h = 16777216)))
        assertNull(NativeMotionPolicy.qualify(geometry(p = Int.MAX_VALUE, h = Int.MAX_VALUE)))
        assertNotNull(NativeMotionPolicy.qualify(geometry(p = 16777216, h = 16777214)))
    }

    @Test fun coincidentNativeTargetIsMeasuredAsNoOpRatherThanForcingZeroOwn() {
        val q = NativeMotionPolicy.qualify(geometry(p = 769, h = 769))!!
        assertEquals(0, q.restOwn)
        assertEquals(31L, NativeMotionPolicy.baselineResidual(q, 31))
    }

    @Test fun targetSourceStrategyDoesNotOverrideNumberOrStackEndpoints() {
        fun list(available: Float) = NativeMotionPolicy.isListEndpoint(available, 99.4f, 207.1f, 5, 1202f, 207f)
        assertFalse(list(0f))
        assertFalse(list(99.39f))
        assertFalse(list(99.4f)) // NUMBER threshold passed, but still STACK.
        assertFalse(list(208f)) // ceil(stackHeight) belongs to STACK.
        assertTrue(list(208.01f))
    }

    @Test fun singleNotificationSkipsStackingOnlyAfterNumberThreshold() {
        fun list(available: Float) = NativeMotionPolicy.isListEndpoint(available, 99.4f, 400f, 1, 500f, 500f)
        assertFalse(list(0f))
        assertFalse(list(99.39f))
        assertTrue(list(99.4f))
        assertFalse(NativeMotionPolicy.isListEndpoint(99.4f, 99.4f, 400f, 1, 501f, 500f))
    }

    @Test fun unknownOrInvalidClassifierInputsNeverAuthorizeTargetLift() {
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertFalse(NativeMotionPolicy.isListEndpoint(bad, 99f, 200f, 5, 1202f, 207f))
            assertFalse(NativeMotionPolicy.isListEndpoint(300f, bad, 200f, 5, 1202f, 207f))
            assertFalse(NativeMotionPolicy.isListEndpoint(300f, 99f, bad, 5, 1202f, 207f))
            assertFalse(NativeMotionPolicy.isListEndpoint(300f, 99f, 200f, 5, bad, 207f))
            assertFalse(NativeMotionPolicy.isListEndpoint(300f, 99f, 200f, 5, 1202f, bad))
        }
        assertFalse(NativeMotionPolicy.isListEndpoint(300f, 99f, 200f, 0, 0f, 0f))
        assertFalse(NativeMotionPolicy.isListEndpoint(300f, -1f, 200f, 5, 1202f, 207f))
    }
}
