package com.forgetwolf.miquidass.hook.cards

import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.forgetwolf.miquidass.core.legacy.NativeCardRules
import com.forgetwolf.miquidass.hook.compat.HostAccess

/** Adapt the existing H4 button; preserve host tint, click/accessibility and hidden state. */
internal class H3ButtonAdapter(private val access: HostAccess, private val state: CardViewState) {
    fun unsupportedReason(button: View): String? {
        val pill = button.androidView("expand_button_pill") ?: return "missing-pill"
        if (button.androidView("expand_button_icon") !is ImageView) return "missing-arrow"
        if (button.androidView("expand_button_number") == null) return "missing-number"
        val background = pill.background as? LayerDrawable ?: return "background-not-layered"
        val layer = button.resources.getIdentifier("expand_button_pill_colorized_layer", "id", "android")
        if (layer == 0 || background.findDrawableByLayerId(layer) == null) return "missing-colorized-layer"
        if (!state.ownsBackground(pill) && background.constantState == null) return "missing-constant-state"
        return null
    }
    fun apply(button: View, d: H3CardDimensions): Boolean {
        if (unsupportedReason(button) != null) return false
        val pill = button.androidView("expand_button_pill") ?: return false
        val arrow = button.androidView("expand_button_icon") as? ImageView ?: return false
        val number = button.androidView("expand_button_number") ?: return false
        val background = pill.background as? LayerDrawable ?: return false
        val layerId = button.resources.getIdentifier("expand_button_pill_colorized_layer", "id", "android")
        require(layerId != 0 && background.findDrawableByLayerId(layerId) != null)
        // Copy both layers, retaining their state lists. A new plain oval loses tint/number states.
        val copy = if (state.ownsBackground(pill)) background else
            requireNotNull(background.constantState).newDrawable(button.resources).mutate() as LayerDrawable
        for (i in 0 until copy.numberOfLayers) (copy.getDrawable(i) as? GradientDrawable)?.let {
            if (it.cornerRadius != d.button.toFloat()) it.cornerRadius = d.button.toFloat()
        }
        state.background(pill, copy)
        state.edit(pill) {
            it.minimumWidth = 0; it.minimumHeight = d.button
            it.setPaddingRelative(0, 0, 0, 0)
        }
        state.field(button, "mPillDrawable", copy.findDrawableByLayerId(layerId))
        state.edit(button) {
            it.minimumHeight = maxOf(it.minimumHeight, d.header)
            it.setPaddingRelative(it.paddingStart, 0, it.paddingEnd, 0)
        }
        state.params(arrow) { it.size(width = d.button, height = d.button) }
        state.edit(arrow) { it.setPadding(d.arrowPadding, d.arrowPadding, d.arrowPadding, d.arrowPadding) }
        val expanded = access.field(button, "mExpanded") as Boolean
        val count = (access.field(button, "mNumber") as Number).toInt()
        state.edit(number) {
            it.minimumHeight = d.button
            it.setPaddingRelative(d.numberPadding, 0, 0, 0)
        }
        state.visibility(number, if (NativeCardRules.showNumber(expanded, count)) View.VISIBLE else View.GONE)
        val name = if (expanded) "ic_collapse_notification" else "ic_expand_notification"
        val drawableId = button.resources.getIdentifier(name, "drawable", "android")
        require(drawableId != 0) { "Missing retained H3 arrow" }
        state.imageResource(arrow, drawableId)
        tint(button)
        return true
    }

    /** H3's highlighted tint follows displayed number state, not H4's number>1 alone. */
    fun tint(button: View) {
        val show = NativeCardRules.showNumber(access.field(button, "mExpanded") as Boolean,
            (access.field(button, "mNumber") as Number).toInt())
        val prefix = if (show) "mHighlight" else "mDefault"
        val color = (access.field(button, prefix + "PillColor") as Number).toInt()
        val text = (access.field(button, prefix + "TextColor") as Number).toInt()
        val layer = access.nullableField(button, "mPillDrawable") as? android.graphics.drawable.Drawable
        if (color != 0) layer?.setTint(color)
        (button.androidView("expand_button_icon") as? ImageView)?.let { state.tint(it, text) }
        if (text != 0) (button.androidView("expand_button_number") as? TextView)?.let { state.textColor(it, text) }
    }
}
