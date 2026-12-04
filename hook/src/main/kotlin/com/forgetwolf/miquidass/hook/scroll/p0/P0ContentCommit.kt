package com.forgetwolf.miquidass.hook.scroll.p0

/** Current-round sink proof; a non-null budget alone cannot establish a content commit. */
internal object P0ContentCommit {
    fun verified(update: Long, evidenceUpdate: Long?, expectedIntrinsic: Float?, expectedContent: Int?,
                 intrinsic: Float, content: Int, ambientContent: Int, notifiedContent: Int?,
                 clampCalls: Int, notifications: Int): Boolean =
        evidenceUpdate == update && expectedIntrinsic != null && expectedIntrinsic.isFinite() &&
            expectedIntrinsic >= 0f && expectedContent != null && expectedContent >= 0 &&
            intrinsic == expectedIntrinsic && content == expectedContent && ambientContent == expectedContent &&
            notifiedContent == expectedContent && clampCalls > 0 && notifications > 0
}
