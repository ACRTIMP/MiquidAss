package com.forgetwolf.miquidass.hook.cards

import android.app.Notification
import android.content.Context
import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Hook wiring only. Card geometry, button state and resource provenance are separate. */
class Hyper3NativeCardHook(private val engine: BaseHook) {
    private val access = HostAccess()
    private val diagnostics = CardDiagnostics()
    private val state = CardViewState(access)
    // Button lifecycle restores only its internals, never the template-owned external LP/padding.
    private val buttonState = CardViewState(access)
    private val headerGeometry = TemplateHeaderGeometry(access)
    private val layouts = H3CardLayoutAdapter(state)
    private val buttons = H3ButtonAdapter(access, buttonState)
    private val icons = H3IconAdapter(access, state)
    private val headsUpIcons = HeadsUpIconGeometry(state)
    private val headsUpRoots = WeakHashMap<View, Boolean>()
    private val decorated = DecoratedCustomGeometry(access, state)
    private val decoratedRoots = WeakHashMap<View, Boolean>()
    private val buttonRoots = WeakHashMap<View, WeakReference<View>>()
    private val iconRoots = WeakHashMap<View, WeakReference<View>>()
    private val rows = WeakHashMap<View, WeakReference<Any>>()
    private val updates = OwnerNesting()
    private val buttonUpdates = OwnerNesting()
    private val builder = H3BuilderAdapter(access)
    private val roleResolver = CardHostRoleResolver(access)
    private val owners = WeakHashMap<View, WeakReference<Any>>()
    private val appliedTemplates = WeakHashMap<View, CardTemplate>()
    private val geometryDiagnostics = CardGeometryDiagnostics()

    fun install(loader: ClassLoader): AutoCloseable? {
        val path = "com.android.systemui.statusbar.notification.row.wrapper."
        val wrapper = loader.loadClass(path + "NotificationViewWrapper")
        val row = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow")
        val google = loader.loadClass("com.miui.systemui.notification.NotificationSettingsHelper")
            .getDeclaredMethod("showGoogleStyle")
        val button = loader.loadClass("com.android.internal.widget.NotificationExpandButton")
        listOf("mPillDrawable", "mExpanded", "mNumber", "mDefaultPillColor", "mDefaultTextColor",
            "mHighlightPillColor", "mHighlightTextColor").forEach { button.getDeclaredField(it) }
        lateinit var lifecycle: CardReapplyLifecycle
        var budget: CardContractedBudget? = null
        var endGeometry: HeaderlessEndGeometry? = null
        var actionGeometry: CardActionGeometry? = null
        val groups = try { GroupCardGeometry(loader, access, diagnostics) { google.invoke(null) == true } }
        catch (error: Exception) { engine.failure("native-cards.group-contract", error); null }
        catch (error: LinkageError) { engine.failure("native-cards.group-contract-link", error); null }
        fun exitGeometry(root: View) {
            actionGeometry?.withdraw(root)
            endGeometry?.withdraw(root)
            geometryDiagnostics.cancel(root)
            appliedTemplates.remove(root)
            headsUpRoots.remove(root)
            decoratedRoots.remove(root)
            val budgetRow = budget?.withdraw(root)
            try { groups?.restore(root) } finally {
                try { state.restore(root) } finally {
                    try { headerGeometry.restore(root) } finally {
                        iconRoots.entries.removeAll { it.value.get() === root }
                        budgetRow?.let { budget?.refresh(it) }
                    }
                }
            }
        }
        fun exitButton(root: View) {
            try { buttonState.restore(root) } finally {
                buttonRoots.entries.removeAll { it.value.get() === root }
            }
        }
        fun exit(root: View) {
            try { exitGeometry(root) } finally { exitButton(root) }
        }
        fun rollback(root: View): Boolean = try {
            exit(root)
            true
        } catch (error: Exception) {
            engine.failure("native-cards.rollback", error)
            false
        } catch (error: LinkageError) {
            engine.failure("native-cards.rollback-link", error)
            false
        }

        fun skipReason(root: View): String? {
            if (google.invoke(null) != true) return "not-native-style"
            val owner = rows[root]?.get() ?: return "missing-row"
            if (access.call(owner, "isPromotedOngoing") == true) return "promoted"
            val entry = access.call(owner, "getEntry")
            val sbn = access.field(entry, "mSbn")
            val notification = access.call(sbn, "getNotification") as Notification
            if (CardClassification.stickyAndNotDemoted(notification.flags,
                    access.field(entry, "mIsDemoted") as Boolean)) return "sticky"
            // miui.showAction describes an action, not the rendered template. Standard
            // native slots may carry it too; each adapter still checks its actual wrapper,
            // role and view-tree contract before writing any geometry or button internals.
            // Standard ongoing cards (e.g. native hotspot) still pass each adapter's tree
            // preflight. Verified decorated shells have their own opaque-child contract;
            // unknown/Conversation/HUN functional controls retain the old exclusion.
            // A standard ProgressBar does not change template identity. Dedicated progress
            // templates still fail CardTemplate.resolve; host binding owns progress visibility.
            if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0 && !notification.actions.isNullOrEmpty()) {
                val wrapperName = owners[root].wrapperName() ?: return "missing-wrapper"
                val currentRole = roleResolver.resolve(owner, root)
                val standard = access.field(owner, "mIsMinimized") != true &&
                    (CardTemplate.resolve(wrapperName, root.javaClass.name,
                        root.tag as? String, currentRole) != null ||
                        owners[root]?.get()?.let { decorated.prepare(it, root, currentRole) } != null)
                if (CardClassification.keepOngoingControl(notification.flags, true, standard)) return "ongoing-control"
            }
            return null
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
        fun role(root: View): CardRole = rows[root]?.get()?.let { roleResolver.resolve(it, root) }
            ?: CardRole.UNKNOWN
        fun buttonEligible(root: View): Boolean {
            if (checkedReason(root) != null) return false
            val wrapperName = owners[root].wrapperName() ?: return false
            return CardButtonScope.supports(role(root), wrapperName, root.javaClass.name, root.tag as? String) ||
                (decoratedRoots[root] == true && owners[root]?.get()?.let {
                    decorated.prepare(it, root, role(root)) } != null)
        }
        fun iconEligible(root: View) = (appliedTemplates.containsKey(root) || groups?.applied(root) == true ||
            headsUpRoots.containsKey(root) || decoratedRoots[root] == true) &&
            checkedReason(root) == null
        budget = try {
            CardContractedBudget(loader, access, engine, diagnostics) { root ->
                ((appliedTemplates[root] == CardTemplate.HEADERLESS && role(root).contracted) ||
                    (decoratedRoots[root] == true && role(root) == CardRole.PRIVATE_CONTRACTED)) &&
                    checkedReason(root) == null
            }
        } catch (error: Exception) {
            engine.failure("native-cards.budget-contract", error); null
        } catch (error: LinkageError) {
            engine.failure("native-cards.budget-contract-link", error); null
        }
        val budgetHandles = budget?.let { candidate ->
            engine.transaction("legacy.native-cards.budget") { candidate.install(this) }
                .also { candidate.markInstalled(it != null) }
        }
        fun apply(owner: Any, hostRow: Any?, source: String = "wrap") {
            val root = access.field(owner, "mView") as View
            if (hostRow != null) rows[root] = WeakReference(hostRow)
            owners[root] = WeakReference(owner)
            val commonReason = checkedReason(root)
            if (commonReason != null) {
                val restored = rollback(root)
                diagnostics.record(root, "decision", "source=$source outcome=skip reason=$commonReason restored=$restored")
                return
            }
            var stage = "role"
            try {
                val host = rows[root]?.get() ?: return
                val currentRole = roleResolver.resolve(host, root)
                val template = if (access.field(host, "mIsMinimized") == true) null else
                    CardTemplate.resolve(owner.javaClass.simpleName, root.javaClass.name, root.tag as? String, currentRole)
                val bodyReason = checkedReason(root)
                val groupReason = if (currentRole == CardRole.GROUP_HEADER)
                    groups?.unsupportedReason(root, host) ?: if (groups == null) "group-capability-unavailable" else null
                    else null
                val dimensions = H3CardDimensions.read(root.context)
                var bodyApplied = false
                var collapsedTrace: H3BuilderAdapter.Plan? = null
                var geometryReason = bodyReason ?: groupReason ?: if (template == null) "unsupported-body-role-or-template" else "none"
                if (currentRole == CardRole.GROUP_HEADER && bodyReason == null && groupReason == null && groups != null) {
                    try {
                        stage = "group-preflight"
                        val plan = groups.prepare(root, host)
                        require(buttons.unsupportedReason(plan.button) == null) { "unsupported-group-button-internals" }
                        stage = "group-apply"
                        groups.apply(plan, dimensions)
                        val icon = requireNotNull(root.androidView("icon"))
                        icons.apply(icon, dimensions)
                        iconRoots[icon] = WeakReference(root)
                        bodyApplied = true
                        geometryReason = "none"
                        diagnostics.record(root, "group-input", "source=$source outcome=adapted ${groups.describe(plan)}")
                    } catch (error: Exception) {
                        exitGeometry(root)
                        geometryReason = "$stage:${error.javaClass.simpleName}"
                        diagnostics.record(root, "fallback", "source=$source stage=$stage error=${error.javaClass.simpleName} restored=true")
                        engine.failure("native-cards.group", error)
                    } catch (error: LinkageError) {
                        exitGeometry(root)
                        geometryReason = "$stage:${error.javaClass.simpleName}"
                        diagnostics.record(root, "fallback", "source=$source stage=$stage error=${error.javaClass.simpleName} restored=true")
                        engine.failure("native-cards.group-link", error)
                    }
                } else if (template != null && bodyReason == null) {
                    try {
                        stage = "body-preflight"
                        val layoutPlan = layouts.prepare(root, template)
                        require(button.isInstance(layoutPlan.button)) { "unsupported-expand-button" }
                        if (template == CardTemplate.HEADERLESS) requireNotNull(budget).prepare(root, host)
                        val headerPlan = if (template.hiddenHeader) headerGeometry.prepare(owner, host, dimensions) else null
                        val linePlan = builder.plan(root)
                        stage = "body-apply"
                        layouts.apply(layoutPlan, dimensions, linePlan.lines.hasSecondLine)
                        headerPlan?.let { headerGeometry.apply(root, it) }
                        root.androidView("icon")?.let {
                            iconRoots[it] = WeakReference(root)
                            icons.apply(it, dimensions)
                        }
                        appliedTemplates[root] = template
                        if (currentRole == CardRole.PRIVATE_EXPANDED && template.hiddenHeader)
                            actionGeometry?.register(layoutPlan)
                        else actionGeometry?.withdraw(root)
                        if (template == CardTemplate.HEADERLESS) requireNotNull(budget).publish(root, host)
                        else budget?.withdraw(root)?.let { budget?.refresh(it) }
                        bodyApplied = true
                        if (template == CardTemplate.HEADERLESS) collapsedTrace = linePlan
                        diagnostics.record(root, "geometry", "source=$source role=$currentRole template=$template " +
                            "outcome=adapted lineSource=${linePlan.source} secondLine=${linePlan.lines.hasSecondLine}")
                        headerPlan?.let { diagnostics.record(root, "header-input", headerGeometry.describe(root, it)) }
                    } catch (error: Exception) {
                        exitGeometry(root)
                        geometryReason = "${stage}:${error.javaClass.simpleName}"
                        engine.failure("native-cards.geometry", error)
                    } catch (error: LinkageError) {
                        exitGeometry(root)
                        geometryReason = "${stage}:${error.javaClass.simpleName}"
                        engine.failure("native-cards.geometry-link", error)
                    }
                } else {
                    stage = "decorated-preflight"
                    val custom = if (access.field(host, "mIsMinimized") != true && bodyReason == null)
                        decorated.prepare(owner, root, currentRole) else null
                    if (custom == null) exitGeometry(root) else {
                        require(buttons.unsupportedReason(custom.button) == null) { "unsupported-decorated-button" }
                        if (currentRole == CardRole.PRIVATE_CONTRACTED) requireNotNull(budget).prepare(root, host)
                        val headerPlan = if (custom.header != null) headerGeometry.prepare(owner, host, dimensions) else null
                        stage = "decorated-apply"
                        decorated.apply(custom, dimensions)
                        headerPlan?.let { headerGeometry.apply(root, it) }
                        icons.apply(custom.icon, dimensions)
                        iconRoots[custom.icon] = WeakReference(root)
                        decoratedRoots[root] = true
                        if (currentRole == CardRole.PRIVATE_CONTRACTED) requireNotNull(budget).publish(root, host)
                        else budget?.withdraw(root)?.let { budget?.refresh(it) }
                        bodyApplied = true
                        geometryReason = "none"
                        diagnostics.record(root, "geometry", "source=$source role=$currentRole template=DECORATED_CUSTOM " +
                            "outcome=adapted appChildUntouched=true contentStart=${dimensions.contentStart}")
                    }
                }
                if (currentRole == CardRole.HEADS_UP && bodyReason == null) {
                    stage = "heads-up-icon"
                    try {
                        headsUpIcons.prepare(root, currentRole, owner.javaClass.simpleName)?.let { plan ->
                            val icon = plan.icon
                            headsUpIcons.apply(plan, dimensions)
                            icons.apply(icon, dimensions)
                            headsUpRoots[root] = true
                            iconRoots[icon] = WeakReference(root)
                            diagnostics.record(root, "icon", "entry=heads-up outcome=adapted contentStart=${dimensions.contentStart}")
                        }
                    } catch (error: Exception) {
                        exitGeometry(root); engine.failure("native-cards.heads-up-icon", error)
                    } catch (error: LinkageError) {
                        exitGeometry(root); engine.failure("native-cards.heads-up-icon-link", error)
                    }
                }
                stage = "button"
                val buttonView = root.androidView("expand_button")?.takeIf(button::isInstance)
                val buttonAllowed = CardButtonScope.supports(currentRole, owner.javaClass.simpleName,
                    root.javaClass.name, root.tag as? String) || decoratedRoots[root] == true
                val buttonReason = when {
                    !buttonAllowed -> "unsupported-button-role-or-template"
                    buttonView == null -> "missing-standard-button"
                    else -> buttons.unsupportedReason(buttonView)
                }
                var buttonApplied = false
                if (buttonReason == null && buttonView != null) {
                    try {
                        buttonApplied = buttons.apply(buttonView, dimensions)
                        if (buttonApplied) buttonRoots[buttonView] = WeakReference(root) else exitButton(root)
                    } catch (error: Exception) {
                        exitButton(root); engine.failure("native-cards.button", error)
                    } catch (error: LinkageError) {
                        exitButton(root); engine.failure("native-cards.button-link", error)
                    }
                } else exitButton(root)
                if (bodyApplied && buttonApplied && (template == CardTemplate.HEADERLESS ||
                    (decoratedRoots[root] == true && currentRole == CardRole.PRIVATE_CONTRACTED)))
                    endGeometry?.register(root, host, owner)
                else endGeometry?.withdraw(root)
                // Pair only after both outer geometry and internal button adaptation have ended.
                collapsedTrace?.let { geometryDiagnostics.applied(root, host, currentRole,
                    lifecycle.generation(root), it.source, it.lines.hasSecondLine) }
                diagnostics.record(root, "decision", "source=$source role=$currentRole template=$template " +
                    "outcome=${if (bodyApplied) "constraints-applied" else if (buttonApplied) "button-only" else "host"} " +
                    "geometry=$bodyApplied geometryReason=$geometryReason button=$buttonApplied " +
                    "buttonReason=${buttonReason ?: "none"} gen=${lifecycle.generation(root)}")
            } catch (error: Exception) {
                val restored = rollback(root)
                diagnostics.record(root, "fallback", "source=$source stage=$stage error=${error.javaClass.simpleName} restored=$restored")
                engine.failure("native-cards.template", error)
            } catch (error: LinkageError) {
                val restored = rollback(root)
                diagnostics.record(root, "fallback", "source=$source stage=$stage error=${error.javaClass.simpleName} restored=$restored")
                engine.failure("native-cards.template-link", error)
            }
        }
        lifecycle = CardReapplyLifecycle(access, diagnostics, builder, ::exit) { owner, source -> apply(owner, null, source) }
        endGeometry = try {
            HeaderlessEndGeometry(loader, access, engine, diagnostics) { root ->
                (appliedTemplates[root] == CardTemplate.HEADERLESS || decoratedRoots[root] == true) &&
                    role(root) == CardRole.PRIVATE_CONTRACTED &&
                    !updates.active(root) && !lifecycle.pending(root) && buttonEligible(root) && checkedReason(root) == null
            }
        } catch (error: Exception) { engine.failure("native-cards.end-contract", error); null }
        catch (error: LinkageError) { engine.failure("native-cards.end-contract-link", error); null }
        val endHandles = endGeometry?.let { candidate ->
            engine.transaction("legacy.native-cards.end") { candidate.install(this) }
                .also { candidate.markInstalled(it != null) }
        }
        actionGeometry = try {
            CardActionGeometry(loader, engine, diagnostics) { root ->
                appliedTemplates[root]?.hiddenHeader == true && role(root) == CardRole.PRIVATE_EXPANDED &&
                    !updates.active(root) && !lifecycle.pending(root) && checkedReason(root) == null
            }
        } catch (error: Exception) { engine.failure("native-cards.action-contract", error); null }
        catch (error: LinkageError) { engine.failure("native-cards.action-contract-link", error); null }
        val actionHandles = actionGeometry?.let { candidate ->
            engine.transaction("legacy.native-cards.actions") { candidate.install(this) }
                .also { candidate.markInstalled(it != null) }
        }
        val groupHandles = groups?.let { candidate ->
            engine.transaction("legacy.native-cards.group") {
                candidate.install(this, { root, entry ->
                    val adapted = candidate.applied(root)
                    exit(root)
                    if (adapted) diagnostics.record(root, "group-boundary", "entry=$entry outcome=restored")
                }) { container, source ->
                    val header = access.nullableField(container, "mGroupHeader") as? View
                    val owner = access.nullableField(container, "mGroupHeaderWrapper")
                    val host = access.nullableField(container, "mContainingNotification")
                    if (header != null && owner != null && host != null && !lifecycle.pending(header))
                        apply(owner, host, source)
                }
            }.also { candidate.markInstalled(it != null) }
        }
        val cleanup = CardCleanup { name, error -> engine.failure("native-cards.cleanup.$name", error) }
        fun clear() {
            // One failed restoration must not strand the remaining roots or either registry.
            rows.keys.toList().forEach { root ->
                try { exit(root) }
                catch (error: Exception) { engine.failure("native-cards.restore", error) }
                catch (error: LinkageError) { engine.failure("native-cards.restore-link", error) }
            }
            rows.clear(); owners.clear(); appliedTemplates.clear(); buttonRoots.clear(); iconRoots.clear(); headsUpRoots.clear(); decoratedRoots.clear()
            cleanup.run("geometry-diagnostics") { geometryDiagnostics.clear() }
            cleanup.run("end-restore") { endGeometry?.clear() }
            cleanup.run("group-restore") { groups?.clear() }
            cleanup.run("budget-restore") { budget?.clear() }
            cleanup.run("lifecycle") { lifecycle.clear() }
            cleanup.run("builder") { builder.clear() }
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
                "NotificationConversationTemplateViewWrapper", "NotificationBigTextTemplateViewWrapper",
                "NotificationBigPictureTemplateViewWrapper", "NotificationDecoratedCustomViewWrapper").forEach { name ->
                val method = loader.loadClass(path + name).getDeclaredMethod("onContentUpdated", row)
                observe(method, "bind-$name") { chain, phase ->
                    val owner = requireNotNull(chain.thisObject)
                    val root = access.field(owner, "mView") as View
                    if (phase == "before") {
                        actionGeometry?.withdraw(root)
                        endGeometry?.beforeHostWrite(root)
                        updates.enter(root)
                    }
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
                            if (buttonUpdates.enter(view)) buttonState.restore(view)
                        }
                    } else if (buttonUpdates.leave(view) && root != null && !updates.active(root) && !lifecycle.pending(root)) {
                        if (phase == "after" && buttonEligible(root)) {
                            try {
                                val adapted = buttons.apply(view, H3CardDimensions.read(root.context))
                                diagnostics.record(root, "button", "entry=$name gen=${lifecycle.generation(root)} " +
                                    "outcome=${if (adapted) "adapted" else "unsupported-structure"} " +
                                    "reason=${buttons.unsupportedReason(view) ?: "none"}")
                            } catch (error: Exception) {
                                buttonState.restore(view)
                                diagnostics.record(root, "fallback", "stage=button entry=$name error=${error.javaClass.simpleName} restored=true")
                                engine.failure("native-cards.button", error)
                            } catch (error: LinkageError) {
                                buttonState.restore(view)
                                diagnostics.record(root, "fallback", "stage=button entry=$name error=${error.javaClass.simpleName} restored=true")
                                engine.failure("native-cards.button-link", error)
                            }
                        } else if (!buttonEligible(root)) {
                            exitButton(root)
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
                    if (buttonEligible(root)) buttons.tint(view) else exitButton(root)
                }
                result
            }
            val iconType = loader.loadClass("com.android.internal.widget.NotificationRowIconView")
            after(iconType.getDeclaredMethod("adjustViewForIconStyle"), "async-icon") { chain, result ->
                val icon = chain.thisObject as View
                val root = iconRoots[icon]?.get()
                if (root != null && !updates.active(root) && !lifecycle.pending(root)) {
                    if (iconEligible(root)) {
                        icons.apply(icon, H3CardDimensions.read(root.context))
                        diagnostics.record(root, "icon", "entry=async-adjust outcome=adapted")
                    } else {
                        exit(root)
                        diagnostics.record(root, "decision", "source=icon outcome=skip reason=${checkedReason(root)} restored=true")
                    }
                }
                result
            }
        }
        fun closeOptional() {
            cleanup.run("action-restore") { actionGeometry?.clear() }
            cleanup.run("action-unhook") { actionHandles?.close() }
            cleanup.run("action-disabled") { actionGeometry?.markInstalled(false) }
            cleanup.run("end-unhook") { endHandles?.close() }
            cleanup.run("end-disabled") { endGeometry?.markInstalled(false) }
            cleanup.run("group-unhook") { groupHandles?.close() }
            cleanup.run("group-disabled") { groups?.markInstalled(false) }
            cleanup.run("budget-unhook") { budgetHandles?.close() }
            cleanup.run("budget-disabled") { budget?.markInstalled(false) }
        }
        if (handles == null) {
            try { clear() } finally {
                closeOptional()
            }
            return null
        }
        // Optional Builder observation has its own transaction. Missing contracts or partial
        // installation failure roll back only this bridge; the bound-content plan remains usable.
        val builderHandles = engine.transaction("legacy.native-cards.builder") { builder.install(this, loader) }
        if (builderHandles == null) builder.clear()
        return AutoCloseable {
            try { builderHandles?.close() } finally {
                try { handles.close() } finally {
                    try { clear() } finally {
                        closeOptional()
                    }
                }
            }
        }
    }
}
