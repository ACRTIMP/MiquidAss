package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class HeadsUpIconScopeTest {
    @Test fun onlyStandardHeadsUpGetsIconGeometry() {
        assertTrue(HeadsUpIconScope.supports(CardRole.HEADS_UP, "NotificationTemplateViewWrapper",
            "android.widget.FrameLayout", "headsUp"))
        for (tag in listOf("base", "big", "compactHUN", "compactMessagingHUN", "conversation")) {
            assertFalse(HeadsUpIconScope.supports(CardRole.HEADS_UP, "NotificationTemplateViewWrapper",
                "android.widget.FrameLayout", tag))
        }
        assertFalse(HeadsUpIconScope.supports(CardRole.PRIVATE_CONTRACTED, "NotificationTemplateViewWrapper",
            "android.widget.FrameLayout", "headsUp"))
        assertFalse(HeadsUpIconScope.supports(CardRole.HEADS_UP, "MiuiNotificationCustomViewWrapper",
            "android.widget.FrameLayout", "headsUp"))
        assertNull(CardTemplate.resolve("NotificationTemplateViewWrapper", "android.widget.FrameLayout",
            "headsUp", CardRole.HEADS_UP))
    }
}
