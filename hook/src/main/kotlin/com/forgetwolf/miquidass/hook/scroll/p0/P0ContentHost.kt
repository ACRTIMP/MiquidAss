package com.forgetwolf.miquidass.hook.scroll.p0

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import com.forgetwolf.miquidass.hook.compat.HostAccess
import java.lang.reflect.Method

/** Explicit inspected H4 contracts; computes no replacement geometry of its own. */
internal class P0ContentHost(loader: ClassLoader) {
    val heightInputs = P0HeightInputGuard()
    val access = HostAccess()
    val nssl = loader.loadClass(P0ContentCaller.NSSL)
    val calculator = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackSizeCalculator")
    val contentView = loader.loadClass("com.android.systemui.statusbar.notification.row.NotificationContentView")
    private val visibleChild = contentView.getDeclaredMethod("getViewForVisibleType", Int::class.javaPrimitiveType).apply { isAccessible = true }
    private val aod = loader.loadClass("com.android.systemui.statusbar.notification.fullaod.NotifiFullAodController")
    private val aodAnimating = aod.getDeclaredField("mIsAnimating").apply { isAccessible = true }
    private val aodDark = aod.getDeclaredField("mDarkMode").apply { isAccessible = true }
    /** Only read primitive View state; do not invoke another height getter or measure. */
    fun beginHeightInput(layout: Any, index: Int): View? {
        if (!heightInputs.active || index != 0) return null
        val child = visibleChild.invoke(layout, index) as View
        if (child.height > 0 || child.isLaidOut) return null
        val injector = access.field(layout, "mInjector")
        return child.takeIf { P0HeightInputGuard.aodFallback(index, child.height, child.isLaidOut,
            access.nullableField(injector, "notifiFullAodController") != null,
            aodAnimating.getBoolean(null), aodDark.getBoolean(null)) }
    }
    fun endHeightInput(child: View?, original: Any?, completed: Boolean) {
        if (child == null) return
        if (!completed) heightInputs.reject(P0HeightInputGuard.UNVERIFIED)
        else if (child.measuredHeight == View.MEASURED_SIZE_MASK &&
            (original as? Number)?.toInt() == View.MEASURED_SIZE_MASK)
            heightInputs.reject(P0HeightInputGuard.AOD_MEASURED_MASK)
    }
    private val expandable = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableView")
    private val methodCache = mutableMapOf<Pair<Class<*>, String>, Method>()
    private val min = expandable.getMethod("getMinHeight", Boolean::class.javaPrimitiveType)
    private val showable = calculator.getDeclaredMethod("isShowable", expandable, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
    private val sequence = calculator.getDeclaredMethod("computeHeightPerNotificationLimit", nssl, Float::class.javaPrimitiveType).apply { isAccessible = true }
    private val interpolate = nssl.getDeclaredMethod("calculateInterpolatedStackHeight", Float::class.javaPrimitiveType,
        Float::class.javaPrimitiveType).apply { isAccessible = true }
    fun interpolated(stack: Any, end: Float, fraction: Float): Float = (interpolate.invoke(stack, end, fraction) as Number).toFloat()
    private val gap by lazy {
        loader.loadClass(P0ReadPolicy.SSA).getDeclaredMethod("getGapHeightForChild", expandable, expandable).apply { isAccessible = true }
    }
    fun invoke(owner: Any, name: String): Any? = methodCache.getOrPut(owner.javaClass to name) {
        var type: Class<*>? = owner.javaClass
        var result: Method? = null
        while (type != null && result == null) {
            result = try { type.getDeclaredMethod(name) } catch (_: NoSuchMethodException) { null }
            type = type.superclass
        }
        requireNotNull(result).apply { isAccessible = true }
    }.invoke(owner)
    fun number(owner: Any, name: String): Float = (invoke(owner, name) as Number).toFloat()
    fun int(owner: Any, name: String): Int = (access.field(owner, name) as Number).toInt()
    fun ambient(stack: Any): Any = access.field(stack, "mAmbientState")
    fun calc(stack: Any): Any = access.field(stack, "mNotificationStackSizeCalculator")
    fun shelf(stack: Any): Any? = access.nullableField(stack, "mShelf")
    fun scrim(stack: Any): Int = (invoke(stack, "getScrimTopPaddingOrZero") as Number).toInt()
    fun shelfHeight(stack: Any): Float = shelf(stack)?.let { number(it, "getIntrinsicHeight") } ?: 0f
    fun expected(stack: ViewGroup): List<View> = (0 until stack.childCount).map { stack.getChildAt(it) }
        .filter { it.visibility != View.GONE && it !== shelf(stack) }
    fun lastShowable(stack: ViewGroup): View? {
        val calc = calc(stack); val lock = invoke(calc, "onLockscreen") as Boolean
        return (0 until stack.childCount).reversed().map { stack.getChildAt(it) }
            .firstOrNull { showable.invoke(calc, it, lock) == true }
    }
    fun snapshot(stack: ViewGroup): P0ContentPolicy.Snapshot {
        val checked = heightInputs.check { snapshotInputs(stack) }
        return checked.value.copy(inputIssue = checked.issue)
    }
    private fun snapshotInputs(stack: ViewGroup): P0ContentPolicy.Snapshot {
        val calc = calc(stack)
        val lock = invoke(calc, "onLockscreen") as Boolean
        val all = (0 until stack.childCount).map { stack.getChildAt(it) }
        val rows = all.map { view ->
            val show = showable.invoke(calc, view, lock) as Boolean
            // Non-showable rows still participate in identity/visibility checks, not F summation.
            val values = if (show) listOf(view.visibility, number(view, "getHeightWithoutLockscreenConstraints"),
                (min.invoke(view, true) as Number).toFloat(), number(view, "getIntrinsicHeight")) else listOf(view.visibility)
            // isShowable excludes GONE, not INVISIBLE. Stacking toggles 0/4 without
            // changing height inputs. Keep raw visibility for same-update F guards.
            val windowValues = if (show && view.visibility in listOf(View.VISIBLE, View.INVISIBLE)) values.drop(1) else null
            P0ContentPolicy.RowInput(view, show, values, windowValues)
        }
        val algorithm = access.field(stack, "mStackScrollAlgorithm")
        val shown = rows.filter { it.showable }
        val gaps = shown.indices.drop(1).map { i -> (gap.invoke(algorithm, shown[i].identity, shown[i - 1].identity) as Number).toFloat() }
        val divider = access.field(access.field(calc, "dividerHeight\$delegate"), "value") as Number
        val amb = ambient(stack)
        val globals = listOf<Any>(calc, amb, lock, access.field(calc, "saveSpaceOnLockscreen"),
            divider.toFloat(), gaps, shelf(stack) ?: "no_shelf", shelfHeight(stack), scrim(stack),
            int(stack, "mMaxDisplayedNotifications"), int(stack, "mMaxLayoutHeight"), stack.height, stack.width,
            number(stack, "getIntrinsicPadding"), number(stack, "getTopPadding"), int(stack, "mBottomPadding"),
            access.field(amb, "mFractionToShade"), stack.resources.configuration.toString())
        return P0ContentPolicy.Snapshot(rows, globals)
    }
    fun full(calc: Any, stack: Any, shelf: Float): P0ContentPolicy.Full {
        val checked = heightInputs.check { fullInputs(calc, stack, shelf) }
        return checked.value.copy(inputIssue = checked.issue)
    }
    private fun fullInputs(calc: Any, stack: Any, shelf: Float): P0ContentPolicy.Full {
        val seq = requireNotNull(sequence.invoke(calc, stack, shelf))
        val iterator = invoke(seq, "iterator") as Iterator<*>
        return P0ContentPolicy.full(iterator, { item ->
            P0ContentPolicy.HeightItem(access.number(item, "notifsHeight"), access.number(item, "notifsHeightSavingSpace"),
                access.number(item, "shelfHeightWithSpaceBefore"))
        })
    }
    fun optional(block: () -> Any?): String = try { block()?.toString()?.replace(' ', '_') ?: "unknown" }
        catch (_: Exception) { "unknown" } catch (_: LinkageError) { "unknown" }
    fun contentValues(stack: ViewGroup): Map<String, String> {
        val a = ambient(stack)
        return linkedMapOf(
            "intrinsic" to optional { access.field(stack, "mIntrinsicContentHeight") },
            "content" to optional { access.field(stack, "mContentHeight") },
            "scrollRange" to optional { invoke(stack, "getScrollRange") },
            "ownScrollY" to optional { access.field(stack, "mOwnScrollY") },
            "ambientContent" to optional { access.field(a, "mContentHeight") },
            "mScrollable" to optional { access.field(stack, "mScrollable") },
            "maxLayoutHeight" to optional { access.field(stack, "mMaxLayoutHeight") },
            "stackEnd" to optional { access.field(a, "mStackEndHeight") },
            "stackHeight" to optional { access.field(a, "mStackHeight") })
    }
    fun render(values: Map<String, String>?, suffix: String = ""): String =
        (values ?: listOf("intrinsic", "content", "scrollRange", "ownScrollY", "ambientContent", "mScrollable", "maxLayoutHeight", "stackEnd", "stackHeight")
            .associateWith { "unknown" }).entries.joinToString(" ") { "${it.key}$suffix=${it.value}" }
    fun content(stack: ViewGroup): String = render(contentValues(stack))
    /** Bounded caller only. No row traversal, measurement, inner-height or range getter. */
    fun phaseFields(stack: ViewGroup): Map<String, String> {
        val ambient = ambient(stack)
        fun field(name: String) = optional { access.field(ambient, name) }
        return linkedMapOf(
            "status" to field("mStatusBarState"), "dozing" to field("mDozing"),
            "dozeAmount" to field("mDozeAmount"), "fractionToShade" to field("mFractionToShade"),
            "bypass" to optional { access.call(access.field(ambient, "mBypassController"), "getBypassEnabled") },
            "interactiveNow" to optional { access.field(access.field(access.field(stack, "mController"), "mNsslControllerInjector"), "isInteractive") },
            "hostS" to optional { access.field(access.lazy(access.field(access.field(calc(stack), "notificationStackSizeCalculatorInjector"), "keyguardNotifRepository")), "isScrollingEnabledOnKeyguard") },
            "layoutHeight" to field("mLayoutHeight"), "layoutMinHeight" to field("mLayoutMinHeight"),
            "ambientTopPadding" to field("mTopPadding"), "dozePulseHeight" to field("mPulseHeight"),
            "hideAmount" to field("mHideAmount"), "pulsing" to field("mPulsing"),
            "pulseExpanding" to optional { access.call(ambient, "isPulseExpanding") },
            "maxDisplayedNow" to optional { access.field(stack, "mMaxDisplayedNotifications") },
            "qsFractionNow" to optional { invoke(stack, "getQsExpansionFraction") },
            "skipHeightNow" to optional { invoke(stack, "shouldSkipHeightUpdate") })
    }
    fun rowBounds(view: View): String {
        val p = IntArray(2); view.getLocationOnScreen(p)
        val visible = Rect(); val intersects = view.getGlobalVisibleRect(visible)
        val state = access.call(view, "getViewState")
        return "rowId=${System.identityHashCode(view)} visibility=${view.visibility} " +
            "hidden=${optional { access.field(state, "hidden") }} inShelf=${optional { access.field(state, "inShelf") }} " +
            "screenBounds=${p[0]},${p[1]},${p[0] + view.width},${p[1] + view.height} " +
            "globalVisible=$intersects globalRect=${visible.left},${visible.top},${visible.right},${visible.bottom} " +
            "clipTop=${optional { invoke(view, "getClipTopAmount") }} clipBottom=${optional { invoke(view, "getClipBottomAmount") }} " +
            "boundsSource=current_view_not_future_viewstate reachVerified=unknown"
    }
}
