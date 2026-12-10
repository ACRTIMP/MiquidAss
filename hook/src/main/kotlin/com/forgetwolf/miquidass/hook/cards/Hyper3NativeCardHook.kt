package com.forgetwolf.miquidass.hook.cards

import android.app.Notification
import android.content.Context
import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.diagnostics.AdaptationDiagnostics
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Hook wiring only. Card geometry, button state and resource provenance are separate. */
class Hyper3NativeCardHook(private val engine: BaseHook) {
    private val access = HostAccess()
    private val diagnostics = AdaptationDiagnostics("MiquidAssCard", "H3CARD", 240)
    private val state = CardViewState(access)
    private val layouts = H3CardLayoutAdapter(state)
    private val buttons = H3ButtonAdapter(access, state)
    private val icons = H3IconAdapter(access, state)
    private val buttonRoots = WeakHashMap<View, WeakReference<View>>()
    private val iconRoots = WeakHashMap<View, WeakReference<View>>()
    private val rows = WeakHashMap<View, WeakReference<Any>>()
    private val updates = OwnerNesting()
    private val buttonUpdates = OwnerNesting()
    private val builder = H3BuilderAdapter(access)

    fun install(loader: ClassLoader): AutoCloseable? {
        val path = "com.android.systemui.statusbar.notification.row.wrapper."
        val wrapper = loader.loadClass(path + "NotificationViewWrapper")
        val row = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow")
        val google = loader.loadClass("com.miui.systemui.notification.NotificationSettingsHelper")
            .getDeclaredMethod("showGoogleStyle")
        val button = loader.loadClass("com.android.internal.widget.NotificationExpandButton")
        val miuiAction = loader.loadClass("com.miui.systemui.notification.MiuiNotificationCompat")
            .getDeclaredMethod("getMiuiAction", Notification::class.java)
        listOf("mPillDrawable", "mExpanded", "mNumber", "mDefaultPillColor", "mDefaultTextColor",
            "mHighlightPillColor", "mHighlightTextColor").forEach { button.getDeclaredField(it) }
        val allowed = setOf("NotificationTemplateViewWrapper", "NotificationHeaderViewWrapper",
            "NotificationConversationTemplateViewWrapper")
        lateinit var lifecycle: CardReapplyLifecycle
        fun exit(root: View) {
            state.restore(root)
            buttonRoots.entries.removeAll { it.value.get() === root }
            iconRoots.entries.removeAll { it.value.get() === root }
        }

        fun skipReason(root: View): String? {
            if (google.invoke(null) != true) return "not-native-style"
            val owner = rows[root]?.get() ?: return "missing-row"
            if (access.call(owner, "isPromotedOngoing") == true) return "promoted"
            if (root.androidView("progress")?.visibility == View.VISIBLE) return "progress"
            val entry = access.call(owner, "getEntry")
            val sbn = access.field(entry, "mSbn")
            val notification = access.call(sbn, "getNotification") as Notification
            if (CardClassification.stickyAndNotDemoted(notification.flags,
                    access.field(entry, "mIsDemoted") as Boolean)) return "sticky"
            if (miuiAction.invoke(null, notification) != null) return "miui-functional-action"
            // Ongoing functional controls (e.g. hotspot) retain their system card internals.
            return if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0 && !notification.actions.isNullOrEmpty())
                "ongoing-control" else null
        }
        fun checkedReason(root: View): String? = try {
            skipReason(root)
        } catch (error: Exception) {
            engine.failure("native-cards.classification", error)
            "classification-unavailable"
        } catch (error: LinkageError) {
            engine.failure("native-cards.classification-link", error)
            "classification-unavailable"
        }
        fun eligible(root: View) = checkedReason(root) == null
        fun apply(owner: Any, hostRow: Any?, source: String = "wrap") {
            val root = access.field(owner, "mView") as View
            if (hostRow != null) rows[root] = WeakReference(hostRow)
            val reason = if (owner.javaClass.simpleName !in allowed) "unsupported-wrapper" else checkedReason(root)
            if (reason != null) {
                exit(root)
                diagnostics.record(root, "decision", "source=$source gen=${lifecycle.generation(root)} outcome=skip reason=$reason wrapper=${owner.javaClass.simpleName} restored=true")
                return
            }
            val conversation = root.javaClass.name == "com.android.internal.widget.ConversationLayout"
            if (!conversation && root.tag !in setOf("base", "big") &&
                root.javaClass.name != "android.view.NotificationHeaderView") {
                exit(root)
                diagnostics.record(root, "decision", "source=$source outcome=skip reason=unsupported-tree " +
                    "wrapper=${owner.javaClass.simpleName} rootClass=${root.javaClass.simpleName} restored=true")
                return
            }
            var stage = "resources"
            try {
                val dimensions = H3CardDimensions.read(root.context) // Before the first mutation.
                diagnostics.record(root, "resources", "outcome=resolved densityDpi=${root.resources.configuration.densityDpi} " +
                    "fontScale=${root.resources.configuration.fontScale} icon=${dimensions.icon} " +
                    "contentStart=${dimensions.contentStart} single=${dimensions.single} double=${dimensions.double}")
                stage = "layout"
                val linePlan = builder.plan(root)
                layouts.apply(root, conversation, dimensions, linePlan.lines.hasSecondLine)
                if (!conversation) root.androidView("icon")?.let {
                    iconRoots[it] = WeakReference(root)
                    icons.apply(it, dimensions)
                }
                stage = "button"
                val buttonView = root.androidView("expand_button")?.takeIf(button::isInstance)
                val buttonResult = buttonView?.let {
                    buttonRoots[it] = WeakReference(root)
                    buttons.apply(it, dimensions)
                }
                diagnostics.record(root, "decision", "source=$source outcome=constraints-applied " +
                    "wrapper=${owner.javaClass.simpleName} gen=${lifecycle.generation(root)} conversation=$conversation " +
                    "lineSource=${linePlan.source} secondLine=${linePlan.lines.hasSecondLine} " +
                    "button=${if (buttonResult == null) "absent" else if (buttonResult) "adapted" else "unsupported-structure"} " +
                    "buttonReason=${buttonView?.let(buttons::unsupportedReason) ?: "none"} " +
                    "layoutPending=${root.isLayoutRequested}")
            } catch (error: Exception) {
                state.restore(root)
                diagnostics.record(root, "fallback", "source=$source stage=$stage error=${error.javaClass.simpleName} restored=true")
                engine.failure("native-cards.template", error)
            } catch (error: LinkageError) {
                state.restore(root)
                diagnostics.record(root, "fallback", "source=$source stage=$stage error=${error.javaClass.simpleName} restored=true")
                engine.failure("native-cards.template-link", error)
            }
        }
        lifecycle = CardReapplyLifecycle(access, diagnostics, builder, ::exit) { owner, source -> apply(owner, null, source) }
        fun clear() {
            // One failed restoration must not strand the remaining roots or either registry.
            rows.keys.toList().forEach { root ->
                try { exit(root) }
                catch (error: Exception) { engine.failure("native-cards.restore", error) }
                catch (error: LinkageError) { engine.failure("native-cards.restore-link", error) }
            }
            rows.clear(); buttonRoots.clear(); iconRoots.clear(); lifecycle.clear(); builder.clear()
            updates.clear(); buttonUpdates.clear()
        }
        val handles = engine.transaction("legacy.native-cards") {
            lifecycle.install(this, loader)
            val wrap = wrapper.getDeclaredMethod("wrap", Context::class.java, View::class.java, row)
            after(wrap, "template") { chain, result ->
                if (result != null) {
                    val root = access.field(result, "mView") as View
                    lifecycle.ready(result, root)
                    apply(result, chain.getArg(2))
                }
                result
            }
            // Host content updates may follow reapply-done. Apply absolute constraints;
            // do not restore an old baseline after RemoteViews has already written a new one.
            listOf("NotificationHeaderViewWrapper", "NotificationTemplateViewWrapper",
                "NotificationConversationTemplateViewWrapper").forEach { name ->
                val method = loader.loadClass(path + name).getDeclaredMethod("onContentUpdated", row)
                observe(method, "bind-$name") { chain, phase ->
                    val owner = requireNotNull(chain.thisObject)
                    val root = access.field(owner, "mView") as View
                    if (phase == "before") updates.enter(root)
                    else if (updates.leave(root)) {
                        diagnostics.record(root, "bound", "phase=$phase gen=${lifecycle.generation(root)} " +
                            "pending=${lifecycle.pending(root)} wrapperId=${System.identityHashCode(owner)}")
                        if (phase == "after" && !lifecycle.pending(root)) apply(owner, chain.getArg(0), "bound")
                    }
                }
            }
            listOf("setExpanded" to Boolean::class.javaPrimitiveType!!,
                "setNumber" to Int::class.javaPrimitiveType!!).forEach { (name, type) ->
                observe(button.getDeclaredMethod(name, type), name) { chain, phase ->
                    val view = chain.thisObject as View
                    val root = buttonRoots[view]?.get()
                    if (phase == "before") {
                        if (buttonUpdates.active(view) || (root != null && !updates.active(root) && !lifecycle.pending(root))) {
                            if (buttonUpdates.enter(view)) state.restore(view)
                        }
                    } else if (buttonUpdates.leave(view) && root != null && !updates.active(root) && !lifecycle.pending(root)) {
                        if (phase == "after" && eligible(root)) {
                            try {
                                val adapted = buttons.apply(view, H3CardDimensions.read(root.context))
                                diagnostics.record(root, "button", "entry=$name gen=${lifecycle.generation(root)} " +
                                    "outcome=${if (adapted) "adapted" else "unsupported-structure"} " +
                                    "reason=${buttons.unsupportedReason(view) ?: "none"}")
                            } catch (error: Exception) {
                                state.restore(view)
                                diagnostics.record(root, "fallback", "stage=button entry=$name error=${error.javaClass.simpleName} restored=true")
                                engine.failure("native-cards.button", error)
                            } catch (error: LinkageError) {
                                state.restore(view)
                                diagnostics.record(root, "fallback", "stage=button entry=$name error=${error.javaClass.simpleName} restored=true")
                                engine.failure("native-cards.button-link", error)
                            }
                        } else if (!eligible(root)) {
                            exit(root)
                            diagnostics.record(root, "decision", "source=button outcome=skip reason=${checkedReason(root)} restored=true")
                        }
                    }
                }
            }
            after(button.getDeclaredMethod("updateColors"), "button-colors") { chain, result ->
                val view = chain.thisObject as View
                val root = buttonRoots[view]?.get()
                if (root != null && !updates.active(root) && !buttonUpdates.active(view) &&
                    !lifecycle.pending(root)) {
                    if (eligible(root)) buttons.tint(view) else exit(root)
                }
                result
            }
            val iconType = loader.loadClass("com.android.internal.widget.NotificationRowIconView")
            after(iconType.getDeclaredMethod("adjustViewForIconStyle"), "async-icon") { chain, result ->
                val icon = chain.thisObject as View
                val root = iconRoots[icon]?.get()
                if (root != null && !updates.active(root) && !lifecycle.pending(root)) {
                    if (eligible(root)) {
                        icons.apply(icon, H3CardDimensions.read(root.context))
                        diagnostics.record(root, "icon", "entry=async-adjust outcome=adapted")
                    } else {
                        state.restore(root)
                        diagnostics.record(root, "decision", "source=icon outcome=skip reason=${checkedReason(root)} restored=true")
                    }
                }
                result
            }
        }
        if (handles == null) {
            clear()
            return null
        }
        // Optional Builder observation has its own transaction. Missing contracts or partial
        // installation failure roll back only this bridge; the bound-content plan remains usable.
        val builderHandles = engine.transaction("legacy.native-cards.builder") { builder.install(this, loader) }
        if (builderHandles == null) builder.clear()
        return AutoCloseable {
            try { builderHandles?.close() } finally {
                try { handles.close() } finally {
                    clear()
                }
            }
        }
    }
}
