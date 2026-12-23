package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class DecoratedCustomScopeTest {
    private val wrapper = "NotificationDecoratedCustomViewWrapper"
    private val frame = "android.widget.FrameLayout"

    @Test fun onlyVerifiedPrivateShellsAreCandidates() {
        for (role in CardRole.entries) for (tag in listOf("base", "big", "headsUp", "bigText", null)) {
            val expected = (role == CardRole.PRIVATE_CONTRACTED && tag == "base") ||
                (role == CardRole.PRIVATE_EXPANDED && tag == "big")
            assertEquals("$role/$tag", expected, DecoratedCustomScope.supports(role, wrapper, frame, tag))
        }
    }

    @Test fun customShellPermissionDoesNotGrantOrdinaryBodyOrButtonPermission() {
        for ((role, tag) in listOf(CardRole.PRIVATE_CONTRACTED to "base", CardRole.PRIVATE_EXPANDED to "big")) {
            assertTrue(DecoratedCustomScope.supports(role, wrapper, frame, tag))
            assertNull(CardTemplate.resolve(wrapper, frame, tag, role))
            assertFalse(CardButtonScope.supports(role, wrapper, frame, tag))
            assertFalse(HeadsUpIconScope.supports(role, wrapper, frame, tag))
        }
    }

    @Test fun otherCustomFamiliesAndRootTypesRemainExcluded() {
        for (other in listOf("NotificationCustomViewWrapper", "MiuiNotificationCustomViewWrapper",
            "MiuiNotificationDecoratedCustomViewWrapper", "NotificationTemplateViewWrapper",
            "NotificationConversationTemplateViewWrapper")) {
            assertFalse(DecoratedCustomScope.supports(CardRole.PRIVATE_CONTRACTED, other, frame, "base"))
            assertFalse(DecoratedCustomScope.supports(CardRole.PRIVATE_EXPANDED, other, frame, "big"))
        }
        assertFalse(DecoratedCustomScope.supports(CardRole.PRIVATE_CONTRACTED, wrapper,
            "com.android.internal.widget.ConversationLayout", "base"))
        assertFalse(DecoratedCustomScope.supports(CardRole.PRIVATE_EXPANDED, wrapper,
            "android.view.NotificationHeaderView", "big"))
    }
}
