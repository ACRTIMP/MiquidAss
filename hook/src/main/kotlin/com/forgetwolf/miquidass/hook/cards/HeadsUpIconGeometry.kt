package com.forgetwolf.miquidass.hook.cards

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Standard HUN shares H3 base icon, content-start and alternate touch-area inputs. */
internal class HeadsUpIconGeometry(private val state: CardViewState) {
    data class Plan(val icon: View, val row: View, val alternate: View)

    fun prepare(root: View, role: CardRole, wrapper: String): Plan? {
        if (!HeadsUpIconScope.supports(role, wrapper, root.javaClass.name, root.tag as? String)) return null
        val icon = root.androidView("icon") ?: return null
        if (icon.javaClass.name != "com.android.internal.widget.NotificationRowIconView" ||
            icon.layoutParams !is FrameLayout.LayoutParams) return null
        val base = icon.parent as? FrameLayout ?: return null
        val column = base.parent as? LinearLayout ?: return null
        if (base.tag != "base" || column.orientation != LinearLayout.VERTICAL || column.parent !== root) return null
        val row = base.androidView("notification_headerless_view_row") as? FrameLayout ?: return null
        val alternate = base.androidView("alternate_expand_target") as? FrameLayout ?: return null
        if (row.parent !== base || alternate.parent !== base ||
            row.layoutParams !is FrameLayout.LayoutParams || alternate.layoutParams !is FrameLayout.LayoutParams) return null
        return Plan(icon, row, alternate)
    }

    fun apply(plan: Plan, dimensions: H3CardDimensions) {
        state.params(plan.icon) {
            it.size(width = dimensions.icon, height = dimensions.icon)
            it.margins(start = dimensions.start, end = 0, top = 0, bottom = 0)
            it.frameGravity(Gravity.START or Gravity.CENTER_VERTICAL)
        }
        state.params(plan.row) { it.margins(start = dimensions.contentStart) }
        state.params(plan.alternate) { it.size(width = dimensions.contentStart) }
    }
}

internal object HeadsUpIconScope {
    fun supports(role: CardRole, wrapper: String, rootClass: String, tag: String?): Boolean =
        role == CardRole.HEADS_UP && wrapper == "NotificationTemplateViewWrapper" &&
            rootClass == "android.widget.FrameLayout" && tag == "headsUp"
}
