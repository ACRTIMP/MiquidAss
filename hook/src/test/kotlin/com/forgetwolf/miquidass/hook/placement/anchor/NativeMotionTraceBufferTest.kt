package com.forgetwolf.miquidass.hook.placement.anchor

import org.junit.Assert.*
import org.junit.Test

class NativeMotionTraceBufferTest {
    @Test fun quotaRecoversNextSecondAndCountsSuppressedEvents() {
        val buffer = NativeMotionTraceBuffer(capacity = 8, perSecond = 2)
        assertNotNull(buffer.offer(1000, "first", "P=1602"))
        assertNotNull(buffer.offer(1001, "second", "range=374"))
        assertNull(buffer.offer(1002, "noise", ""))
        assertNull(buffer.offer(1999, "noise", ""))
        val next = buffer.offer(2000, "snapshot", "rangeGap=459")!!
        assertTrue(next.contains("suppressed=2"))
        assertTrue(next.contains("seq=3"))
    }
    @Test fun ringKeepsRecentEvidenceInsteadOfStoppingForLifetime() {
        val buffer = NativeMotionTraceBuffer(capacity = 2, perSecond = 1)
        repeat(500) { assertNotNull(buffer.offer(it * 1000L, "snapshot", "index=$it")) }
        val snapshot = buffer.snapshot()
        assertEquals(2, snapshot.lineSequence().count { it.isNotEmpty() })
        assertTrue(snapshot.contains("index=498"))
        assertTrue(snapshot.contains("index=499"))
        assertFalse(snapshot.contains("index=497"))
    }
}
