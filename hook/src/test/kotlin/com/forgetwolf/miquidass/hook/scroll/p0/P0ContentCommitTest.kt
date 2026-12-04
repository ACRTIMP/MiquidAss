package com.forgetwolf.miquidass.hook.scroll.p0

import org.junit.Assert.*
import org.junit.Test

class P0ContentCommitTest {
    private fun proof(source: Long? = 7, expectedI: Float? = 250f, expectedC: Int? = 969,
                      intrinsic: Float = 250f, content: Int = 969, ambient: Int = 969,
                      notified: Int? = 969, clamp: Int = 1, notifications: Int = 1) =
        P0ContentCommit.verified(7, source, expectedI, expectedC, intrinsic, content, ambient,
            notified, clamp, notifications)

    @Test fun allCurrentRoundSinksMustMatch() { assertTrue(proof()) }
    @Test fun oldOrMissingEvidenceCannotCompleteANewRound() {
        assertFalse(proof(source = 6)); assertFalse(proof(source = null))
    }
    @Test fun vIntrinsicCannotMasqueradeAsCommittedF() {
        assertFalse(proof(intrinsic = 100f))
    }
    @Test fun partialHostContentWritesAreNotACommit() {
        assertFalse(proof(content = 819)); assertFalse(proof(ambient = 819))
    }
    @Test fun notificationAndClampMustActuallyHaveOccurred() {
        assertFalse(proof(notified = null)); assertFalse(proof(notified = 819))
        assertFalse(proof(clamp = 0)); assertFalse(proof(notifications = 0))
    }
    @Test fun noOpCanCompleteOnlyWhenTheActualVFieldsMatch() {
        assertTrue(proof(expectedI = 100f, expectedC = 819, intrinsic = 100f,
            content = 819, ambient = 819, notified = 819))
        assertFalse(proof(expectedI = 100f, expectedC = 819))
    }
    @Test fun missingOrInvalidHeightEvidenceFailsClosed() {
        assertFalse(proof(expectedI = null)); assertFalse(proof(expectedC = null))
        assertFalse(proof(expectedI = Float.NaN)); assertFalse(proof(expectedI = -1f))
        assertFalse(proof(expectedC = -1)); assertFalse(proof(intrinsic = Float.NaN))
    }
}
