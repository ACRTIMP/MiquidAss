package com.forgetwolf.miquidass.hook.cards

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** H3's standard HUN embeds the same base icon resources as a normal card. */
internal class HeadsUpIconGeometry(private val state: CardViewState) {
    fun prepare(root: View, role: CardRole, wrapper: String): View? {
        if (!HeadsUpIconScope.supports(role, wrapper, root.javaClass.name, root.tag as? String)) return null
        val icon = root.androidView("icon") ?: return null
        if (icon.javaClass.name != "com.android.internal.widget.NotificationRowIconView" ||
            icon.layoutParams !is FrameLayout.LayoutParams) return null
        val base = icon.parent as? FrameLayout ?: return null
        val column = base.parent as? LinearLayout ?: return null
        if (base.tag != "base" || column.orientation != LinearLayout.VERTICAL || column.parent !== root) return null
        return icon
    }

    fun apply(icon: View, dimensions: H3CardDimensions) {
        state.params(icon) {
            it.size(width = dimensions.icon, height = dimensions.icon)
            it.margins(start = dimensions.start, end = 0, top = 0, bottom = 0)
            it.frameGravity(Gravity.START or Gravity.CENTER_VERTICAL)
        }
    }
}

internal object HeadsUpIconScope {
    fun supports(role: CardRole, wrapper: String, rootClass: String, tag: String?): Boolean =
        role == CardRole.HEADS_UP && wrapper == "NotificationTemplateViewWrapper" &&
            rootClass == "android.widget.FrameLayout" && tag == "headsUp"
}
