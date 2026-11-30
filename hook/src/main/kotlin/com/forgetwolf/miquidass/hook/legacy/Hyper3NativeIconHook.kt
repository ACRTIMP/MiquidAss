package com.forgetwolf.miquidass.hook.legacy

import android.content.Context
import android.graphics.Rect
import android.util.TypedValue
import android.view.View
import android.widget.ImageView
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.reflect.Method
import java.util.WeakHashMap

/** H3 framework header geometry + retained H3 icon substitution, native style only. */
class Hyper3NativeIconHook(private val engine: BaseHook) {
    private val access = HostAccess()
    private data class Geometry(val width: Int, val height: Int, val left: Int, val top: Int, val right: Int, val bottom: Int, val savedPadding: Rect?)
    private val original = WeakHashMap<View, Geometry>()

    private fun restore(icon: ImageView, adjust: Method) {
        // Remove before invoking the host: its after-hook can synchronously re-enter.
        val saved = original.remove(icon) ?: return
        icon.layoutParams?.let { params ->
            params.width = saved.width; params.height = saved.height; icon.layoutParams = params
        }
        icon.setPadding(saved.left, saved.top, saved.right, saved.bottom)
        access.setField(icon, "mOriginalPadding", saved.savedPadding)
        // Do not leave a historical app/small padding choice over the current host state.
        adjust.invoke(icon)
    }

    private fun geometry(icon: ImageView, context: Context) {
        val params = icon.layoutParams ?: return
        original.getOrPut(icon) { Geometry(params.width, params.height,
            icon.paddingLeft, icon.paddingTop, icon.paddingRight, icon.paddingBottom,
            (access.nullableField(icon, "mOriginalPadding") as? Rect)?.let(::Rect)) }
        params.width = pixels(24f, context); params.height = pixels(24f, context)
        icon.layoutParams = params
        val padding = pixels(4f, context)
        val appIcon = access.nullableField(icon, "mAppIcon") != null
        if (appIcon) {
            // H3 stores XML padding for the later small-icon restoration.
            access.setField(icon, "mOriginalPadding", Rect(padding, padding, padding, padding))
            icon.setPadding(0, 0, 0, 0)
        } else icon.setPadding(padding, padding, padding, padding)
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        val wrapper = loader.loadClass("com.android.systemui.statusbar.notification.row.wrapper.NotificationHeaderViewWrapper")
        val settings = loader.loadClass("com.miui.systemui.notification.NotificationSettingsHelper")
        val google = settings.getDeclaredMethod("showGoogleStyle")
        val imageUtil = loader.loadClass("com.android.systemui.statusbar.notification.utils.NotifImageUtil")
        val notification = loader.loadClass("com.android.systemui.statusbar.notification.ExpandedNotification")
        val substitute = imageUtil.getDeclaredMethod("shouldSubstituteSmallIcon", notification)
        val apply = imageUtil.getDeclaredMethod("applyAppIconAllowCustom", Context::class.java,
            notification, ImageView::class.java, Boolean::class.javaPrimitiveType!!)
        val resolve = wrapper.getDeclaredMethod("resolveHeaderViews")
        val rowIcon = loader.loadClass("com.android.internal.widget.NotificationRowIconView")
        rowIcon.getDeclaredField("mAppIcon")
        rowIcon.getDeclaredField("mOriginalPadding")
        val adjust = rowIcon.getDeclaredMethod("adjustViewForIconStyle").apply { isAccessible = true }
        val restoreBackground = rowIcon.getDeclaredMethod("restoreBackground").apply { isAccessible = true }
        val restoreColors = rowIcon.getDeclaredMethod("restoreColors").apply { isAccessible = true }
        return engine.transaction("legacy.native-icon") {
            after(adjust, "h3-dynamic-padding") { chain, result ->
                if (google.invoke(null) == true) {
                    val icon = requireNotNull(chain.thisObject) as ImageView
                    // H3 removes padding/background only for a successfully loaded app icon.
                    // H4 also removes them for a standalone adaptive small icon.
                    if (access.nullableField(icon, "mAppIcon") == null) {
                        restoreBackground.invoke(icon)
                        restoreColors.invoke(icon)
                    }
                    geometry(icon, icon.context)
                } else restore(requireNotNull(chain.thisObject) as ImageView, adjust)
                result
            }
            after(resolve, "h3-header") { chain, result ->
                val owner = requireNotNull(chain.thisObject)
                val icon = access.nullableField(owner, "mIcon") as? ImageView
                if (icon != null) {
                    if (google.invoke(null) == true) {
                        val context = access.field(owner, "mContext") as Context
                        val row = access.field(owner, "mRow")
                        val entry = access.call(row, "getEntry")
                        val sbn = access.field(entry, "mSbn")
                        // H3 NotificationHeaderViewWrapper.resolveHeaderViews: substitute
                        // only when the retained policy says so (theme/hybrid/user fallback).
                        if (substitute.invoke(null, sbn) == true) apply.invoke(null, context, sbn, icon, false)
                        if (rowIcon.isInstance(icon)) geometry(icon, context)
                    } else {
                        restore(icon, adjust)
                    }
                }
                result
            }
        }
    }

    private fun pixels(dp: Float, context: Context) =
        (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.resources.displayMetrics) + 0.5f).toInt()
}
