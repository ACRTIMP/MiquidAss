package com.forgetwolf.miquidass.hook.cards

/** Caller establishes these roles from actual child/header identity, never from a descendant id. */
internal enum class CardRole(val content: Boolean = false, val contracted: Boolean = false) {
    PRIVATE_CONTRACTED(true, true), PRIVATE_EXPANDED(true),
    PUBLIC_CONTRACTED(true, true), PUBLIC_EXPANDED(true),
    GROUP_HEADER, MINIMIZED_HEADER, HEADS_UP, UNKNOWN;
}

/** Independent permission for known standard button internals; no body/outer geometry permission. */
internal object CardButtonScope {
    fun supports(role: CardRole, wrapper: String, rootClass: String, tag: String?): Boolean = when (role) {
        CardRole.GROUP_HEADER -> wrapper == "NotificationHeaderViewWrapper" &&
            rootClass == "android.view.NotificationHeaderView"
        CardRole.HEADS_UP -> when (tag) {
            "headsUp" -> wrapper == "NotificationTemplateViewWrapper" && rootClass == "android.widget.FrameLayout"
            "conversation" -> wrapper == "NotificationConversationTemplateViewWrapper" &&
                rootClass == "com.android.internal.widget.ConversationLayout"
            "compactHUN" -> wrapper == "NotificationCompactHeadsUpTemplateViewWrapper" && rootClass == "android.widget.FrameLayout"
            "compactMessagingHUN" -> wrapper == "NotificationCompactMessagingTemplateViewWrapper" &&
                rootClass == "com.android.internal.widget.CompactMessagingLayout"
            else -> false
        }
        CardRole.MINIMIZED_HEADER, CardRole.UNKNOWN -> false
        else -> (wrapper == "NotificationConversationTemplateViewWrapper" &&
            rootClass == "com.android.internal.widget.ConversationLayout" && tag == "conversation") ||
            CardTemplate.resolve(wrapper, rootClass, tag, role) != null
    }
}
