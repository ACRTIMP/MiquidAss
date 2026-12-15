package com.forgetwolf.miquidass.hook.cards

import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Only the optional start indentation; host measurement, total width and layout remain intact. */
internal class CardActionGeometry(
    loader: ClassLoader,
    private val engine: BaseHook,
    private val diagnostics: CardDiagnostics,
    private val eligible: (View) -> Boolean,
) {
    private val type = loader.loadClass("com.android.internal.widget.NotificationActionListLayout")
    private val measure = type.getDeclaredMethod("measureAndGetUsedWidth", Int::class.javaPrimitiveType!!,
        Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!)
    private val extra = type.getDeclaredField("mExtraStartPadding").apply { isAccessible = true }
    private val indent = type.getDeclaredField("mCollapsibleIndentDimen").apply { isAccessible = true }
    private val evenly = type.getDeclaredField("mEvenlyDividedMode").apply { isAccessible = true }
    private val gravity = type.getDeclaredField("mGravity").apply { isAccessible = true }
    private val entries = WeakHashMap<View, Entry>()
    private var installed = false

    init {
        require(measure.returnType == Int::class.javaPrimitiveType && extra.type == Int::class.javaPrimitiveType &&
            indent.type == Int::class.javaPrimitiveType && gravity.type == Int::class.javaPrimitiveType &&
            evenly.type == Boolean::class.javaPrimitiveType) { "unsupported-action-measure-contract" }
    }

    private class Entry(root: View, body: View, val resource: Int) {
        val root = WeakReference(root)
        val body = WeakReference(body)
        var write: CardActionIndentWrite? = null
    }

    fun markInstalled(value: Boolean) { installed = value }

    fun register(plan: H3CardLayoutAdapter.Plan) {
        val root = plan.root
        withdraw(root)
        if (!installed) return
        fun skip(reason: String) = diagnostics.record(root, "action-register", "outcome=skip reason=$reason")
        val body = plan.text ?: return skip("missing-body")
        val list = root.androidView("actions") as? LinearLayout ?: return
        if (!type.isInstance(list)) return skip("action-type")
        val carrier = list.parent as? LinearLayout ?: return skip("carrier")
        val container = root.androidView("actions_container") as? FrameLayout ?: return skip("container")
        val outer = container.parent as? LinearLayout ?: return skip("outer")
        // Base wraps its column in a FrameLayout. BigText and BigPicture use the named outer directly.
        val frame = plan.column?.parent as? FrameLayout
        if (!CardActionParent.matches(plan.template, root, outer, outer.parent, plan.outer, frame?.parent) ||
            outer.orientation != LinearLayout.VERTICAL || carrier.parent !== container ||
            carrier.orientation != LinearLayout.HORIZONTAL || carrier.getChildAt(0) !== list) return skip("action-tree")
        val lp = list.layoutParams as? LinearLayout.LayoutParams ?: return skip("list-lp")
        if (lp.width != 0 || lp.weight != 1f || carrier.layoutParams.width != ViewGroup.LayoutParams.MATCH_PARENT ||
            container.layoutParams.width != ViewGroup.LayoutParams.MATCH_PARENT) return skip("action-width")
        val resource = root.resources.getIdentifier("notification_2025_actions_margin_start", "dimen", "android")
        if (resource == 0) return skip("indent-resource")
        entries[list] = Entry(root, body, resource)
        diagnostics.record(root, "action-register", "outcome=registered template=${plan.template}")
    }

    private fun restore(list: View, entry: Entry) {
        val write = entry.write ?: return
        entry.write = null
        val current = extra.getInt(list)
        val restored = write.restore(current)
        if (current != restored) {
            extra.setInt(list, restored)
            // The next host measure must rebuild mTotalWidth from its own indentation.
            list.forceLayout()
            list.requestLayout()
        }
    }

    fun withdraw(root: View) {
        val selected = entries.entries.filter { it.value.root.get() === root }.map { it.key to it.value }
        selected.forEach { (list, entry) -> entries.remove(list); restore(list, entry) }
    }

    /** Read only known start-aligned parent inputs, never stale layout/screen coordinates. */
    private fun logicalStart(view: View, root: View): Int? {
        var child = view
        var result = 0L
        val direction = root.layoutDirection
        if (!root.isLayoutDirectionResolved) return null
        while (child !== root) {
            val parent = child.parent as? ViewGroup ?: return null
            if (child.layoutDirection != direction || parent.layoutDirection != direction) return null
            val lp = child.layoutParams as? ViewGroup.MarginLayoutParams ?: return null
            when (parent) {
                is FrameLayout -> {
                    val frame = lp as? FrameLayout.LayoutParams ?: return null
                    val horizontal = if (frame.gravity == -1) Gravity.START else frame.gravity
                    val h = Gravity.getAbsoluteGravity(horizontal, direction) and Gravity.HORIZONTAL_GRAVITY_MASK
                    if (h != 0 && h != (if (direction == View.LAYOUT_DIRECTION_RTL) Gravity.RIGHT else Gravity.LEFT)) return null
                }
                is LinearLayout -> {
                    if (parent.orientation == LinearLayout.HORIZONTAL) {
                        if (child !== view || !type.isInstance(child) || parent.getChildAt(0) !== child) return null
                    } else {
                        val linear = lp as? LinearLayout.LayoutParams ?: return null
                        val g = if (linear.gravity == -1) parent.gravity else linear.gravity
                        val h = Gravity.getAbsoluteGravity(g, direction) and Gravity.HORIZONTAL_GRAVITY_MASK
                        if (h != 0 && h != (if (direction == View.LAYOUT_DIRECTION_RTL) Gravity.RIGHT else Gravity.LEFT)) return null
                    }
                }
                else -> return null
            }
            result += parent.paddingStart.toLong() + lp.marginStart
            if (result !in 0..Int.MAX_VALUE.toLong()) return null
            child = parent
        }
        return result.toInt()
    }

    private fun adapt(list: LinearLayout, usedWidth: Int, innerWidth: Int) {
        val entry = entries[list] ?: return
        // This host method has just written a fresh indentation in both return branches.
        entry.write = null
        val root = entry.root.get() ?: return
        val body = entry.body.get() ?: return
        if (!eligible(root) || list.visibility != View.VISIBLE || evenly.getBoolean(list) ||
            indent.getInt(list) != entry.resource ||
            gravity.getInt(list) and Gravity.HORIZONTAL_GRAVITY_MASK != 0) return
        val visible = (0 until list.childCount).map(list::getChildAt).filter { it.visibility != View.GONE }
        if (visible.isEmpty() || visible.any { it.javaClass.name != "android.widget.Button" }) return
        val first = visible.first() as TextView
        val start = if (root.layoutDirection == View.LAYOUT_DIRECTION_RTL) Gravity.RIGHT else Gravity.LEFT
        if (Gravity.getAbsoluteGravity(first.gravity, root.layoutDirection) and Gravity.HORIZONTAL_GRAVITY_MASK != start ||
            first.textAlignment !in listOf(View.TEXT_ALIGNMENT_GRAVITY, View.TEXT_ALIGNMENT_TEXT_START,
                View.TEXT_ALIGNMENT_VIEW_START)) return
        val lp = first.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val bodyStart = logicalStart(body, root) ?: return
        val listStart = logicalStart(list, root) ?: return
        val padding = (body as? TextView)?.compoundPaddingStart ?: return
        if (bodyStart > Int.MAX_VALUE - padding) return
        val target = CardActionIndent.compute(bodyStart + padding, listStart, list.paddingStart,
            lp.marginStart, first.compoundPaddingStart, innerWidth, usedWidth) ?: return
        val host = extra.getInt(list)
        if (host != target) {
            extra.setInt(list, target)
            entry.write = CardActionIndentWrite(host, target)
        }
        diagnostics.record(root, "action-input", "outcome=adapted bodyStart=$bodyStart listStart=$listStart " +
            "hostIndent=$host indent=$target")
    }

    fun install(installation: BaseHook.Installation) = with(installation) {
        after(measure, "action-indent") { chain, original ->
            if (Looper.myLooper() == Looper.getMainLooper()) {
                val list = chain.thisObject as LinearLayout
                try { adapt(list, original as Int, chain.getArg(2) as Int) }
                catch (error: Exception) {
                    entries[list]?.let { restore(list, it) }
                    engine.failure("native-cards.action-measure", error)
                } catch (error: LinkageError) {
                    entries[list]?.let { restore(list, it) }
                    engine.failure("native-cards.action-measure-link", error)
                }
            }
            original
        }
    }

    fun clear() {
        val current = entries.toList()
        entries.clear()
        val cleanup = CardCleanup { name, error -> engine.failure("native-cards.$name", error) }
        current.forEach { (list, entry) -> cleanup.run("action-restore") { restore(list, entry) } }
    }
}
