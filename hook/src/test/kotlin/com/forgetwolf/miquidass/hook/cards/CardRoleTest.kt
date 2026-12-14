package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class CardRoleTest {
    private val header = "android.view.NotificationHeaderView"
    private fun template(role: CardRole, wrapper: String = "NotificationHeaderViewWrapper", root: String = header,
                         tag: String? = null) = CardTemplate.resolve(wrapper, root, tag, role)

    @Test fun standardPublicHeaderIsNotAGroupHeader() {
        assertEquals(CardTemplate.PUBLIC_HEADER, template(CardRole.PUBLIC_CONTRACTED))
        assertNull(template(CardRole.GROUP_HEADER))
        assertNull(template(CardRole.MINIMIZED_HEADER))
        assertNull(template(CardRole.PUBLIC_EXPANDED))
        assertFalse(CardTemplate.PUBLIC_HEADER.hiddenHeader)
    }

    @Test fun publicVersionUsesItsActualTemplateRatherThanPublicHeaderAssumption() {
        assertEquals(CardTemplate.HEADERLESS, template(CardRole.PUBLIC_CONTRACTED,
            "NotificationTemplateViewWrapper", "android.widget.FrameLayout", "base"))
        assertNull(template(CardRole.PUBLIC_CONTRACTED, "NotificationCustomViewWrapper", "android.widget.FrameLayout"))
    }

    @Test fun groupButtonDoesNotGrantGroupGeometry() {
        assertTrue(CardButtonScope.supports(CardRole.GROUP_HEADER, "NotificationHeaderViewWrapper", header, null))
        assertNull(template(CardRole.GROUP_HEADER))
        assertFalse(CardButtonScope.supports(CardRole.MINIMIZED_HEADER, "NotificationHeaderViewWrapper", header, null))
    }

    @Test fun customTemplatesNeverGainStandardGeometryOrButtonPermission() {
        val wrappers = listOf("NotificationCustomViewWrapper", "NotificationDecoratedCustomViewWrapper",
            "MiuiNotificationCustomViewWrapper", "MiuiNotificationDecoratedCustomViewWrapper")
        for (wrapper in wrappers) for (role in CardRole.entries) for (tag in listOf("base", "bigText", "headsUp", null)) {
            assertNull(template(role, wrapper, "android.widget.FrameLayout", tag))
            assertFalse(CardButtonScope.supports(role, wrapper, "android.widget.FrameLayout", tag))
        }
    }

    @Test fun hunButtonsMatchTheirExactRootsWithoutNormalBodyPermission() {
        val pairs = listOf(
            Triple("NotificationTemplateViewWrapper", "android.widget.FrameLayout", "headsUp"),
            Triple("NotificationConversationTemplateViewWrapper", "com.android.internal.widget.ConversationLayout", "conversation"),
            Triple("NotificationCompactHeadsUpTemplateViewWrapper", "android.widget.FrameLayout", "compactHUN"),
            Triple("NotificationCompactMessagingTemplateViewWrapper", "com.android.internal.widget.CompactMessagingLayout", "compactMessagingHUN"))
        for ((wrapper, root, tag) in pairs) {
            assertTrue(CardButtonScope.supports(CardRole.HEADS_UP, wrapper, root, tag))
            assertNull(template(CardRole.HEADS_UP, wrapper, root, tag))
            assertFalse(CardButtonScope.supports(CardRole.UNKNOWN, wrapper, root, tag))
        }
        assertFalse(CardButtonScope.supports(CardRole.HEADS_UP, "NotificationTemplateViewWrapper", header, "headsUp"))
        assertFalse(CardButtonScope.supports(CardRole.HEADS_UP, "NotificationTemplateViewWrapper", "android.widget.FrameLayout", "compactHUN"))
    }

    @Test fun publicHeaderHasNoBodyOrHiddenSpacing() {
        assertEquals(CardBodySpacing(null, null, null, null, null, null),
            CardBodySpacing.of(CardTemplate.PUBLIC_HEADER, true, 91, 83, 11, 19, 29))
    }

    @Test fun conversationButtonsDoNotGrantStandardHeaderGeometry() {
        val wrapper = "NotificationConversationTemplateViewWrapper"
        val root = "com.android.internal.widget.ConversationLayout"
        for (role in listOf(CardRole.PRIVATE_CONTRACTED, CardRole.PRIVATE_EXPANDED,
            CardRole.PUBLIC_CONTRACTED, CardRole.PUBLIC_EXPANDED)) {
            assertNull(template(role, wrapper, root, "conversation"))
            assertTrue(CardButtonScope.supports(role, wrapper, root, "conversation"))
        }
        assertFalse(CardButtonScope.supports(CardRole.PRIVATE_CONTRACTED, wrapper, header, "conversation"))
        assertFalse(CardButtonScope.supports(CardRole.PRIVATE_CONTRACTED, wrapper, root, "compactMessagingHUN"))
        assertTrue(CardButtonScope.supports(CardRole.HEADS_UP, wrapper, root, "conversation"))
        assertNull(template(CardRole.HEADS_UP, wrapper, root, "conversation"))
        assertFalse(CardButtonScope.supports(CardRole.HEADS_UP, wrapper, header, "conversation"))
        assertFalse(CardButtonScope.supports(CardRole.HEADS_UP, wrapper, root, "messaging"))
    }
}
