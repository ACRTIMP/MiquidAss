package com.forgetwolf.miquidass.hook.cards

import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook

/** Standard hybrid summary only. Private/public slots, membership and group input stay distinct. */
internal class GroupSummaryGeometry(
    loader: ClassLoader,
    private val access: HostAccess,
    private val diagnostics: CardDiagnostics,
    private val targetStart: (View) -> Int?,
) {
    private val contentType = loader.loadClass("com.android.systemui.statusbar.notification.row.NotificationContentView")
    private val hybridType = loader.loadClass("com.android.systemui.statusbar.notification.row.HybridNotificationView")
    private val replace = contentType.getDeclaredMethod("setSingleLineView", hybridType)
    private val membership = contentType.getDeclaredMethod("setIsChildInGroup", Boolean::class.javaPrimitiveType!!)
    private val padding = GroupSummaryPadding()

    init {
        for (field in listOf("mContainingNotification", "mSingleLineView", "mIsChildInGroup"))
            contentType.getDeclaredField(field)
        val row = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow")
        for (field in listOf("mPrivateLayout", "mPublicLayout", "mNotificationParent", "mChildrenContainer"))
            row.getDeclaredField(field)
    }

    private fun restore(root: View) {
        val tracked = padding.tracked(root)
        padding.restore(root, root.paddingStart) { start ->
            root.setPaddingRelative(start, root.paddingTop, root.paddingEnd, root.paddingBottom)
        }
        if (tracked) diagnostics.record(root, "group-summary", "outcome=restored start=${root.paddingStart}")
    }

    fun sync(content: Any, source: String) {
        val root = access.nullableField(content, "mSingleLineView") as? View ?: return
        // Conversation and Metric extend HybridNotificationView; neither shares this XML contract.
        if (root.javaClass != hybridType) { restore(root); return }
        val row = access.nullableField(content, "mContainingNotification")
        val slot = when {
            row == null -> "unknown"
            access.nullableField(row, "mPrivateLayout") === content -> "private"
            access.nullableField(row, "mPublicLayout") === content -> "public"
            else -> "unknown"
        }
        val parent = row?.let { access.nullableField(it, "mNotificationParent") }
        val container = parent?.let { access.nullableField(it, "mChildrenContainer") } as? View
        val target = if (slot != "unknown" && root.parent === content &&
            access.field(content, "mIsChildInGroup") == true && container != null &&
            access.nullableField(container, "mContainingNotification") === parent) targetStart(container) else null
        if (target == null || container == null) {
            restore(root)
            return
        }
        padding.apply(root, container, target, { root.paddingStart }) { start ->
            root.setPaddingRelative(start, root.paddingTop, root.paddingEnd, root.paddingBottom)
        }
        diagnostics.record(root, "group-summary", "source=$source outcome=adapted slot=$slot " +
            "group=${System.identityHashCode(container)} start=${root.paddingStart} target=$target")
    }

    fun syncGroup(container: View) {
        // Only the host's current children, no content measurement or notification-text reads.
        val children = access.field(container, "mAttachedChildren") as List<*>
        for (row in children.toList().filterNotNull()) {
            for (name in listOf("mPrivateLayout", "mPublicLayout"))
                access.nullableField(row, name)?.let { sync(it, "group-input") }
        }
    }

    fun restoreGroup(container: View) = restoreAll(padding.roots(container))
    fun clear() = restoreAll(padding.roots())

    private fun restoreAll(roots: List<Any>) {
        var failure: Throwable? = null
        for (root in roots) try { restore(root as View) }
        catch (error: Exception) { if (failure == null) failure = error }
        catch (error: LinkageError) { if (failure == null) failure = error }
        failure?.let { throw it }
    }

    fun install(installation: BaseHook.Installation) {
        installation.observe(replace, "group-summary-replace") { chain, phase ->
            val content = requireNotNull(chain.thisObject)
            if (phase == "before") {
                val old = access.nullableField(content, "mSingleLineView") as? View
                if (old != null && old !== chain.getArg(0)) restore(old)
            } else if (phase == "after") sync(content, "replace")
        }
        installation.observe(membership, "group-summary-membership") { chain, phase ->
            val content = requireNotNull(chain.thisObject)
            if (phase == "before" && chain.getArg(0) == false && access.field(content, "mIsChildInGroup") == true) {
                (access.nullableField(content, "mSingleLineView") as? View)?.let(::restore)
            } else if (phase == "after") sync(content, "membership")
        }
    }
}
