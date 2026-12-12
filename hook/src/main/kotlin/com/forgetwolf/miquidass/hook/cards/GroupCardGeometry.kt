package com.forgetwolf.miquidass.hook.cards

import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Optional, atomic ordinary-group capability. Never replaces group measurement or child state. */
internal class GroupCardGeometry(loader: ClassLoader, private val access: HostAccess,
                                 private val diagnostics: CardDiagnostics,
                                 private val isNativeStyle: () -> Boolean) {
    private val type = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationChildrenContainer")
    private val init = type.getDeclaredMethod("initDimens\$3")
    private val minimized = type.getDeclaredMethod("setIsMinimized", Boolean::class.javaPrimitiveType!!)
    private val bundle = type.getDeclaredMethod("setBundleHeaderView", loader.loadClass("androidx.compose.ui.platform.ComposeView"))
    private val refresh = type.getDeclaredMethod("setHeaderVisibleAmount", Float::class.javaPrimitiveType!!)
        .apply { isAccessible = true }
    private val inputs = CardViewState(access)
    private val views = CardViewState(access)
    private val active = WeakHashMap<View, WeakReference<View>>()
    private val headerOwners = WeakHashMap<View, WeakReference<View>>()
    private val contentStarts = WeakHashMap<View, Int>()
    private val summaries = GroupSummaryGeometry(loader, access, diagnostics, ::contentStart)
    var installed = false
        private set

    init {
        for (name in listOf("mHeaderHeight", "mCollapsedHeaderMargin", "mAdditionalExpandedHeaderMargin",
            "mTranslationForHeader", "mCurrentHeaderTranslation")) {
            require(type.getDeclaredField(name).type == Int::class.javaPrimitiveType) { "invalid-group-field:$name" }
        }
        require(type.getDeclaredField("mHeaderVisibleAmount").type == Float::class.javaPrimitiveType)
        for (name in listOf("mGroupHeader", "mContainingNotification", "mIsMinimized", "mBundleHeaderView", "mInjector", "mAttachedChildren"))
            type.getDeclaredField(name)
        val injector = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationChildrenContainerInjectorImpl")
        injector.getDeclaredMethod("getNotificationAdditionalExpandedHeaderMargin")
    }

    data class Plan(val root: View, val container: View, val line: View, val button: View,
                    val icons: List<View>, val target: GroupHeaderInputs, val amount: Float)

    fun applied(root: View) = active[root]?.get() != null

    private fun contentStart(container: View): Int? {
        if (!installed || !isNativeStyle()) return null
        val header = headerOwners[container]?.get() ?: return null
        if (active[header]?.get() !== container || access.nullableField(container, "mGroupHeader") !== header ||
            access.field(container, "mIsMinimized") == true || access.nullableField(container, "mBundleHeaderView") != null)
            return null
        return contentStarts[container]
    }

    fun unsupportedReason(root: View, row: Any): String? {
        if (!installed) return "group-capability-unavailable"
        val container = access.nullableField(row, "mChildrenContainer") ?: return "missing-group-container"
        if (!type.isInstance(container) || access.nullableField(container, "mContainingNotification") !== row ||
            access.nullableField(container, "mGroupHeader") !== root) return "not-current-group-header"
        if (access.nullableField(container, "mBundleHeaderView") != null) return "bundle-group"
        if (access.field(container, "mIsMinimized") == true) return "minimized-group"
        return null
    }

    fun prepare(root: View, row: Any): Plan {
        require(unsupportedReason(root, row) == null) { "unsupported-group-scope" }
        val container = access.field(row, "mChildrenContainer") as View
        require(root.javaClass.name == "android.view.NotificationHeaderView" && root is RelativeLayout) {
            "unsupported-group-header"
        }
        fun child(name: String): View = requireNotNull(root.androidView(name)).also {
            require(it.parent === root && it.layoutParams is RelativeLayout.LayoutParams) { "unsupported-group-child:$name" }
        }
        val line = child("notification_top_line")
        val button = child("expand_button")
        require(button.javaClass.name == "com.android.internal.widget.NotificationExpandButton")
        val icons = listOf(child("icon")) + listOfNotNull(root.androidView("left_icon")?.let { child("left_icon") })
        require(icons.first().javaClass.name == "com.android.internal.widget.NotificationRowIconView")
        val amount = amount(container)
        // Old SystemUI resource was removed in H4; the module copy is resolved with host config.
        val resources = root.context.createPackageContext("com.forgetwolf.miquidass", 0)
            .createConfigurationContext(root.resources.configuration).resources
        fun dimen(name: String, offset: Boolean = false): Int {
            val id = resources.getIdentifier(name, "dimen", "com.forgetwolf.miquidass")
            require(id != 0) { "missing-group-resource:$name" }
            return if (offset) resources.getDimensionPixelOffset(id) else resources.getDimensionPixelSize(id)
        }
        val target = GroupHeaderInputs.from(dimen("h3_notification_children_container_margin_top"),
            dimen("h3_notification_children_container_top_padding"), dimen("h3_notification_content_margin", offset = true))
        // Sum independently resolved sizes, as H3 did; a separately rounded framework
        // header dimension can differ on fractional display densities.
        return Plan(root, container, line, button, icons, target, amount)
    }

    private fun amount(container: View): Float = (access.field(container, "mHeaderVisibleAmount") as Number)
        .toFloat().also { require(it.isFinite() && it in 0f..1f) { "invalid-group-visible-amount" } }

    fun apply(p: Plan, d: H3CardDimensions) {
        active[p.root]?.get()?.takeIf { it !== p.container }?.let { restore(p.root) }
        headerOwners[p.container]?.get()?.takeIf { it !== p.root }?.let(::restore)
        // Register before the first write so partial failures retain their rollback obligation.
        active[p.root] = WeakReference(p.container)
        headerOwners[p.container] = WeakReference(p.root)
        var changed = false
        fun input(name: String, value: Int) {
            changed = changed || access.field(p.container, name) != value
            inputs.field(p.container, name, value)
        }
        input("mHeaderHeight", p.target.header)
        input("mCollapsedHeaderMargin", p.target.collapsed)
        // Reuse H4's difference calculation after publishing the two base inputs.
        val additional = (access.call(access.field(p.container, "mInjector"),
            "getNotificationAdditionalExpandedHeaderMargin") as Number).toInt()
        check(additional == p.target.header - p.target.collapsed) { "unexpected-group-additional-margin" }
        input("mAdditionalExpandedHeaderMargin", additional)
        input("mTranslationForHeader", p.target.translation)
        refresh.invoke(p.container, p.amount)

        fun center(view: View, height: Int) {
            views.params(view) {
                it.size(height = height)
                it.margins(top = 0, bottom = 0)
                it.relativeRule(RelativeLayout.ALIGN_PARENT_TOP, 0)
                it.relativeRule(RelativeLayout.ALIGN_PARENT_BOTTOM, 0)
                it.relativeRule(RelativeLayout.CENTER_VERTICAL)
            }
        }
        center(p.line, ViewGroup.LayoutParams.MATCH_PARENT)
        views.edit(p.line) { it.setPaddingRelative(d.contentStart, it.paddingTop, it.paddingEnd, it.paddingBottom) }
        center(p.button, ViewGroup.LayoutParams.WRAP_CONTENT)
        views.params(p.button) { it.relativeRule(RelativeLayout.ALIGN_PARENT_END) }
        views.edit(p.button) {
            it.minimumHeight = p.target.header
            it.setPaddingRelative(it.paddingStart, 0, it.paddingEnd, 0)
        }
        p.icons.forEach { icon ->
            center(icon, d.icon)
            views.params(icon) {
                it.size(width = d.icon)
                it.margins(start = d.start, end = 0)
                it.relativeRule(RelativeLayout.ALIGN_PARENT_START)
            }
        }
        p.root.androidView("alternate_expand_target")?.let { view ->
            views.params(view) { it.size(width = d.contentStart) }
        }
        // The header and standard summaries consume exactly this same configured start.
        contentStarts[p.container] = d.contentStart
        summaries.syncGroup(p.container)
        if (changed) p.container.requestLayout()
    }

    fun describe(p: Plan): String = "header=${access.field(p.container, "mHeaderHeight")} " +
        "collapsed=${access.field(p.container, "mCollapsedHeaderMargin")} " +
        "additional=${access.field(p.container, "mAdditionalExpandedHeaderMargin")} " +
        "translation=${access.field(p.container, "mTranslationForHeader")} " +
        "current=${access.field(p.container, "mCurrentHeaderTranslation")} amount=${amount(p.container)}"

    fun restore(root: View) {
        val container = active[root]?.get()
        if (container != null && headerOwners[container]?.get() === root) summaries.restoreGroup(container)
        views.restore(root)
        if (container != null && headerOwners[container]?.get() === root) {
            inputs.restore(container)
            // Refresh derived translation from today's amount, never replay an old position.
            refresh.invoke(container, amount(container))
            container.requestLayout()
            contentStarts.remove(container)
            headerOwners.remove(container)
        }
        active.remove(root)
    }

    fun install(installation: BaseHook.Installation, release: (View, String) -> Unit, reapply: (Any, String) -> Unit) {
        summaries.install(installation)
        listOf(init to "dimensions", bundle to "bundle").forEach { (method, entry) ->
            installation.observe(method, "group-$entry") { chain, phase ->
                val container = requireNotNull(chain.thisObject)
                if (phase == "before") {
                    (access.nullableField(container, "mGroupHeader") as? View)?.let { release(it, entry) }
                } else if (phase == "after") reapply(container, "group-$entry")
            }
        }
        // Same-value setters still execute the host, but cannot dismantle/rebuild our inputs.
        installation.scopedAfter(minimized, "group-minimized", { chain ->
            val container = requireNotNull(chain.thisObject)
            val current = access.field(container, "mIsMinimized") as Boolean
            val requested = chain.getArg(0) as Boolean
            val changed = GroupBoundaryRules.minimizedChanged(current, requested)
            val header = access.nullableField(container, "mGroupHeader") as? View
            if (changed) header?.let {
                diagnostics.record(it, "group-boundary", "entry=minimized phase=before current=$current requested=$requested changed=true outcome=release")
                release(it, "minimized")
            }
            else header?.let { diagnostics.record(it, "group-boundary",
                "entry=minimized current=$current requested=$requested changed=false outcome=host") }
            changed
        }, { chain, changed, result ->
            if (changed == true) reapply(requireNotNull(chain.thisObject), "group-minimized")
            result
        }, { _, _, _ -> })
    }

    fun markInstalled(value: Boolean) { installed = value }
    fun clear() {
        var failure: Throwable? = null
        for (root in active.keys.toList()) try { restore(root) }
        catch (error: Exception) { if (failure == null) failure = error }
        catch (error: LinkageError) { if (failure == null) failure = error }
        try { summaries.clear() }
        catch (error: Exception) { if (failure == null) failure = error }
        catch (error: LinkageError) { if (failure == null) failure = error }
        // Failed restorations retain their records; no finally { maps.clear() }.
        failure?.let { throw it }
    }
}
