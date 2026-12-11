package com.forgetwolf.miquidass.hook.cards

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout

/** Finite template plans. No measurement, clipping, image-loading or animation replacement. */
internal class H3CardLayoutAdapter(private val state: CardViewState) {
    data class Plan(
        val root: View, val template: CardTemplate, val column: View?, val row: View?,
        val outer: View?, val text: View?, val picture: View?, val header: View?,
        val line: View, val button: View, val icons: List<View>, val carriers: List<View>,
        val collapsedText: View?, val collapsedTextContainer: View?,
    )

    /** Resolve every required node and parent contract before the first write. */
    fun prepare(root: View, template: CardTemplate): Plan {
        fun required(name: String): View = requireNotNull(root.androidView(name)) { "missing-$name" }
        fun margins(view: View) = require(view.layoutParams is ViewGroup.MarginLayoutParams) {
            "missing-margin-lp:${view.javaClass.simpleName}"
        }
        val button = required("expand_button")
        margins(button)
        val column = when (template) {
            CardTemplate.HEADERLESS -> required("notification_headerless_view_column")
            CardTemplate.PUBLIC_HEADER -> null
            else -> required("notification_main_column")
        }
        column?.let(::margins)
        val collapsedText = if (template == CardTemplate.HEADERLESS) required("text") else null
        val collapsedTextContainer = collapsedText?.let { text ->
            margins(text)
            requireNotNull(text.parent as? View).also { parent ->
                require(parent.javaClass.name == "com.android.internal.widget.NotificationVanishingFrameLayout" &&
                    parent.parent === root.androidView("notification_main_column")) { "unsupported-collapsed-text-parent" }
                margins(parent)
            }
        }
        val row = if (template == CardTemplate.HEADERLESS) required("notification_headerless_view_row") else null
        row?.let(::margins)
        if (template == CardTemplate.HEADERLESS) {
            val touch = required("expand_button_touch_container")
            require(touch is FrameLayout && button.parent === touch && touch.parent === row &&
                column?.parent === row && row?.parent === root && button.layoutParams is FrameLayout.LayoutParams &&
                touch.layoutParams.height == ViewGroup.LayoutParams.MATCH_PARENT &&
                row.layoutParams.height == ViewGroup.LayoutParams.MATCH_PARENT) { "unsupported-collapsed-button-parent" }
        }
        val outer = if (template == CardTemplate.BIG_TEXT || template == CardTemplate.BIG_PICTURE)
            required("notification_main_column_container") else null
        outer?.let(::margins)
        if (outer != null) require(column?.parent === outer) { "unexpected-column-parent" }
        val text = when (template) {
            CardTemplate.BIG_TEXT -> required("big_text")
            CardTemplate.BIG_PICTURE, CardTemplate.EXPANDED -> required("text")
            else -> null
        }
        text?.let(::margins)
        val picture = if (template == CardTemplate.BIG_PICTURE) required("big_picture") else null
        picture?.let {
            margins(it)
            require(it.parent === outer && it.layoutParams is LinearLayout.LayoutParams) { "unexpected-picture-parent" }
        }
        val header = if (template != CardTemplate.HEADERLESS) required("notification_header") else null
        header?.let { require(it is RelativeLayout) { "unsupported-header" }; margins(it) }
        val line = requireNotNull(if (header != null) header.androidView("notification_top_line")
            else root.androidView("notification_top_line")) { "missing-top-line" }
        margins(line)
        if (header != null) require(line.parent === header && button.parent === header &&
            line.layoutParams is RelativeLayout.LayoutParams && button.layoutParams is RelativeLayout.LayoutParams) {
            "unexpected-header-children"
        }
        val icons = listOfNotNull(root.androidView("icon"), root.androidView("left_icon"))
        require(icons.isNotEmpty()) { "missing-icon" }
        icons.forEach {
            margins(it)
            require(it.layoutParams is FrameLayout.LayoutParams || it.layoutParams is RelativeLayout.LayoutParams) {
                "unsupported-icon-parent"
            }
            if (header != null) require(it.parent === header) { "unexpected-header-icon" }
        }
        val carriers = if (template == CardTemplate.PUBLIC_HEADER || template == CardTemplate.HEADERLESS)
            emptyList() else listOfNotNull(root.androidView("actions_container"), root.androidView("smart_reply_container"))
        carriers.forEach {
            margins(it)
            require(it.parent !== column) { "nested-action-carrier" }
        }
        return Plan(root, template, column, row, outer, text, picture, header, line, button, icons, carriers,
            collapsedText, collapsedTextContainer)
    }

    private fun margin(view: View, start: Int? = null, top: Int? = null,
                       bottom: Int? = null, end: Int? = null) =
        state.params(view) { it.margins(start, top, bottom, end) }

    fun apply(p: Plan, d: H3CardDimensions, hasSecondLine: Boolean) {
        val spacing = CardBodySpacing.of(p.template, hasSecondLine, d.contentStart, d.contentTop,
            d.contentMargin, d.textTop, d.single, d.double)
        if (p.template == CardTemplate.HEADERLESS) {
            state.edit(p.root) { it.minimumHeight = d.headerlessMinimum }
            margin(requireNotNull(p.row), start = d.contentStart)
            margin(requireNotNull(p.column), top = spacing.columnTop, bottom = spacing.columnTop)
            state.edit(p.line) { it.minimumHeight = d.line }
            margin(p.line, top = 0)
            margin(requireNotNull(p.collapsedTextContainer), bottom = 0)
            margin(requireNotNull(p.collapsedText), top = 0)
            // H3 material base includes WRAP_CONTENT + END|CENTER_VERTICAL for both
            // line counts. H4's Builder changes the single-line height to MATCH_PARENT;
            // restore the legacy XML contract after binding, not a measured pixel offset.
            state.params(p.button) {
                it.size(height = ViewGroup.LayoutParams.WRAP_CONTENT)
                it.frameGravity(Gravity.END or Gravity.CENTER_VERTICAL)
            }
        } else if (p.template != CardTemplate.PUBLIC_HEADER) {
            p.outer?.let { margin(it, top = spacing.outerTop, bottom = spacing.outerBottom) }
            val column = requireNotNull(p.column)
            margin(column, start = spacing.columnStartMargin, top = spacing.columnTop,
                end = if (p.template == CardTemplate.BIG_PICTURE) d.contentEnd else null)
            spacing.columnStartPadding?.let { start -> state.edit(column) {
                it.setPaddingRelative(start, it.paddingTop, d.contentEnd, it.paddingBottom)
            } }
            margin(requireNotNull(p.text), top = spacing.textTop)
            p.picture?.let { margin(it, start = d.contentStart, end = d.contentEnd) }
            p.carriers.forEach { margin(it, start = d.contentStart, end = d.contentEnd) }
        }
        p.header?.let { header ->
            state.params(header) { it.size(height = d.header) }
            state.params(p.line) {
                it.size(height = ViewGroup.LayoutParams.MATCH_PARENT)
                it.margins(top = 0, bottom = 0)
                it.relativeRule(RelativeLayout.ALIGN_PARENT_TOP, 0)
                it.relativeRule(RelativeLayout.ALIGN_PARENT_BOTTOM, 0)
                it.relativeRule(RelativeLayout.CENTER_VERTICAL)
            }
            state.edit(p.line) { it.setPaddingRelative(d.contentStart, it.paddingTop, it.paddingEnd, it.paddingBottom) }
            state.params(p.button) {
                it.size(height = ViewGroup.LayoutParams.WRAP_CONTENT)
                it.margins(top = 0, bottom = 0)
                it.relativeRule(RelativeLayout.ALIGN_PARENT_TOP, 0)
                it.relativeRule(RelativeLayout.ALIGN_PARENT_BOTTOM, 0)
                it.relativeRule(RelativeLayout.CENTER_VERTICAL)
                it.relativeRule(RelativeLayout.ALIGN_PARENT_END)
            }
        }
        // Button callbacks own only internals. Conversation never enters this geometry plan.
        state.edit(p.button) {
            it.minimumHeight = maxOf(it.minimumHeight, d.header)
            it.setPaddingRelative(it.paddingStart, 0, it.paddingEnd, 0)
        }
        p.root.androidView("alternate_expand_target")?.let { view ->
            state.params(view) { it.size(width = d.contentStart) }
        }
        p.icons.forEach { icon -> state.params(icon) {
            it.size(width = d.icon, height = d.icon)
            it.margins(start = d.start, top = 0, bottom = 0)
            it.frameGravity(Gravity.START or Gravity.CENTER_VERTICAL)
            it.relativeRule(RelativeLayout.ALIGN_PARENT_TOP, 0)
            it.relativeRule(RelativeLayout.ALIGN_PARENT_BOTTOM, 0)
            it.relativeRule(RelativeLayout.CENTER_VERTICAL)
        } }
    }
}
