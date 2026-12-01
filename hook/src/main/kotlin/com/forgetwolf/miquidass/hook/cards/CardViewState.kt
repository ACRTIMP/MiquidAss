package com.forgetwolf.miquidass.hook.cards

import android.graphics.ColorFilter
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import com.forgetwolf.miquidass.hook.compat.HostAccess
import java.util.WeakHashMap

/** Per-view original values only: values do not retain their weak-map key or parent. */
internal class CardViewState(private val access: HostAccess) {
    private data class Saved(val params: ViewGroup.LayoutParams?, val minWidth: Int, val minHeight: Int,
        val padding: IntArray, var background: Drawable? = null, var image: Drawable? = null, var visibility: Int = 0,
        var backgroundChanged: Boolean = false, var imageChanged: Boolean = false, var visibilityChanged: Boolean = false,
        var filter: ColorFilter? = null, var filterChanged: Boolean = false,
        var colors: ColorStateList? = null, var colorsChanged: Boolean = false,
        var appliedBackground: Drawable? = null, var appliedImage: Drawable? = null,
        var appliedImageResource: Int? = null, var imageConfiguration: Configuration? = null,
        val fields: MutableMap<String, Any?> = mutableMapOf())
    private val saved = WeakHashMap<View, Saved>()

    private fun copy(lp: ViewGroup.LayoutParams?): ViewGroup.LayoutParams? = when (lp) {
        null -> null
        is RelativeLayout.LayoutParams -> RelativeLayout.LayoutParams(lp)
        is FrameLayout.LayoutParams -> FrameLayout.LayoutParams(lp)
        is LinearLayout.LayoutParams -> LinearLayout.LayoutParams(lp)
        is ViewGroup.MarginLayoutParams -> ViewGroup.MarginLayoutParams(lp)
        else -> ViewGroup.LayoutParams(lp)
    }
    private fun remember(view: View): Saved = saved.getOrPut(view) {
        Saved(copy(view.layoutParams), view.minimumWidth, view.minimumHeight,
            intArrayOf(view.paddingStart, view.paddingTop, view.paddingEnd, view.paddingBottom))
    }
    fun edit(view: View, block: (View) -> Unit) { remember(view); block(view) }
    fun params(view: View, block: (ViewGroup.LayoutParams) -> Unit) {
        val params = copy(view.layoutParams) ?: return
        block(params)
        if (sameParams(view.layoutParams, params)) return
        remember(view)
        view.layoutParams = params
    }
    private fun sameParams(a: ViewGroup.LayoutParams?, b: ViewGroup.LayoutParams): Boolean {
        if (a == null || a.javaClass != b.javaClass || a.width != b.width || a.height != b.height) return false
        if (a is ViewGroup.MarginLayoutParams && b is ViewGroup.MarginLayoutParams &&
            (a.leftMargin != b.leftMargin || a.rightMargin != b.rightMargin || a.topMargin != b.topMargin ||
                a.bottomMargin != b.bottomMargin || a.marginStart != b.marginStart || a.marginEnd != b.marginEnd)) return false
        return when {
            a is FrameLayout.LayoutParams && b is FrameLayout.LayoutParams -> a.gravity == b.gravity
            a is LinearLayout.LayoutParams && b is LinearLayout.LayoutParams -> a.gravity == b.gravity && a.weight == b.weight
            a is RelativeLayout.LayoutParams && b is RelativeLayout.LayoutParams -> a.rules.contentEquals(b.rules)
            else -> true
        }
    }
    fun field(view: View, name: String, value: Any?) {
        val state = remember(view)
        if (!state.fields.containsKey(name)) {
            val old = access.nullableField(view, name)
            state.fields[name] = if (old is Rect) Rect(old) else old
        }
        access.setField(view, name, value)
    }
    fun background(view: View, drawable: Drawable?) {
        if (view.background === drawable) return
        val old = remember(view)
        if (!old.backgroundChanged) { old.background = view.background; old.backgroundChanged = true }
        view.background = drawable
        old.appliedBackground = drawable
    }
    fun ownsBackground(view: View): Boolean = saved[view]?.let {
        it.backgroundChanged && it.appliedBackground === view.background
    } == true
    fun image(view: ImageView, drawable: Drawable?) {
        val old = remember(view)
        if (!old.imageChanged) { old.image = view.drawable; old.imageChanged = true }
        view.setImageDrawable(drawable)
        old.appliedImage = drawable
    }
    fun imageResource(view: ImageView, resourceId: Int) {
        val old = saved[view]
        if (old?.appliedImageResource == resourceId && old.appliedImage === view.drawable &&
            old.imageConfiguration == view.resources.configuration) return
        image(view, view.context.getDrawable(resourceId))
        remember(view).apply {
            appliedImageResource = resourceId
            imageConfiguration = Configuration(view.resources.configuration)
        }
    }
    fun visibility(view: View, value: Int) {
        val old = remember(view)
        if (!old.visibilityChanged) { old.visibility = view.visibility; old.visibilityChanged = true }
        view.visibility = value
    }
    fun tint(view: ImageView, color: Int) {
        val old = remember(view)
        if (!old.filterChanged) { old.filter = view.colorFilter; old.filterChanged = true }
        view.setColorFilter(color)
    }
    fun textColor(view: TextView, color: Int) {
        val old = remember(view)
        if (!old.colorsChanged) { old.colors = view.textColors; old.colorsChanged = true }
        view.setTextColor(color)
    }
    fun restore(view: View) {
        saved.remove(view)?.let { old ->
            old.params?.let { view.layoutParams = copy(it) }
            view.minimumWidth = old.minWidth; view.minimumHeight = old.minHeight
            view.setPaddingRelative(old.padding[0], old.padding[1], old.padding[2], old.padding[3])
            if (old.backgroundChanged) view.background = old.background
            if (view is ImageView) {
                if (old.imageChanged) view.setImageDrawable(old.image)
                if (old.filterChanged) view.setColorFilter(old.filter)
            }
            if (old.colorsChanged && view is TextView) view.setTextColor(old.colors)
            if (old.visibilityChanged) view.visibility = old.visibility
            old.fields.forEach { (name, value) -> access.setField(view, name, value) }
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) restore(view.getChildAt(i))
    }
}

internal fun View.androidView(name: String): View? {
    val id = resources.getIdentifier(name, "id", "android")
    return if (id == 0) null else findViewById(id)
}
