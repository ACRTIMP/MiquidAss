package com.forgetwolf.miquidass.hook.cards

import android.content.Context
import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.diagnostics.AdaptationDiagnostics
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.Collections
import java.util.IdentityHashMap

/** Filter one host input. Releasing a plan asks the host to recompute, never replays an old height. */
internal class CardContractedBudget(
    loader: ClassLoader,
    private val access: HostAccess,
    private val engine: BaseHook,
    private val diagnostics: AdaptationDiagnostics,
    private val eligible: (View) -> Boolean,
) {
    private val rowType = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow")
    private val contentType = loader.loadClass("com.android.systemui.statusbar.notification.row.NotificationContentView")
    private val setHeights = contentType.getDeclaredMethod("setHeights", Int::class.javaPrimitiveType!!,
        Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
    private val updateLimits = rowType.getDeclaredMethod("updateLimits").apply { isAccessible = true }
    private val onUpdated = rowType.getDeclaredMethod("onNotificationUpdated")
    private val scaledHeight = loader.loadClass("com.android.systemui.statusbar.notification.NotificationUtils")
        .getDeclaredMethod("getFontScaledHeight", Int::class.javaPrimitiveType!!, Context::class.java)
        .apply { isAccessible = true }
    private val roots = WeakHashMap<View, WeakReference<Any>>()
    private val batches = CardBudgetBatch()
    private val refreshing = OwnerNesting()
    var installed = false
        private set

    init {
        require(contentType.getDeclaredField("mSmallHeight").type == Int::class.javaPrimitiveType)
        require(rowType.getDeclaredField("mMaxSmallHeight").type == Int::class.javaPrimitiveType)
        require(scaledHeight.returnType == Int::class.javaPrimitiveType)
    }

    private fun content(row: Any, root: View): View? = listOf("mPrivateLayout", "mPublicLayout")
        .mapNotNull { access.nullableField(row, it) as? View }
        .singleOrNull { access.nullableField(it, "mContractedChild") === root }

    private fun target(row: Any): Int {
        val context = (row as View).context
        val resource = context.resources.getIdentifier("notification_min_height", "dimen", "com.android.systemui")
        require(resource != 0) { "missing-contracted-budget-resource" }
        return (scaledHeight.invoke(null, resource, context) as Int).also {
            require(it > 0) { "invalid-contracted-budget" }
        }
    }

    /** This preflight precedes every H3 HEADERLESS geometry application. */
    fun prepare(root: View, row: Any) {
        check(installed) { "contracted-budget-not-installed" }
        requireNotNull(content(row, root)) { "missing-contracted-content" }
        require(root.tag == "base" && root.id == root.resources.getIdentifier(
            "status_bar_latest_event_content", "id", "android")) { "not-standard-contracted-root" }
        target(row)
    }

    fun publish(root: View, row: Any) {
        val previous = roots.put(root, WeakReference(row))?.get()
        if (previous !== row) {
            previous?.let(::refresh)
            refresh(row)
        }
    }

    /** Caller restores geometry before refreshing this returned row. */
    fun withdraw(root: View): Any? = roots.remove(root)?.get()

    fun refresh(row: Any) {
        if (!batches.request(row) || refreshing.active(row)) return
        refreshing.enter(row)
        try { updateLimits.invoke(row) } finally { refreshing.leave(row) }
    }

    private data class Pass(val content: View, val row: Any, val before: Int, val managed: Boolean,
                            val root: View?, val original: Int, val replacement: Int?)

    fun install(into: BaseHook.Installation) = with(into) {
        scopedArguments(setHeights, "contracted-budget", { chain ->
            val view = chain.thisObject as View
            val row = access.field(view, "mContainingNotification")
            val root = access.nullableField(view, "mContractedChild") as? View
            val marked = root != null && roots[root]?.get() === row
            // A standard base root cannot be a Call/custom/Conversation or legacy nonstandard-ID branch.
            val standard = root != null && root.tag == "base" && root.id == root.resources.getIdentifier(
                "status_bar_latest_event_content", "id", "android")
            val allowed = marked && standard && content(row, requireNotNull(root)) === view && eligible(root)
            val original = chain.getArg(0) as Int
            val replacement = if (allowed) CardBudgetPolicy.replacement(original,
                access.field(row, "mMaxSmallHeight") as Int, target(row), true) else null
            val args = replacement?.let { arrayOf<Any?>(it, chain.getArg(1), chain.getArg(2)) }
            BaseHook.ArgumentScope(args, Pass(view, row, access.field(view, "mSmallHeight") as Int,
                marked || refreshing.active(row),
                root, original, replacement))
        }, { _, pass, completed ->
            if (completed && pass != null) {
                val current = access.field(pass.content, "mSmallHeight") as Int
                if (pass.managed && current != pass.before) pass.content.requestLayout()
                pass.root?.let { diagnostics.record(it, "contracted-budget",
                    "original=${pass.original} target=${pass.replacement} current=$current " +
                        "outcome=${if (pass.replacement == null) "host" else "adapted"}") }
            }
        })
        // updateLimits publishes both private and public content. A single setter completing
        // cannot discharge the whole row if a later setter throws.
        observe(updateLimits, "row-budget-published") { chain, phase ->
            if (phase == "after") batches.published(requireNotNull(chain.thisObject))
        }
        observe(onUpdated, "row-budget-batch") { chain, phase ->
            val row = requireNotNull(chain.thisObject)
            if (phase == "before") batches.enter(row)
            else if (batches.leave(row)) refresh(row)
        }
    }

    fun markInstalled(value: Boolean) { installed = value }
    fun clear() {
        val seen = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        val rows = roots.values.mapNotNull { it.get() }.filter(seen::add)
        roots.clear()
        try { rows.forEach { row ->
            try { refresh(row) }
            catch (error: Exception) { engine.failure("native-cards.budget-release", error) }
            catch (error: LinkageError) { engine.failure("native-cards.budget-release-link", error) }
        } } finally { batches.clear(); refreshing.clear() }
    }
}
