package com.forgetwolf.miquidass.hook.cards

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout
import com.forgetwolf.miquidass.hook.compat.HostAccess

/** Permission for the system shell only. Never grants ordinary title/text or HUN permission. */
internal object DecoratedCustomScope {
    fun supports(role: CardRole, wrapper: String, rootClass: String, tag: String?): Boolean =
        wrapper == "NotificationDecoratedCustomViewWrapper" && rootClass == "android.widget.FrameLayout" &&
            ((role == CardRole.PRIVATE_CONTRACTED && tag == "base") ||
                (role == CardRole.PRIVATE_EXPANDED && tag == "big"))
}

/** Standard decorated shell around an opaque app RemoteViews child, including HUN slot fallback. */
internal class DecoratedCustomGeometry(private val access: HostAccess, private val state: CardViewState) {
    data class Plan(val root: View, val icon: View, val leftIcon: View?, val column: View,
                    val row: View?, val carrier: View?, val header: View?, val line: View?,
                    val button: View, val alternate: View)

    fun prepare(owner: Any, root: View, role: CardRole): Plan? {
        if (!DecoratedCustomScope.supports(role, owner.javaClass.simpleName,
                root.javaClass.name, root.tag as? String)) return null
        // The wrapper establishes the actual custom child, not a matching descendant ID.
        val wrapped = access.nullableField(owner, "mWrappedView") as? View ?: return null
        val column = root.androidView("notification_main_column") as? LinearLayout ?: return null
        if (wrapped.parent !== column || column.getChildAt(0) !== wrapped) return null
        val icon = root.androidView("icon") ?: return null
        val button = root.androidView("expand_button") ?: return null
        val alternate = root.androidView("alternate_expand_target") as? FrameLayout ?: return null
        if (icon.javaClass.name != "com.android.internal.widget.NotificationRowIconView" ||
            button.javaClass.name != "com.android.internal.widget.NotificationExpandButton") return null
        if (role == CardRole.PRIVATE_CONTRACTED) {
            val row = root.androidView("notification_headerless_view_row") as? FrameLayout ?: return null
            val carrier = root.androidView("notification_headerless_view_column") as? LinearLayout ?: return null
            val touch = root.androidView("expand_button_touch_container") as? FrameLayout ?: return null
            if (row.parent !== root || carrier.parent !== row || column.parent !== carrier ||
                icon.parent !== root || alternate.parent !== root || button.parent !== touch || touch.parent !== row ||
                row.layoutParams !is FrameLayout.LayoutParams || carrier.layoutParams !is FrameLayout.LayoutParams ||
                column.layoutParams !is LinearLayout.LayoutParams || icon.layoutParams !is FrameLayout.LayoutParams ||
                alternate.layoutParams !is FrameLayout.LayoutParams || button.layoutParams !is FrameLayout.LayoutParams ||
                touch.layoutParams.height != ViewGroup.LayoutParams.MATCH_PARENT ||
                row.layoutParams.height != ViewGroup.LayoutParams.MATCH_PARENT) return null
            return Plan(root, icon, null, column, row, carrier, null, null, button, alternate)
        }
        val header = root.androidView("notification_header") as? RelativeLayout ?: return null
        if (header.javaClass.name != "android.view.NotificationHeaderView") return null
        val frame = header.parent as? FrameLayout ?: return null
        val outer = frame.parent as? LinearLayout ?: return null
        val line = header.androidView("notification_top_line") ?: return null
        val left = header.androidView("left_icon")
        if (outer.parent !== root || column.parent !== frame || icon.parent !== header ||
            button.parent !== header || alternate.parent !== header || line.parent !== header ||
            (left != null && (left.parent !== header || left.layoutParams !is RelativeLayout.LayoutParams)) ||
            header.layoutParams !is FrameLayout.LayoutParams || column.layoutParams !is FrameLayout.LayoutParams ||
            icon.layoutParams !is RelativeLayout.LayoutParams || button.layoutParams !is RelativeLayout.LayoutParams ||
            line.layoutParams !is RelativeLayout.LayoutParams || alternate.layoutParams !is RelativeLayout.LayoutParams) return null
        return Plan(root, icon, left, column, null, null, header, line, button, alternate)
    }

    fun apply(p: Plan, d: H3CardDimensions) {
        if (p.row != null) state.edit(p.root) { it.minimumHeight = d.headerlessMinimum }
        p.row?.let { state.params(it) { lp -> lp.margins(start = d.contentStart) } }
        // H3 buildCustomContentIntoTemplate explicitly uses the two-line vertical margin.
        p.carrier?.let { state.params(it) { lp -> lp.margins(top = d.double, bottom = d.double) } }
        p.header?.let { header ->
            // Retain host end/image budgets and their visibility tags; no fixed text cutoff.
            state.params(p.column) { it.margins(start = d.contentStart, top = d.contentTop) }
            state.params(header) { it.size(height = d.header) }
            val line = requireNotNull(p.line)
            state.params(line) {
                it.size(height = ViewGroup.LayoutParams.MATCH_PARENT)
                it.margins(top = 0, bottom = 0)
                it.relativeRule(RelativeLayout.ALIGN_PARENT_TOP, 0)
                it.relativeRule(RelativeLayout.ALIGN_PARENT_BOTTOM, 0)
                it.relativeRule(RelativeLayout.CENTER_VERTICAL)
            }
            state.edit(line) { it.setPaddingRelative(d.contentStart, it.paddingTop, it.paddingEnd, it.paddingBottom) }
        }
        state.params(p.button) {
            it.size(height = ViewGroup.LayoutParams.WRAP_CONTENT)
            it.margins(top = 0, bottom = 0)
            it.frameGravity(Gravity.END or Gravity.CENTER_VERTICAL)
            it.relativeRule(RelativeLayout.ALIGN_PARENT_TOP, 0)
            it.relativeRule(RelativeLayout.ALIGN_PARENT_BOTTOM, 0)
            it.relativeRule(RelativeLayout.CENTER_VERTICAL)
            it.relativeRule(RelativeLayout.ALIGN_PARENT_END)
        }
        state.edit(p.button) {
            it.minimumHeight = maxOf(it.minimumHeight, d.header)
            it.setPaddingRelative(it.paddingStart, 0, it.paddingEnd, 0)
        }
        state.params(p.alternate) { it.size(width = d.contentStart) }
        listOfNotNull(p.icon, p.leftIcon).forEach { icon -> state.params(icon) {
            it.size(width = d.icon, height = d.icon)
            it.margins(start = d.start, top = 0, bottom = 0)
            it.frameGravity(Gravity.START or Gravity.CENTER_VERTICAL)
            it.relativeRule(RelativeLayout.ALIGN_PARENT_TOP, 0)
            it.relativeRule(RelativeLayout.ALIGN_PARENT_BOTTOM, 0)
            it.relativeRule(RelativeLayout.CENTER_VERTICAL)
        } }
        // Neither the wrapped child nor its descendants are edited or registered here.
    }
}
