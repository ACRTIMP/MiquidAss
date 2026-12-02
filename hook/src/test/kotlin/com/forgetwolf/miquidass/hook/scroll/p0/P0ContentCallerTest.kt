package com.forgetwolf.miquidass.hook.scroll.p0

import org.junit.Assert.*
import org.junit.Test

class P0ContentCallerTest {
    private fun frame(type: String, method: String) = StackTraceElement(type, method, "host", 12)
    private val chain = frame("test.VerifiedChain", "proceed")
    private val update = frame(P0ContentCaller.NSSL, "updateContentHeight")
    private fun decide(vararg trace: StackTraceElement) = P0ContentCaller.check(arrayOf(*trace), setOf("test.VerifiedChain"), null,
        "updateContentHeight", "computeHeight")
    @Test fun directNsslCallWithActualFrameworkBoundaryAndMarkerIsAllowed() {
        val marker = StackTraceElement("unknown.Runtime", "computeHeight", "Dobby", -4)
        assertTrue(decide(chain, marker, update).direct)
        assertTrue(decide(chain, update).direct)
    }
    @Test fun binderCannotBorrowAnOuterUpdateContext() {
        assertFalse(decide(chain, frame("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder", "invoke"), update).direct)
    }
    @Test fun otherMethodsOnSameNsslAreNotDirectUpdateCalls() {
        assertFalse(decide(chain, frame(P0ContentCaller.NSSL, "otherMethod"), update).direct)
    }
    @Test fun unknownIntermediateJavaAndNativeFramesAreNotTransparent() {
        assertFalse(decide(chain, frame("other.module.Callback", "invoke"), update).direct)
        assertFalse(decide(chain, StackTraceElement("unknown.Runtime", "computeHeight", "Dobby", -2), update).direct)
    }
    @Test fun markerRequiresVerifiedBoundaryAndPhysicalAdjacencyAndUniqueness() {
        val marker = StackTraceElement("unknown.Runtime", "computeHeight", "Dobby", -4)
        assertFalse(decide(marker, update).direct)
        assertFalse(decide(chain, marker, frame("kotlin.Wrapper", "invoke"), update).direct)
        assertFalse(decide(chain, marker, marker, update).direct)
        assertFalse(decide(frame("java.Wrapper", "invoke"), marker, update).direct)
    }
    @Test fun missingHostAndWrongMarkerRemainUnverified() {
        assertFalse(decide(chain).direct)
        assertFalse(decide(chain, StackTraceElement("unknown.Runtime", "computeHeight", "Other", -4), update).direct)
    }
}
