package com.forgetwolf.miquidass.hook.cards

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RelativeLayout

/** H3 layout constraints mapped to known H4 trees, without replacing content/RemoteViews. */
internal class H3CardLayoutAdapter(private val state: CardViewState) {
    private fun margin(view: View?, start: Int? = null, top: Int? = null, bottom: Int? = null) {
        if (view == null) return
        state.params(view) { params ->
            if (params is ViewGroup.MarginLayoutParams) {
                start?.let { params.marginStart = it }
                top?.let { params.topMargin = it }; bottom?.let { params.bottomMargin = it }
            }
        }
    }

    fun apply(root: View, conversation: Boolean, d: H3CardDimensions, hasSecondLine: Boolean) {
        val column = root.androidView("notification_headerless_view_column")
        val header = root.androidView("notification_header")
        if (column != null && !conversation) {
            state.edit(root) { it.minimumHeight = d.header }
            val inset = if (hasSecondLine) d.double else d.single
            margin(column, top = inset, bottom = inset)
            margin(root.androidView("notification_headerless_view_row"), start = d.contentStart)
            root.androidView("notification_top_line")?.let { line ->
                state.edit(line) { it.minimumHeight = d.line }
                margin(line, top = 0)
            }
        } else if (!conversation) {
            root.androidView("notification_main_column")?.let { main ->
                margin(main, start = d.contentStart, top = d.contentTop)
                root.androidView("text")?.let { margin(it, top = 0) }
            }
        }
        if (!conversation) {
            root.androidView("alternate_expand_target")?.let { state.params(it) { lp -> lp.width = d.contentStart } }
            listOf("icon", "left_icon").forEach { name -> root.androidView(name)?.let { icon ->
                state.params(icon) { lp ->
                    lp.width = d.icon; lp.height = d.icon
                    if (lp is ViewGroup.MarginLayoutParams) {
                        lp.marginStart = d.start; lp.topMargin = 0; lp.bottomMargin = 0
                    }
                    if (lp is FrameLayout.LayoutParams) lp.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    if (lp is RelativeLayout.LayoutParams) lp.addRule(RelativeLayout.CENTER_VERTICAL)
                }
            } }
        }
        // Conversation's avatar/message geometry is its own layout. Do not shrink avatars
        // or apply the ordinary 52dp column to its 80dp H3 conversation structure.
        header?.let {
            state.params(it) { lp -> lp.height = d.header }
            val topLine = it.androidView("notification_top_line")
            topLine?.let { line ->
                state.params(line) { lp -> lp.height = ViewGroup.LayoutParams.MATCH_PARENT }
                state.edit(line) { v -> v.setPaddingRelative(d.contentStart, v.paddingTop, v.paddingEnd, v.paddingBottom) }
            }
        }
    }
}
