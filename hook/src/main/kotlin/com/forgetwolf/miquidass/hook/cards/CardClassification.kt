package com.forgetwolf.miquidass.hook.cards

/** Read-only host flag predicates and permission for standard ongoing templates. */
internal object CardClassification {
    private const val STICKY_FLAG = 0x4000 // Inspected H4 NotificationEntry.isStickyAndNotDemoted.
    private const val ONGOING_FLAG = 0x2 // Notification.FLAG_ONGOING_EVENT.
    fun stickyAndNotDemoted(flags: Int, demoted: Boolean): Boolean = flags and STICKY_FLAG != 0 && !demoted

    /** Ongoing/actions describe behavior, not a custom template. Unknown controls remain excluded. */
    fun keepOngoingControl(flags: Int, hasActions: Boolean, standardTemplate: Boolean): Boolean =
        flags and ONGOING_FLAG != 0 && hasActions && !standardTemplate
}

internal fun java.lang.ref.WeakReference<*>?.wrapperName(): String? = this?.get()?.javaClass?.simpleName
