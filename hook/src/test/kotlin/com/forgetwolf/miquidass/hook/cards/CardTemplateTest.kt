package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class CardTemplateTest {
    private fun resolve(wrapper: String, tag: String?, excluded: Boolean = false, root: String = "android.widget.FrameLayout") =
        CardTemplate.resolve(wrapper, root, tag, excluded)

    @Test fun templateAndRootMustAgree() {
        assertEquals(CardTemplate.HEADERLESS, resolve("NotificationTemplateViewWrapper", "base"))
        assertEquals(CardTemplate.EXPANDED, resolve("NotificationTemplateViewWrapper", "big"))
        assertEquals(CardTemplate.BIG_TEXT, resolve("NotificationBigTextTemplateViewWrapper", "bigText"))
        assertEquals(CardTemplate.BIG_PICTURE, resolve("NotificationBigPictureTemplateViewWrapper", "bigPicture"))
        assertNull(resolve("NotificationTemplateViewWrapper", "bigText"))
        assertNull(resolve("NotificationBigTextTemplateViewWrapper", "big"))
        assertNull(resolve("NotificationHeaderViewWrapper", null))
    }

    @Test fun dedicatedProgressAndUnknownWrappersNeverBorrowStandardGeometry() {
        assertNull(resolve("NotificationTemplateViewWrapper", "progress"))
        assertNull(resolve("NotificationProgressTemplateViewWrapper", "progress"))
        assertNull(resolve("NotificationProgressTemplateViewWrapper", "base"))
        assertNull(resolve("UnknownTemplateViewWrapper", "big"))
    }

    @Test fun headsUpAndPublicSlotsNeverBorrowNormalGeometry() {
        assertNull(resolve("NotificationTemplateViewWrapper", "headsUp"))
        assertNull(resolve("NotificationTemplateViewWrapper", "base", true))
        assertNull(resolve("NotificationConversationTemplateViewWrapper", "conversation", true,
            "com.android.internal.widget.ConversationLayout"))
    }

    @Test fun conversationDoesNotBorrowStandardHeaderGeometry() {
        val template = resolve("NotificationConversationTemplateViewWrapper", "conversation", false,
            "com.android.internal.widget.ConversationLayout")
        assertNull(template)
    }

    private fun spacing(template: CardTemplate, second: Boolean = false) =
        CardBodySpacing.of(template, second, 91, 83, 11, 19, 29)

    @Test fun bigTextUsesOuterTopAndInnerPaddingAndPreservesHostBottomBudget() {
        val plan = spacing(CardTemplate.BIG_TEXT)
        assertEquals(83, plan.outerTop)
        assertNull(plan.outerBottom)
        assertEquals(0, plan.columnTop)
        assertEquals(0, plan.columnStartMargin)
        assertEquals(91, plan.columnStartPadding)
        assertEquals(11, plan.textTop)
    }

    @Test fun expandedAndPicturePreserveBodyTextSpacingButUseDifferentTopOwners() {
        val expanded = spacing(CardTemplate.EXPANDED)
        val picture = spacing(CardTemplate.BIG_PICTURE)
        assertNull(expanded.outerTop)
        assertEquals(83, expanded.columnTop)
        assertEquals(83, picture.outerTop)
        assertEquals(0, picture.columnTop)
        assertNull(picture.outerBottom)
        assertNull(picture.columnStartPadding)
        assertEquals(91, picture.columnStartMargin)
        assertEquals(11, expanded.textTop)
        assertEquals(11, picture.textTop)
        assertEquals(-46, CardBodySpacing.hiddenTranslation(37, 83))
    }

    @Test fun singleAndDoubleLineInsetsOnlyAffectHeaderless() {
        assertEquals(19, spacing(CardTemplate.HEADERLESS).columnTop)
        assertEquals(29, spacing(CardTemplate.HEADERLESS, true).columnTop)
        for (template in CardTemplate.entries.filter { it != CardTemplate.HEADERLESS })
            assertEquals(spacing(template), spacing(template, true))
    }
}
