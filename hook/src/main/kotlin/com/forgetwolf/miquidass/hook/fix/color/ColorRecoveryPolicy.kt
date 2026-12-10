package com.forgetwolf.miquidass.hook.fix.color

/** Deliberately excludes unknown/new wrapper types and special card protocols. */
internal object ColorRecoveryPolicy {
    private val standardWrappers = setOf(
        "NotificationTemplateViewWrapper", "NotificationBigTextTemplateViewWrapper",
        "NotificationBigPictureTemplateViewWrapper", "NotificationMessagingTemplateViewWrapper",
        "NotificationConversationTemplateViewWrapper",
    )

    fun standardWrapper(name: String) = name in standardWrappers

    fun permits(fullAod: Boolean?, dark: Boolean?, glass: Boolean?, google: Boolean?, entering: Boolean): Boolean =
        fullAod == entering && dark == false && glass == false && google == true
}
