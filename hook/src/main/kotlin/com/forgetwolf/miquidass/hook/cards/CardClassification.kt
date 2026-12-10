package com.forgetwolf.miquidass.hook.cards

/** H4 NotificationEntry's return predicate, without its mIsDemoted assignment. */
internal object CardClassification {
    private const val STICKY_FLAG = 0x4000 // Inspected H4 NotificationEntry.isStickyAndNotDemoted.
    fun stickyAndNotDemoted(flags: Int, demoted: Boolean): Boolean = flags and STICKY_FLAG != 0 && !demoted
}
