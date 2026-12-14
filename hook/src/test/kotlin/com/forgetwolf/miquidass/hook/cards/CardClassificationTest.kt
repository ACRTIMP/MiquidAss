package com.forgetwolf.miquidass.hook.cards

import org.junit.Assert.*
import org.junit.Test

class CardClassificationTest {
    @Test fun standardOngoingActionsDoNotImplyCustomGeometry() {
        assertFalse(CardClassification.keepOngoingControl(2, true, true))
        assertTrue(CardClassification.keepOngoingControl(2, true, false))
        assertTrue(CardClassification.keepOngoingControl(2 or 16384, true, false))
    }
    @Test fun nonOngoingOrActionlessNotificationsDoNotAcquireAnOngoingExclusion() {
        assertFalse(CardClassification.keepOngoingControl(16, true, false))
        assertFalse(CardClassification.keepOngoingControl(2, false, false))
    }
    @Test fun onlyKnownStandardRootsRelaxTheOngoingRule() {
        for (wrapper in listOf("NotificationBigTextTemplateViewWrapper", "MiuiNotificationCustomViewWrapper",
            "NotificationConversationTemplateViewWrapper")) {
            val template = CardTemplate.resolve(wrapper, "android.widget.FrameLayout", "bigText", CardRole.PRIVATE_EXPANDED)
            assertEquals(wrapper != "NotificationBigTextTemplateViewWrapper",
                CardClassification.keepOngoingControl(2, true, template != null))
        }
        assertTrue(CardClassification.keepOngoingControl(2, true,
            CardTemplate.resolve("NotificationTemplateViewWrapper", "android.widget.FrameLayout", "headsUp", CardRole.HEADS_UP) != null))
    }
    @Test fun readOnlyPredicateMatchesHostReturnForAllStickyDemotionCombinations() {
        for (sticky in listOf(false, true)) for (demoted in listOf(false, true)) {
            val flags = (if (sticky) 16384 else 0) or 2 // Other notification flags do not decide sticky.
            var hostDemoted = demoted
            if (!sticky && !hostDemoted) hostDemoted = true
            val hostResult = sticky && !hostDemoted
            assertEquals(hostResult, CardClassification.stickyAndNotDemoted(flags, demoted))
        }
    }

    @Test fun ongoingTemplateUsesLiveWrapperClass() {
        class NotificationBigTextTemplateViewWrapper
        val wrapper = NotificationBigTextTemplateViewWrapper()
        val reference = java.lang.ref.WeakReference<Any>(wrapper)
        val name = requireNotNull(reference.wrapperName())
        check(CardTemplate.resolve(name, "android.widget.FrameLayout", "bigText",
            CardRole.PRIVATE_EXPANDED) == CardTemplate.BIG_TEXT)
        reference.clear()
        check(reference.wrapperName() == null)
    }
}
