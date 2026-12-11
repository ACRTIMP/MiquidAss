package com.forgetwolf.miquidass.hook.cards

/** Root identity only. A matching descendant never turns a heads-up root into a normal card. */
internal enum class CardTemplate(val hiddenHeader: Boolean = false) {
    HEADERLESS, EXPANDED(true), BIG_TEXT(true), BIG_PICTURE(true), CONVERSATION, PUBLIC_HEADER;

    companion object {
        fun resolve(wrapper: String, rootClass: String, tag: String?, excludedSlot: Boolean): CardTemplate? {
            return resolve(wrapper, rootClass, tag,
                if (excludedSlot) CardRole.UNKNOWN else CardRole.PRIVATE_CONTRACTED)
        }

        fun resolve(wrapper: String, rootClass: String, tag: String?, role: CardRole): CardTemplate? {
            if (role == CardRole.PUBLIC_CONTRACTED && wrapper == "NotificationHeaderViewWrapper" &&
                rootClass == "android.view.NotificationHeaderView") return PUBLIC_HEADER
            if (!role.content || tag == "headsUp") return null
            return when (wrapper) {
                "NotificationTemplateViewWrapper" -> when (tag) {
                    "base" -> HEADERLESS
                    "big" -> EXPANDED
                    else -> null
                }
                "NotificationBigTextTemplateViewWrapper" -> if (tag == "bigText") BIG_TEXT else null
                "NotificationBigPictureTemplateViewWrapper" -> if (tag == "bigPicture") BIG_PICTURE else null
                "NotificationConversationTemplateViewWrapper" ->
                    if (rootClass == "com.android.internal.widget.ConversationLayout") CONVERSATION else null
                else -> null // Group/minimized/HUN geometry remains with H4.
            }
        }
    }
}

/** Geometry inputs, never a final row height or a copied host measurement algorithm. */
internal data class CardBodySpacing(
    val outerTop: Int?, val outerBottom: Int?, val columnTop: Int?,
    val columnStartMargin: Int?, val columnStartPadding: Int?, val textTop: Int?,
) {
    companion object {
        fun of(template: CardTemplate, secondLine: Boolean, contentStart: Int, contentTop: Int,
               contentMargin: Int, textTop: Int, single: Int, double: Int): CardBodySpacing = when (template) {
            CardTemplate.HEADERLESS -> CardBodySpacing(null, null, if (secondLine) double else single,
                null, null, null)
            CardTemplate.EXPANDED -> CardBodySpacing(null, null, contentTop, contentStart, null, textTop)
            CardTemplate.BIG_TEXT -> CardBodySpacing(contentTop, contentMargin, 0, 0, contentStart, textTop)
            CardTemplate.BIG_PICTURE -> CardBodySpacing(contentTop, null, 0, contentStart, null, textTop)
            CardTemplate.CONVERSATION, CardTemplate.PUBLIC_HEADER -> CardBodySpacing(null, null, null, null, null, null)
        }
        fun hiddenTranslation(contentMargin: Int, contentTop: Int): Int = contentMargin - contentTop
    }
}
