package com.forgetwolf.miquidass.hook.placement.port

import android.content.Context
import android.content.res.Resources
import android.view.View
import android.view.ViewGroup
import com.forgetwolf.miquidass.core.legacy.Hyper3Capacity
import com.forgetwolf.miquidass.hook.compat.HostAccess

/** Host measurement only; capacity decisions live in the translated H3 algorithm. */
class Hyper3CapacityAdapter(private val loader: ClassLoader, private val access: HostAccess,
    private val onReport: (String) -> Unit) {
    private val viewType = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableView")
    private val rowType = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow")
    private val mediaType = loader.loadClass("com.android.systemui.statusbar.notification.mediacontrol.MiuiMediaHeaderView")
    private val mediaContainerType = loader.loadClass("com.android.systemui.statusbar.notification.stack.MediaContainerView")
    private val manager = loader.loadClass("com.miui.systemui.interfacesmanager.InterfacesImplManager")
    private val panelInterface = loader.loadClass("com.miui.interfaces.keyguard.IKeyguardPanelViewInjector")
    private val gxzw = loader.loadClass("com.miui.keyguard.biometrics.fod.MiuiGxzwUtils")
    private val configs = loader.loadClass("com.miui.utils.configs.MiuiConfigs")
    private val keyguardUtils = loader.loadClass("com.miui.systemui.util.BaseKeyguardUtils")
    @Volatile var ready = false
        private set
    fun invalidate() { ready = false }
    private var lastReport = ""

    fun preflight() {
        manager.getMethod("getImpl", Class::class.java)
        gxzw.getMethod("caculateGxzwIconSize", Context::class.java)
        gxzw.getDeclaredField("GXZW_ICON_Y")
        gxzw.getDeclaredField("mGxzwIconYOffset")
        configs.getDeclaredField("GXZW_SENSOR")
        keyguardUtils.getMethod("isGxzwLowPosition")
        viewType.getMethod("getMinHeight", Boolean::class.javaPrimitiveType)
        rowType.getMethod("setSaveSpaceOnLockscreen", Boolean::class.javaPrimitiveType)
        loader.loadClass("com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm")
            .getMethod("getGapForLocation", Float::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
    }

    private fun invoke(owner: Any, name: String, types: Array<Class<*>>, vararg args: Any?): Any? =
        owner.javaClass.getMethod(name, *types).apply { isAccessible = true }.invoke(owner, *args)
    private fun height(view: Any, name: String) = (access.call(view, name) as Number).toFloat()
    private fun staticField(type: Class<*>, name: String): Any = requireNotNull(type.getDeclaredField(name)
        .apply { isAccessible = true }.get(null))
    private fun resource(context: Context, name: String, type: String): Int =
        context.resources.getIdentifier(name, type, context.packageName).also { require(it != 0) { "Missing $type/$name" } }

    private fun bucket(view: View): Pair<String, Any?> = when {
        mediaType.isInstance(view) -> "media" to null
        mediaContainerType.isInstance(view) -> "media-container" to null
        rowType.isInstance(view) -> "row" to access.field(access.call(view, "getEntry"), "bucket")
        else -> view.javaClass.name to null
    }

    /** H3 beginsSection/getGapForLocation, adapted to H4's three-argument gap accessor. */
    fun sectionGap(algorithm: Any, current: View, previous: View?, fractionToShade: Float): Float {
        if (previous == null || current.javaClass.name.endsWith("FooterView") ||
            previous.javaClass.name.endsWith("SectionHeaderView")) return 0f
        val begins = mediaType.isInstance(current) || mediaContainerType.isInstance(current) ||
            current.javaClass.name == "com.android.systemui.statusbar.notification.zen.ZenModeView" ||
            bucket(current) != bucket(previous)
        if (!begins) return 0f
        return (invoke(algorithm, "getGapForLocation", arrayOf(Float::class.javaPrimitiveType!!,
            Boolean::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!), fractionToShade, true, false) as Number).toFloat()
    }

    fun calculate(binder: Any, extraShelf: Boolean): Int {
        try {
            val controller = access.field(binder, "controller")
            val stack = access.field(controller, "mView") as ViewGroup
            val calculator = access.field(binder, "notificationStackSizeCalculator")
            val context = stack.context
            val panelInjector = manager.getMethod("getImpl", Class::class.java).invoke(null, panelInterface)
            val panel = access.call(requireNotNull(panelInjector), "getKeyguardPanelViewController")
            val bottomInjector = access.nullableField(panel, "keyguardBottomAreaInjector")
            val bottomView = bottomInjector?.let { access.nullableField(it, "mKeyguardBottomAreaView") } as? View
            fun bottomChildTop(name: String): Float? = bottomView?.findViewById<View>(resource(context, name, "id"))?.top?.toFloat()
            var fingerprint: Float? = null
            if (staticField(configs, "GXZW_SENSOR") as Boolean) {
                gxzw.getMethod("caculateGxzwIconSize", Context::class.java).invoke(null, context)
                val y = (staticField(gxzw, "GXZW_ICON_Y") as Number).toFloat()
                val offset = (staticField(gxzw, "mGxzwIconYOffset") as Number).toFloat()
                fingerprint = y + minOf(0f, offset)
                if (keyguardUtils.getMethod("isGxzwLowPosition").invoke(null) == true) {
                    fingerprint = bottomChildTop("custom_lockscreen_button") ?: fingerprint
                }
            }
            val magazine = access.nullableField(access.field(panel, "lockScreenMagazineController"), "mLockScreenMagazinePre")
            val magazineHeight = magazine?.let { height(it, "getRemoteViewYHeight") } ?: 0f
            val bypass = access.field(stack.let { access.field(it, "mAmbientState") }, "mBypassController")
            val top = if (access.call(bypass, "getBypassEnabled") == true)
                height(stack, "getIntrinsicPadding") - stack.top
            else height(access.field(panel, "keyguardClockInjector"), "getClockBottom")
            require(stack.height > 0 && top.isFinite() && top > 0f)
            val available = Hyper3Capacity.available(stack.height.toFloat(), stack.bottom.toFloat(), top,
                fingerprint, magazineHeight, if (bottomView == null) null else bottomChildTop("keyguard_indication_area") ?: 0f)
            val shelf = invoke(stack, "getShelf", emptyArray())?.let { height(it, "getIntrinsicHeight") } ?: 0f
            val algorithm = access.field(stack, "mStackScrollAlgorithm")
            val ambient = access.field(stack, "mAmbientState")
            val fraction = access.number(ambient, "mFractionToShade")
            val divider = maxOf(1f, context.resources.getDimensionPixelSize(resource(context, "notification_divider_height", "dimen")).toFloat())
            val children = (0 until stack.childCount).map(stack::getChildAt).filter { child ->
                child.visibility != View.GONE && viewType.isInstance(child) &&
                    invoke(calculator, "isShowable", arrayOf(viewType, Boolean::class.javaPrimitiveType!!), child, true) == true
            }
            val rows = children.mapIndexed { index, child ->
                val full = height(child, "getHeightWithoutLockscreenConstraints")
                val minimum = (invoke(child, "getMinHeight", arrayOf(Boolean::class.javaPrimitiveType!!), true) as Number).toFloat()
                val keepFull = rowType.isInstance(child) &&
                    (access.call(access.call(child, "getEntry"), "isStickyAndNotDemoted") == true ||
                        access.call(child, "isPromotedOngoing") == true)
                val gap = if (index == 0) 0f else divider + sectionGap(algorithm, child, children[index - 1], fraction)
                Hyper3Capacity.Row(full, minimum, gap, keepFull)
            }
            val media = access.call(access.field(calculator, "mediaDataManager"), "hasActiveMedia") == true
            val split = invoke(access.field(calculator, "splitShadeStateController"), "shouldUseSplitNotificationShade",
                arrayOf(Resources::class.java), context.resources) == true
            val maximum = context.resources.getInteger(resource(context, "keyguard_max_notification_count", "integer"))
            val result = Hyper3Capacity.count(rows, available, shelf, extraShelf, media && !split, maximum)
            // H3 leaves existing compact flags alone when no space calculation can run.
            if (available + (if (extraShelf) shelf else 0f) > 0f) {
                access.setField(calculator, "saveSpaceOnLockscreen", result.saveSpace)
                children.filter(rowType::isInstance).forEach { child ->
                    invoke(child, "setSaveSpaceOnLockscreen", arrayOf(Boolean::class.javaPrimitiveType!!), result.saveSpace)
                }
            }
            ready = true
            val report = "hyper3.capacity: available=$available children=${children.size} count=${result.count} compact=${access.field(calculator, "saveSpaceOnLockscreen")} minimum=${rows.sumOf { (it.minimum + it.gapBefore).toDouble() }}"
            if (report != lastReport) { lastReport = report; onReport(report) }
            return result.count
        } catch (error: Exception) {
            ready = false
            throw error
        } catch (error: LinkageError) {
            ready = false
            throw error
        }
    }
}
