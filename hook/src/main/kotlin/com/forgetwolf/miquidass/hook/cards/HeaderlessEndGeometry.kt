package com.forgetwolf.miquidass.hook.cards

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Supplies one missing sibling-width constraint; the host still measures/layouts its own tree. */
internal class HeaderlessEndGeometry(
    loader: ClassLoader,
    private val access: HostAccess,
    private val engine: BaseHook,
    private val diagnostics: CardDiagnostics,
    private val eligible: (View) -> Boolean,
) {
    private val contentType = loader.loadClass("com.android.systemui.statusbar.notification.row.NotificationContentView")
    private val measure = contentType.getDeclaredMethod("onMeasure", Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
    private val extra = loader.loadClass("com.android.systemui.statusbar.notification.row.NotificationContentViewInjectorImpl")
        .getDeclaredMethod("getExtraHeight", loader.loadClass("com.android.systemui.statusbar.notification.row.wrapper.NotificationViewWrapper"))
        .apply { isAccessible = true }
    private val imageMargin = loader.loadClass("com.android.systemui.statusbar.notification.row.wrapper.NotificationTemplateViewWrapperInjectorImpl")
        .getDeclaredMethod("updateViewMarginEnd", ViewGroup::class.java, Boolean::class.javaPrimitiveType!!)
    private val end = CardLayoutParams.Field(CardLayoutParams.Kind.END)
    private val start = CardLayoutParams.Field(CardLayoutParams.Kind.START)
    private val entries = WeakHashMap<View, Entry>()
    private val columns = WeakHashMap<View, WeakReference<View>>()
    var installed = false
        private set

    private class Entry(row: Any, wrapper: Any, main: View) {
        val row = WeakReference(row)
        val wrapper = WeakReference(wrapper)
        val main = WeakReference(main)
        var lp: ViewGroup.MarginLayoutParams? = null
        var margin: HeaderlessEndMarginState? = null
        var disabled = false
        var stamps: List<MeasureStamp> = emptyList()
    }
    private class MeasureStamp(view: View, val affectedBranch: Boolean) {
        val view = WeakReference(view)
        val lp = WeakReference(view.layoutParams)
        val direction = view.layoutDirection
        val visibility = view.visibility
        fun matches(other: MeasureStamp) = view.get() === other.view.get() && lp.get() === other.lp.get() &&
            direction == other.direction && visibility == other.visibility
    }
    private data class Pass(val entry: Entry, val root: View, val touch: View, val predicted: Int)

    fun register(root: View, row: Any, wrapper: Any) {
        if (!installed) return
        withdraw(root)
        val content = root.parent as? View ?: return
        if (!contentType.isInstance(content) || access.nullableField(content, "mContractedChild") !== root ||
            access.nullableField(content, "mContainingNotification") !== row) return
        // wrap()'s after callback precedes setContractedChild publishing its returned
        // wrapper. Register the actual producer; verify publication at measure time.
        val main = root.androidView("notification_main_column") ?: return
        entries[root] = Entry(row, wrapper, main)
        columns[main] = WeakReference(root)
    }

    /** Also called before a host margin writer, while the registration itself remains current. */
    fun beforeHostWrite(root: View) {
        entries[root]?.let { if (restore(it)) it.main.get()?.requestLayout() }
    }

    fun withdraw(root: View) {
        entries.remove(root)?.let {
            it.main.get()?.let(columns::remove)
            if (restore(it)) it.main.get()?.requestLayout()
        }
    }

    /** Invalidate only the affected branch; forceLayout does not schedule another traversal. */
    private fun invalidateMeasurement(main: View, previous: List<MeasureStamp> = emptyList(),
                                      decoratedShell: Boolean? = null) {
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<View, Boolean>())
        val decorated = decoratedShell ?: (columns[main]?.get()?.let { entries[it]?.wrapper?.get()?.javaClass?.simpleName } ==
            "NotificationDecoratedCustomViewWrapper")
        val branches = (if (decorated) listOfNotNull((main as? ViewGroup)?.getChildAt(0)) else
            listOfNotNull(main.androidView("text"), main.androidView("progress"))) +
            previous.filter { it.affectedBranch }.mapNotNull { it.view.get() }
        for (branch in branches) {
            var child: View? = branch
            val path = mutableListOf<View>()
            while (child != null && child !== main) {
                path += child
                child = child.parent as? View
            }
            // A replaced branch may already belong to another tree. Invalidate its own
            // cache, but never walk that unrelated tree on behalf of this registration.
            val affected = if (child === main) path else listOf(branch)
            affected.forEach { if (seen.add(it)) it.forceLayout() }
        }
        var ancestor: View? = main
        while (ancestor != null && !contentType.isInstance(ancestor)) {
            ancestor.forceLayout()
            ancestor = ancestor.parent as? View
        }
    }

    private fun restore(e: Entry, invalidate: Boolean = true): Boolean {
        val main = e.main.get()
        val lp = e.lp
        var changed = false
        if (main != null && lp != null && main.layoutParams === lp) {
            val current = values(lp)
            val restored = e.margin?.restore(current, main.layoutDirection == View.LAYOUT_DIRECTION_RTL) ?: current
            if (restored != current) {
                end.write(lp, restored.end)
                lp.leftMargin = restored.left; lp.rightMargin = restored.right
                changed = true
                if (invalidate) invalidateMeasurement(main, e.stamps,
                    e.wrapper.get()?.javaClass?.simpleName == "NotificationDecoratedCustomViewWrapper")
            }
        }
        e.margin = null
        e.lp = null
        return changed
    }

    private fun values(lp: ViewGroup.MarginLayoutParams) = HeaderlessEndMarginState.Values(
        start.read(lp), end.read(lp), lp.leftMargin, lp.rightMargin)

    private fun params(view: View, direction: Int): ViewGroup.MarginLayoutParams =
        (view.layoutParams as ViewGroup.MarginLayoutParams).also { it.resolveLayoutDirection(direction) }

    private fun childWidth(parent: View, parentSpec: Int, lp: ViewGroup.MarginLayoutParams): Int =
        ViewGroup.getChildMeasureSpec(parentSpec, parent.paddingLeft + parent.paddingRight + lp.leftMargin + lp.rightMargin, lp.width)
    private fun childHeight(parent: View, parentSpec: Int, lp: ViewGroup.MarginLayoutParams): Int =
        ViewGroup.getChildMeasureSpec(parentSpec, parent.paddingTop + parent.paddingBottom + lp.topMargin + lp.bottomMargin, lp.height)

    private fun prepare(content: View, widthSpec: Int): Pass? {
        val root = access.nullableField(content, "mContractedChild") as? View ?: return null
        val e = entries[root] ?: return null
        val main = e.main.get() ?: return null
        val lp = main.layoutParams as? ViewGroup.MarginLayoutParams ?: return null
        val before = values(lp)
        try {
            return prepareEntry(content, widthSpec, root, e)
        } finally {
            // Includes early returns and exceptions after restoration. Compare the final
            // constraint, not the temporary restore/reapply, to keep stable passes cached.
            val decorated = e.wrapper.get()?.javaClass?.simpleName == "NotificationDecoratedCustomViewWrapper"
            val text = if (decorated) null else root.androidView("text")
            val progress = if (decorated) null else root.androidView("progress")
            val views = listOfNotNull(root, root.androidView("notification_headerless_view_row"),
                root.androidView("notification_headerless_view_column"), main, text,
                text?.parent as? View, progress,
                root.androidView("expand_button_touch_container"), root.androidView("expand_button"))
            val stamps = views.map { MeasureStamp(it, it === text || it === progress || it === text?.parent) }
            val previous = e.stamps
            val branchChanged = previous.size != stamps.size || previous.indices.any { !previous[it].matches(stamps[it]) }
            if ((main.layoutParams === lp && values(lp) != before) || branchChanged)
                invalidateMeasurement(main, previous)
            e.stamps = stamps
        }
    }

    private fun prepareEntry(content: View, widthSpec: Int, root: View, e: Entry): Pass? {
        // Direct field restoration inside measure: no setLayoutParams/requestLayout feedback loop.
        restore(e, invalidate = false)
        if (e.disabled) return null
        if (!eligible(root) || root.parent !== content || access.nullableField(content, "mContainingNotification") !== e.row.get() ||
            access.nullableField(content, "mContractedWrapper") !== e.wrapper.get()) return null
        require(View.MeasureSpec.getMode(widthSpec) == View.MeasureSpec.EXACTLY) { "end-width-not-exact" }
        require(root.javaClass == FrameLayout::class.java && root.tag == "base" && root.foreground == null) { "end-root-contract" }
        val row = root.androidView("notification_headerless_view_row") as FrameLayout
        val column = root.androidView("notification_headerless_view_column") as LinearLayout
        val main = requireNotNull(e.main.get()) as LinearLayout
        val decorated = e.wrapper.get()?.javaClass?.simpleName == "NotificationDecoratedCustomViewWrapper"
        if (decorated) {
            val wrapped = access.nullableField(requireNotNull(e.wrapper.get()), "mWrappedView") as? View ?: return null
            if (wrapped.parent !== main || main.getChildAt(0) !== wrapped) return null
        }
        val text = if (decorated) null else root.androidView("text") as? TextView
        val activeText = text?.takeIf { it.visibility != View.GONE }
        val carrier = activeText?.parent as? FrameLayout
        val progress = if (decorated) null else root.androidView("progress")?.takeIf { it.visibility != View.GONE }
        if (!decorated && activeText == null && progress == null) return null
        val touch = root.androidView("expand_button_touch_container") as FrameLayout
        val button = root.androidView("expand_button") as FrameLayout
        require(row.javaClass == FrameLayout::class.java && touch.javaClass == FrameLayout::class.java &&
            row.parent === root && column.parent === row && main.parent === column &&
            (activeText == null || (carrier != null && carrier.parent === main &&
                carrier.javaClass.name == "com.android.internal.widget.NotificationVanishingFrameLayout")) &&
            (progress == null || (progress is ProgressBar && progress.parent === main)) &&
            touch.parent === row && button.parent === touch && row.foreground == null && touch.foreground == null &&
            button.javaClass.name == "com.android.internal.widget.NotificationExpandButton" &&
            column.orientation == LinearLayout.VERTICAL && main.orientation == LinearLayout.VERTICAL) { "end-parent-contract" }
        val direction = content.layoutDirection
        // Do not guess inheritance for roots that opt into a different direction.
        if (listOfNotNull(root, row, column, main, carrier, touch, button, activeText, progress).any { it.layoutDirection != direction }) return null
        val rootLp = params(root, direction)
        val rowLp = params(row, direction)
        val colLp = params(column, direction)
        val mainLp = params(main, direction)
        val carrierLp = carrier?.let { params(it, direction) }
        val textLp = activeText?.let { params(it, direction) }
        val progressLp = progress?.let { params(it, direction) }
        val touchLp = params(touch, direction)
        require(rootLp.javaClass == FrameLayout.LayoutParams::class.java && rowLp.javaClass == FrameLayout.LayoutParams::class.java &&
            colLp.javaClass == FrameLayout.LayoutParams::class.java && mainLp.javaClass == LinearLayout.LayoutParams::class.java &&
            (activeText == null || (carrierLp?.javaClass == LinearLayout.LayoutParams::class.java &&
                textLp?.javaClass == FrameLayout.LayoutParams::class.java)) &&
            (progress == null || (progressLp?.javaClass == LinearLayout.LayoutParams::class.java &&
                progressLp.width == ViewGroup.LayoutParams.MATCH_PARENT)) &&
            touchLp.javaClass == FrameLayout.LayoutParams::class.java &&
            rootLp.width == ViewGroup.LayoutParams.MATCH_PARENT && rootLp.height == ViewGroup.LayoutParams.WRAP_CONTENT &&
            rowLp.width == ViewGroup.LayoutParams.MATCH_PARENT && rowLp.height == ViewGroup.LayoutParams.MATCH_PARENT &&
            touchLp.width == ViewGroup.LayoutParams.WRAP_CONTENT && touchLp.height == ViewGroup.LayoutParams.MATCH_PARENT &&
            colLp.width == ViewGroup.LayoutParams.MATCH_PARENT && mainLp.width == ViewGroup.LayoutParams.MATCH_PARENT) { "end-lp-contract" }
        val rootWidth = childWidth(content, widthSpec, rootLp)
        val rowWidth = childWidth(root, rootWidth, rowLp)
        require(View.MeasureSpec.getMode(rowWidth) == View.MeasureSpec.EXACTLY) { "end-row-width-not-exact" }
        val injector = access.field(content, "mInjector")
        // This host predicate also includes standard high-priority channels. It is a
        // height policy, not a template classifier; retain the host's actual branch.
        val initial = if (access.call(injector, "isCustomView") == true) {
            View.MeasureSpec.makeMeasureSpec(Int.MAX_VALUE, View.MeasureSpec.AT_MOST)
        } else {
            val extraHeight = (extra.invoke(injector, requireNotNull(e.wrapper.get())) as Number).toInt()
            val small = (access.field(content, "mSmallHeight") as Number).toInt()
            val heightLimit = small.toLong() + extraHeight
            require(small > 0 && extraHeight >= 0 && heightLimit <= 0x3fffffff) { "end-height-inputs" }
            View.MeasureSpec.makeMeasureSpec(heightLimit.toInt(), View.MeasureSpec.AT_MOST)
        }
        // Same initial ordinary contracted bound as H4 NCV. Height fallback may remeasure
        // the host root later; after() verifies its final touch width against this preview.
        val rootHeight = childHeight(content, initial, rootLp)
        val rowHeight = childHeight(root, rootHeight, rowLp)
        val touchWidth = childWidth(row, rowWidth, touchLp)
        val touchHeight = childHeight(row, rowHeight, touchLp)
        if (touch.visibility != View.GONE) touch.measure(touchWidth, touchHeight)
        val predicted = if (touch.visibility == View.GONE) 0 else touch.measuredWidth
        val reserve = if (touch.visibility == View.GONE) 0L else predicted.toLong() + touchLp.marginStart + touchLp.marginEnd
        require(reserve in 0..Int.MAX_VALUE.toLong()) { "end-button-space" }
        val commonInner = colLp.marginEnd.toLong() + column.paddingEnd + main.paddingEnd
        val commonMaximum = View.MeasureSpec.getSize(rowWidth).toLong() - row.paddingStart - row.paddingEnd -
            colLp.marginStart - colLp.marginEnd - column.paddingStart - column.paddingEnd - mainLp.marginStart -
            main.paddingStart - main.paddingEnd - 1 // At least one pixel of content in every active branch.
        val branches = mutableListOf<HeaderlessEndPolicy.Branch>()
        if (activeText != null) {
            requireNotNull(carrier); requireNotNull(carrierLp); requireNotNull(textLp)
            branches += HeaderlessEndPolicy.Branch(
                commonInner + carrierLp.marginEnd + carrier.paddingEnd + textLp.marginEnd + activeText.paddingEnd,
                commonMaximum - carrierLp.marginStart - carrierLp.marginEnd - carrier.paddingStart - carrier.paddingEnd -
                    textLp.marginStart - textLp.marginEnd - activeText.paddingStart - activeText.paddingEnd)
        }
        if (progress != null) {
            requireNotNull(progressLp)
            branches += HeaderlessEndPolicy.Branch(
                commonInner + progressLp.marginEnd + progress.paddingEnd,
                commonMaximum - progressLp.marginStart - progressLp.marginEnd - progress.paddingStart - progress.paddingEnd)
        }
        val hostEnd = mainLp.marginEnd
        // Decorated content owns all inner layout. Reserve the actual system button
        // at the shell column only, without inspecting app IDs or compensating its padding.
        val replacement = if (decorated) {
            val value = maxOf(H3CardDimensions.read(root.context).contentMargin.toLong(),
                reserve - colLp.marginEnd - column.paddingEnd)
            require(value in 0..commonMaximum) { "decorated-end-no-body-width" }
            value.toInt()
        } else HeaderlessEndPolicy.margin(hostEnd, reserve.toInt(), branches)
            ?: error("end-no-valid-body-width")
        if (replacement != hostEnd) {
            val before = values(mainLp)
            // END is the constraint; retain physical margins too so an undefined relative
            // baseline can be restored after Android resolves LTR/RTL.
            e.lp = mainLp
            end.write(mainLp, replacement)
            mainLp.resolveLayoutDirection(direction)
            e.margin = HeaderlessEndMarginState(before, values(mainLp), direction == View.LAYOUT_DIRECTION_RTL)
        }
        diagnostics.record(root, "end-measure", "host=$hostEnd end=$replacement touch=$predicted reserve=$reserve " +
            "branches=$branches width=${View.MeasureSpec.getSize(rowWidth)} rtl=${direction == View.LAYOUT_DIRECTION_RTL}")
        return Pass(e, root, touch, predicted)
    }

    private fun failed(content: View, error: Throwable) {
        try {
            (access.nullableField(content, "mContractedChild") as? View)?.let { root ->
                entries[root]?.let { restore(it) }
                diagnostics.record(root, "fallback", "stage=end-measure error=${error.javaClass.simpleName}")
            }
        } finally { engine.failure("native-cards.end-measure", error) }
    }

    fun install(into: BaseHook.Installation) = with(into) {
        scopedArguments(measure, "headerless-end-measure", { chain ->
            val content = chain.thisObject as View
            val pass = if (Looper.myLooper() != Looper.getMainLooper()) null else try {
                prepare(content, chain.getArg(0) as Int)
            } catch (error: Exception) {
                failed(content, error)
                null
            } catch (error: LinkageError) {
                failed(content, error)
                null
            }
            BaseHook.ArgumentScope(null, pass)
        }, { chain, pass, completed ->
            val actual = pass?.let { if (it.touch.visibility == View.GONE) 0 else it.touch.measuredWidth }
            if (pass != null && entries[pass.root] === pass.entry && (!completed || actual != pass.predicted)) {
                restore(pass.entry)
                pass.entry.disabled = true // Retry only after a real content rebind, not each frame.
                pass.root.forceLayout()
                (chain.thisObject as View).requestLayout()
                diagnostics.record(pass.root, "fallback", "stage=end-measure outcome=withdrawn reason=host-width-mismatch " +
                    "predicted=${pass.predicted} actual=$actual completed=$completed")
            }
        })
        observe(imageMargin, "headerless-image-margin") { chain, phase ->
            if (phase == "before" && Looper.myLooper() == Looper.getMainLooper())
                (chain.getArg(0) as? View)?.let { columns[it]?.get()?.let(::beforeHostWrite) }
        }
    }

    fun markInstalled(value: Boolean) { installed = value }
    fun clear() { entries.keys.toList().forEach(::withdraw); columns.clear() }
}
