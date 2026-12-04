package com.forgetwolf.miquidass.hook.scroll.expand

import android.util.Log
import android.view.MotionEvent
import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.placement.port.KeyguardPlacementOwner
import com.forgetwolf.miquidass.hook.placement.port.KeyguardPlacementScope
import java.util.IdentityHashMap

/**
 * Explicit arrow expansion only. One host completion callback, one scoped native scrollTo.
 *
 * Paused 2026-12-04: not installed by ModuleEntry. With the module disabled, HyperOS 4 keyguard
 * does not scroll after expanding a row, so this post-expand scroll is non-native. Kept for a
 * future, separately approved approach; see docs/scrollanime.md.
 */
internal class ExpandVisibilityHook(private val engine: BaseHook,
                                    private val owner: (Any) -> KeyguardPlacementOwner?) {
    private val access = HostAccess()
    private val scope = KeyguardPlacementScope(access)
    private val pending = IdentityHashMap<Any, Intent>()
    private val scrolling = ThreadLocal<Scroll?>()
    private var sequence = 0L
    private var reports = 0
    private class Click(val row: View, val parent: View?, val selected: KeyguardPlacementOwner,
                        val expanded: Boolean, val own: Int)
    private class Intent(val id: Long, val click: Click) {
        lateinit var callback: HostCompletionCallback
        lateinit var detach: View.OnAttachStateChangeListener
    }
    private class Scroll(val stack: Any, val row: View, val target: Int, var used: Boolean = false)

    private fun report(intent: Intent?, result: String) {
        if (reports >= 48) return
        reports++
        Log.i("MiquidAssExpand", "expand ev=${intent?.id ?: 0} " +
            "owner=${intent?.click?.selected?.stack?.let(System::identityHashCode) ?: 0} $result")
        if (reports == 48) Log.i("MiquidAssExpand", "expand capture-limit=48")
    }
    private fun number(obj: Any, method: String) = (access.call(obj, method) as Number).toInt()
    private fun parent(row: View) = access.nullableField(row, "mNotificationParent") as? View
    private fun expanded(row: View): Boolean = if (access.field(row, "mIsSummaryWithChildren") == true)
        access.field(row, "mChildrenExpanded") == true else access.call(row, "isExpanded\$1") == true
    private fun stack(row: View): View? {
        var view: View? = row
        while (view != null) {
            if (owner(view) != null) return view
            view = view.parent as? View
        }
        return null
    }
    private fun reject(selected: KeyguardPlacementOwner, row: View): String? {
        if (!selected.stillSelected()) return "owner-changed"
        scope.rejection(selected)?.let { return it }
        if (!row.isAttachedToWindow || stack(row) !== selected.stack) return "target-detached"
        if (access.call(row, "shouldShowPublic") == true || access.call(row, "isHeadsUpState") == true ||
            access.call(row, "isPromotedOngoing") == true) return "special-row"
        val entry = access.call(row, "getEntry")
        if (access.field(access.field(entry, "mSbn"), "mIsFocusNotification") == true) return "focus"
        val layout = selected.stack
        if (access.field(layout, "mIsBeingDragged") != false ||
            access.field(layout, "mExpandingNotification") != false) return "user-motion"
        val ambient = access.field(layout, "mAmbientState")
        if (access.number(ambient, "mOverExpansion") != 0f ||
            access.number(layout, "mExtraTopInsetForFullShadeTransition") != 0f) return "extra-offset"
        return null
    }
    private fun unlink(intent: Intent, executing: Boolean) {
        pending.remove(intent.click.selected.stack)
        if (!executing) intent.callback.cancel()
        intent.click.row.removeOnAttachStateChangeListener(intent.detach)
    }
    private fun cancel(stack: Any, reason: String) {
        pending[stack]?.let { unlink(it, false); report(it, "cancel=$reason") }
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        val rowType = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow")
        val clickType = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow\$1")
        val layoutType = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
        val expandable = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableView")
        val ambientType = loader.loadClass("com.android.systemui.statusbar.notification.stack.AmbientState")
        val algorithmType = loader.loadClass("com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm")
        val integer = Int::class.javaPrimitiveType!!
        val boolean = Boolean::class.javaPrimitiveType!!
        val clickMethod = clickType.getDeclaredMethod("onClick", View::class.java)
        val targetMethod = layoutType.getDeclaredMethod("targetScrollForView", expandable, integer)
        val scrollTo = layoutType.getDeclaredMethod("scrollTo", View::class.java).apply { isAccessible = true }
        val linear = layoutType.getDeclaredMethod("getPositionInLinearLayout", View::class.java, boolean).apply { isAccessible = true }
        val scrim = algorithmType.getDeclaredMethod("getScrimTopPaddingOrZero", ambientType).apply { isAccessible = true }
        val completion = layoutType.getDeclaredField("mAnimationFinishedRunnables").apply { isAccessible = true }
        // Verify actual host contracts before any interceptor is installed, not on the first click.
        check(MutableCollection::class.java.isAssignableFrom(completion.type)) {
            "Unsupported completion container: ${completion.type.name}"
        }
        check(rowType.getField("mNotificationParent").type == rowType)
        check(clickType.getDeclaredField("this\$0").type == rowType)
        listOf("shouldShowPublic", "isHeadsUpState", "isPromotedOngoing", "isExpanded\$1").forEach {
            check(rowType.getMethod(it).returnType == boolean) { "Unexpected row method $it" }
        }
        listOf("mIsSummaryWithChildren", "mChildrenExpanded").forEach {
            check(rowType.getField(it).type == boolean) { "Unexpected row field $it" }
        }
        listOf("mIsBeingDragged", "mExpandingNotification").forEach {
            check(layoutType.getField(it).type == boolean) { "Unexpected layout field $it" }
        }
        check(layoutType.getField("mExtraTopInsetForFullShadeTransition").type == Float::class.javaPrimitiveType)
        check(layoutType.getField("mAmbientState").type == ambientType)
        check(ambientType.getField("mOverExpansion").type == Float::class.javaPrimitiveType)
        val entryType = rowType.getMethod("getEntry").returnType
        val sbnType = entryType.getField("mSbn").type
        check(sbnType.getField("mIsFocusNotification").type == boolean)
        check(rowType.getMethod("getIntrinsicHeight").returnType == integer)
        val scrollerType = layoutType.getField("mScroller").type
        check(scrollerType.getMethod("isFinished").returnType == boolean)

        fun run(intent: Intent) {
            if (pending[intent.click.selected.stack] !== intent) return
            // Host iterates and clears the completion collection; do not remove from inside it.
            unlink(intent, true)
            val click = intent.click
            val current = click.selected
            fun skip(reason: String) { report(intent, "skip=$reason") }
            try {
                reject(current, click.row)?.let { skip(it); return }
                if (parent(click.row) !== click.parent || !expanded(click.row)) { skip("target-changed"); return }
                if (click.parent != null && !expanded(click.parent)) { skip("parent-collapsed"); return }
                if (number(current.stack, "getOwnScrollY") != click.own) { skip("scroll-changed"); return }
                val hostScroller = access.field(current.stack, "mScroller")
                if (access.call(hostScroller, "isFinished") != true) { skip("host-scroll-active"); return }
                val ambient = access.field(current.stack, "mAmbientState")
                val top = access.number(current.bounds, "top").toDouble()
                val bottom = access.number(current.bounds, "bottom").toDouble()
                val pad = number(current.stack, "getTopPadding")
                val injector = access.field(access.call(current.stack, "getNsslInjector"), "nsslControllerInjector")
                if (pad != top.toInt() || access.number(injector, "stackingBottom").toDouble() != bottom) {
                    skip("bounds-not-published"); return
                }
                fun row(view: View) = ExpandVisibilityPolicy.Row(
                    (linear.invoke(current.stack, view, false) as Number).toDouble(),
                    (access.call(view, "getIntrinsicHeight") as Number).toDouble())
                val range = number(current.stack, "getScrollRange")
                val stackY = access.number(ambient, "mStackY").toDouble()
                val scrimValue = (scrim.invoke(access.field(current.stack, "mStackScrollAlgorithm"), ambient) as Number).toDouble()
                val rowGeometry = row(click.row)
                val parentGeometry = click.parent?.let(::row)
                val decision = ExpandVisibilityPolicy.decide(click.own, range,
                    top, bottom, stackY, scrimValue, rowGeometry, parentGeometry)
                report(intent, "compute own=${click.own} range=$range top=$top bottom=$bottom " +
                    "stackY=$stackY scrim=$scrimValue line=${rowGeometry.linearTop} height=${rowGeometry.height} " +
                    "parentLine=${parentGeometry?.linearTop} parentHeight=${parentGeometry?.height}")
                val target = decision.target ?: run { skip(decision.reason); return }
                val view = if (decision.parent) requireNotNull(click.parent) else click.row
                val frame = Scroll(current.stack, view, target)
                check(scrolling.get() == null)
                scrolling.set(frame)
                val started = try { scrollTo.invoke(current.stack, view) } finally { scrolling.remove() }
                report(intent, "result=${decision.reason} own=${click.own} target=$target " +
                    "parent=${decision.parent} scoped=${frame.used} started=$started")
            } catch (error: Exception) { engine.failure("expand.consume", error); skip("error") }
            catch (error: LinkageError) { engine.failure("expand.consume.link", error); skip("link") }
        }

        val handle = engine.transaction("scroll.expand-visibility") {
            scopedAfter(clickMethod, "arrow", { chain ->
                val row = access.field(requireNotNull(chain.thisObject), "this\$0") as View
                val layout = stack(row)
                layout?.let { cancel(it, "next-click") }
                val selected = layout?.let(owner)
                if (selected == null) null else {
                    val reason = reject(selected, row)
                    if (reason != null) { report(null, "skip=$reason"); null }
                    else Click(row, parent(row), selected, expanded(row), number(selected.stack, "getOwnScrollY"))
                }
            }, { _, click, original ->
                if (click != null && !click.expanded && expanded(click.row) && reject(click.selected, click.row) == null) {
                    val callbacks = HostCompletionCallback.collection(requireNotNull(completion.get(click.selected.stack)))
                    val intent = Intent(++sequence, click)
                    intent.callback = HostCompletionCallback(callbacks) {
                        try { run(intent) }
                        catch (error: Exception) { engine.failure("expand.callback", error) }
                        catch (error: LinkageError) { engine.failure("expand.callback.link", error) }
                    }
                    intent.detach = object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) = Unit
                        override fun onViewDetachedFromWindow(v: View) { cancel(click.selected.stack, "detach") }
                    }
                    pending[click.selected.stack] = intent
                    try {
                        click.row.addOnAttachStateChangeListener(intent.detach)
                        intent.callback.enqueue()
                    } catch (error: Exception) {
                        unlink(intent, false)
                        throw error
                    }
                    report(intent, "queued=host-state-completion")
                }
                original
            }, { _, _, _ -> })

            replace(targetMethod, "scoped-target") { chain ->
                scrolling.get()?.takeIf { !it.used && it.stack === chain.thisObject && it.row === chain.getArg(0) }
                    ?.let { it.used = true; BaseHook.Replacement(it.target) }
            }
            // Pending work yields to the next touch. Host handles interruption of a scroll already started.
            observe(layoutType.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java), "touch-cancel") { chain, phase ->
                if (phase == "before" && (chain.getArg(0) as MotionEvent).actionMasked == MotionEvent.ACTION_DOWN)
                    cancel(requireNotNull(chain.thisObject), "touch")
            }
            observe(layoutType.getDeclaredMethod("setDozing", boolean), "doze-cancel") { chain, phase ->
                if (phase == "before" && chain.getArg(0) == true) cancel(requireNotNull(chain.thisObject), "doze")
            }
            observe(layoutType.getDeclaredMethod("setStatusBarState", integer), "state-cancel") { chain, phase ->
                if (phase == "before" && chain.getArg(0) != 1) cancel(requireNotNull(chain.thisObject), "state")
            }
            observe(layoutType.getDeclaredMethod("setFractionToShade", Float::class.javaPrimitiveType), "shade-cancel") { chain, phase ->
                if (phase == "before" && (chain.getArg(0) as Number).toFloat() != 0f)
                    cancel(requireNotNull(chain.thisObject), "shade")
            }
        }
        return handle?.let { AutoCloseable {
            pending.keys.toList().forEach { cancel(it, "close") }
            scrolling.remove()
            it.close()
        } }
    }
}
