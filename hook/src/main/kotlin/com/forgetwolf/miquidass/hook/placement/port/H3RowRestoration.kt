package com.forgetwolf.miquidass.hook.placement.port

import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess

/** Restore only group side effects omitted by H4's whole-calculator bypass. */
class H3RowRestoration(loader: ClassLoader) {
    private val access = HostAccess()
    private val row = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow")
    private val view = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableView")
    private val info = loader.loadClass("com.miui.systemui.notification.view.NotificationRowStackingInfo")
    private val injector = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableViewInjector")
    private val empty = info.getField("EMPTY").get(null)
    private val f = Float::class.javaPrimitiveType!!
    private val background = injector.getDeclaredMethod("resetGroupBackgroundStackingInfo", row)
    private val apply = injector.getDeclaredMethod("applyViewStackingInfo", view, info, f, f, f, f)
    private val header = injector.getDeclaredMethod("updateHeaderStackingInfo", f, info, row, f)
    private val dimming = injector.getDeclaredMethod("updateDimmingAndVisible", info)
    private fun number(owner: Any, getter: String) = (access.call(owner, getter) as Number).toFloat()

    /** Called before returning EMPTY. The caller still applies the current row exactly once. */
    fun restore(current: Any, calculator: Any) {
        if (!row.isInstance(current)) return
        val parent = if (access.call(current, "isChildInGroup") == true)
            access.call(current, "getParentRow") else current
        if (access.call(parent, "isGroupParent") != true) return
        val children = access.call(parent, "getAttachedChildren") as List<*>
        background.invoke(null, parent)
        val container = access.call(parent, "getChildrenContainer")
        val area = access.nullableField(access.field(container, "mInjector"), "iconArea") as? View
        // Same neutral reset as H4 handleNormalNotification, not a new position policy.
        area?.apply { translationX = 0f; translationY = 0f; scaleX = 1f; scaleY = 1f; clipBounds = null }
        val ambient = access.lazy(access.field(calculator, "ambientState"))
        val first = children.firstOrNull()
        if (first != null) {
            val parentY = (parent as View).translationY + number(parent, "getExtTranslationY")
            header.invoke(access.call(first, "getInjector"), parentY, empty, parent, access.number(ambient, "mStackY"))
        }
        children.filterNotNull().forEach { child ->
            background.invoke(null, child)
            if (child !== current) {
                val v = child as View
                apply.invoke(null, child, empty,
                    v.translationY + number(child, "getExtTranslationY"),
                    v.scaleX * number(child, "getExtScaleX"),
                    v.scaleY * number(child, "getExtScaleY"),
                    number(child, "getExtTranslationZ"))
                dimming.invoke(access.call(child, "getInjector"), empty)
            }
        }
    }
}
