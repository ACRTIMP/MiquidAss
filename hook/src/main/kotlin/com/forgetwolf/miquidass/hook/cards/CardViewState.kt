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
    private val saved = WeakHashMap<View, MutableMap<String, CardProperty<Any?>>>()
    private data class ImageResource(val id: Int, val drawable: Drawable?, val config: Configuration)
    private val imageResources = WeakHashMap<ImageView, ImageResource>()

    private fun record(view: View, name: String, before: Any?, after: Any?,
                       equal: (Any?, Any?) -> Boolean = { a, b -> a == b }) {
        if (equal(before, after)) return
        val values = saved.getOrPut(view) { mutableMapOf() }
        val property = values[name]
        if (property == null) values[name] = CardProperty(before, after, equal)
        else property.applied(before, after)
    }

    private fun copy(lp: ViewGroup.LayoutParams?): ViewGroup.LayoutParams? = when (lp) {
        null -> null
        is RelativeLayout.LayoutParams -> RelativeLayout.LayoutParams(lp)
        is FrameLayout.LayoutParams -> FrameLayout.LayoutParams(lp)
        is LinearLayout.LayoutParams -> LinearLayout.LayoutParams(lp)
        is ViewGroup.MarginLayoutParams -> ViewGroup.MarginLayoutParams(lp)
        else -> ViewGroup.LayoutParams(lp)
    }
    fun edit(view: View, block: (View) -> Unit) {
        val before = intArrayOf(view.minimumWidth, view.minimumHeight, view.paddingStart,
            view.paddingTop, view.paddingEnd, view.paddingBottom)
        block(view)
        val after = intArrayOf(view.minimumWidth, view.minimumHeight, view.paddingStart,
            view.paddingTop, view.paddingEnd, view.paddingBottom)
        before.indices.forEach { record(view, "edit$it", before[it], after[it]) }
    }
    fun params(view: View, block: (ViewGroup.LayoutParams) -> Unit) {
        val before = copy(view.layoutParams) ?: return
        val after = copy(before) ?: return
        block(after)
        if (sameParams(before, after)) return
        record(view, "params", before, copy(after)) { a, b ->
            a is ViewGroup.LayoutParams && b is ViewGroup.LayoutParams && sameParams(a, b)
        }
        view.layoutParams = after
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
        val before = access.nullableField(view, name).let { if (it is Rect) Rect(it) else it }
        record(view, "field:$name", before, if (value is Rect) Rect(value) else value)
        access.setField(view, name, value)
    }
    fun background(view: View, drawable: Drawable?) {
        record(view, "background", view.background, drawable) { a, b -> a === b }
        view.background = drawable
    }
    fun ownsBackground(view: View): Boolean = saved[view]?.get("background")?.owns(view.background) == true
    fun image(view: ImageView, drawable: Drawable?) {
        imageResources.remove(view)
        record(view, "image", view.drawable, drawable) { a, b -> a === b }
        view.setImageDrawable(drawable)
    }
    fun imageResource(view: ImageView, resourceId: Int) {
        val old = imageResources[view]
        if (old?.id == resourceId && old.drawable === view.drawable && old.config == view.resources.configuration) return
        image(view, view.context.getDrawable(resourceId))
        imageResources[view] = ImageResource(resourceId, view.drawable, Configuration(view.resources.configuration))
    }
    fun visibility(view: View, value: Int) {
        record(view, "visibility", view.visibility, value)
        view.visibility = value
    }
    fun tint(view: ImageView, color: Int) {
        val before = view.colorFilter
        view.setColorFilter(color)
        record(view, "filter", before, view.colorFilter) { a, b -> a === b }
    }
    fun textColor(view: TextView, color: Int) {
        val before = view.textColors
        view.setTextColor(color)
        record(view, "colors", before, view.textColors) { a, b -> a === b }
    }
    /** Capture only the synchronous effects of the module-requested framework operation. */
    fun iconStyle(view: ImageView, operation: () -> Unit) {
        val names = listOf("mOriginalBackground", "mOriginalBackgroundColor", "mOriginalIconColor",
            "mOriginalPadding", "mBackgroundColor", "mIconColor")
        val fields = names.associateWith { access.nullableField(view, it).let { v -> if (v is Rect) Rect(v) else v } }
        val background = view.background
        val drawables = listOfNotNull(view.background, view.drawable,
            fields["mOriginalBackground"] as? Drawable).distinct()
        val filters = drawables.map { it to it.colorFilter }
        try { operation() } finally {
            fields.forEach { (name, before) -> record(view, "field:$name", before,
                access.nullableField(view, name).let { if (it is Rect) Rect(it) else it }) }
            record(view, "background", background, view.background) { a, b -> a === b }
            filters.forEach { (drawable, before) ->
                record(view, "drawable-filter:${System.identityHashCode(drawable)}",
                    DrawableFilter(drawable, before), DrawableFilter(drawable, drawable.colorFilter)) { a, b ->
                    a is DrawableFilter && b is DrawableFilter && a.drawable === b.drawable && a.filter === b.filter
                }
            }
        }
    }
    private data class DrawableFilter(val drawable: Drawable, val filter: ColorFilter?)
    fun restore(view: View) {
        if (view is ImageView) imageResources.remove(view)
        saved.remove(view)?.forEach { (name, property) ->
            when {
                name == "params" -> property.restore(view.layoutParams) { view.layoutParams = copy(it as ViewGroup.LayoutParams) }
                name.startsWith("edit") -> {
                    val index = name.removePrefix("edit").toInt()
                    val current = intArrayOf(view.minimumWidth, view.minimumHeight, view.paddingStart,
                        view.paddingTop, view.paddingEnd, view.paddingBottom)
                    property.restore(current[index]) { old ->
                        current[index] = old as Int
                        when (index) {
                            0 -> view.minimumWidth = current[0]
                            1 -> view.minimumHeight = current[1]
                            else -> view.setPaddingRelative(current[2], current[3], current[4], current[5])
                        }
                    }
                }
                name == "background" -> property.restore(view.background) { view.background = it as Drawable? }
                name == "image" && view is ImageView -> property.restore(view.drawable) { view.setImageDrawable(it as Drawable?) }
                name == "filter" && view is ImageView -> property.restore(view.colorFilter) { view.setColorFilter(it as ColorFilter?) }
                name == "colors" && view is TextView -> property.restore(view.textColors) { view.setTextColor(it as ColorStateList?) }
                name == "visibility" -> property.restore(view.visibility) { view.visibility = it as Int }
                name.startsWith("drawable-filter:") -> {
                    // Read from the exact captured Drawable; never assign an old Drawable to a new view.
                    (property.appliedValue() as? DrawableFilter)?.drawable?.let { drawable ->
                        property.restore(DrawableFilter(drawable, drawable.colorFilter)) { old ->
                            drawable.colorFilter = (old as DrawableFilter).filter
                        }
                    }
                }
                name.startsWith("field:") -> {
                    val field = name.removePrefix("field:")
                    property.restore(access.nullableField(view, field)) { access.setField(view, field, it) }
                }
            }
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) restore(view.getChildAt(i))
    }

}

internal fun View.androidView(name: String): View? {
    val id = resources.getIdentifier(name, "id", "android")
    return if (id == 0) null else findViewById(id)
}
