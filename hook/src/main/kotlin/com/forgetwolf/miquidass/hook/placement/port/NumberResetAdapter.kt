package com.forgetwolf.miquidass.hook.placement.port

import android.os.Looper
import android.view.MotionEvent
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook

/** Native reset TOP listener owns cleanup; no synthetic screen intent or mode enum writes. */
internal class NumberResetAdapter(private val engine: BaseHook, private val access: HostAccess) {
    private class Ticket(val owner: KeyguardPlacementOwner, val top: Int, val bound: Float,
                         var own: Int, var previous: Float) {
        var listener: Any? = null
    }
    private val scope = KeyguardPlacementScope(access)
    private var active: Ticket? = null
    private val resets = ThreadLocal<MutableList<Ticket?>>()
    private val setters = ThreadLocal<MutableList<Ticket?>>()
    private val callbacks = ThreadLocal<MutableList<Ticket?>>()
    private var publishing: Ticket? = null
    private fun main() = Looper.myLooper() == Looper.getMainLooper()
    private fun int(o: Any, method: String) = (access.call(o, method) as Number).toInt()
    private fun over(stack: Any, top: Boolean) = (stack.javaClass.getMethod("getCurrentOverScrollAmount",
        Boolean::class.javaPrimitiveType).invoke(stack, top) as Number).toFloat()
    private fun push(local: ThreadLocal<MutableList<Ticket?>>, t: Ticket?) {
        (local.get() ?: mutableListOf<Ticket?>().also(local::set)).add(t)
    }
    private fun pop(local: ThreadLocal<MutableList<Ticket?>>): Ticket? {
        val frames = local.get() ?: return null
        val t = if (frames.isEmpty()) null else frames.removeAt(frames.lastIndex)
        if (frames.isEmpty()) local.remove()
        return t
    }
    private fun eligible(t: Ticket): Boolean = t.owner.stillSelected() &&
        scope.rejection(t.owner, fling = true, allowDozeTransition = true, allowScreenOff = true) == null &&
        access.field(t.owner.stack, "mIsBeingDragged") == false &&
        int(t.owner.stack, "getTopPadding") == t.top && access.number(t.owner.bounds, "top") == t.bound &&
        over(t.owner.stack, false) == 0f && int(t.owner.stack, "getOwnScrollY") == t.own

    private fun publish(t: Ticket, animated: Boolean) {
        if (active !== t) return
        if (!eligible(t)) { active = null; return }
        val next = over(t.owner.stack, true)
        val own = NumberResetPolicy.projection(t.previous, next)
        if (own == null) {
            t.owner.report("numberReset outcome=revoked prevOS=${t.previous} newOS=$next reason=nonmonotone-or-invalid")
            active = null
            return
        }
        t.previous = next
        // Permit only this exact own publication; reentrant input/animation still revokes active.
        t.own = own
        publishing = t
        try {
            t.owner.stack.javaClass.getMethod("setOwnScrollY", Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .invoke(t.owner.stack, false, animated, true, own)
        } catch (error: Exception) {
            if (active === t) active = null
            throw error
        } finally { publishing = null }
        if (active === t && !eligible(t)) active = null
    }

    fun install(loader: ClassLoader, select: (Any) -> KeyguardPlacementOwner?): AutoCloseable? =
        engine.transaction("placement.number-reset") {
            val nssl = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
            val panel = loader.loadClass("com.android.systemui.shade.NotificationPanelViewController")
            val injector = loader.loadClass("com.android.systemui.statusbar.notification.stack.StackStateAnimatorInjector")
            val listener = loader.loadClass("com.android.systemui.statusbar.notification.stack.StackStateAnimatorInjector\$animateOverScrollToAmount\$animConfig\$1")
            val property = loader.loadClass("miuix.animation.property.ValueProperty")
            val bool = Boolean::class.javaPrimitiveType!!
            val integer = Int::class.javaPrimitiveType!!
            val float = Float::class.javaPrimitiveType!!
            val ctor = listener.getDeclaredConstructor(injector, property, bool, bool)
            check(listener.getDeclaredField("this\$0").type == injector &&
                listener.getDeclaredField("\$property").type == property &&
                listener.getDeclaredField("\$onTop").type == bool)
            val reset = panel.getDeclaredMethod("resetViews", bool)
            val setter = nssl.getDeclaredMethod("setOverScrollAmount", float, bool, bool, bool, bool)
            val ownSetter = nssl.getDeclaredMethod("setOwnScrollY", bool, bool, bool, integer)
            val update = listener.getDeclaredMethod("onUpdate", Any::class.java, Collection::class.java)
            val cancel = listener.getDeclaredMethod("onCancel", Any::class.java)
            val complete = listener.getDeclaredMethod("onComplete", Any::class.java)
            val scroller = loader.loadClass("com.miui.systemui.notification.widget.OverScroller")
            val start = scroller.getDeclaredMethod("startFolmeScroll", integer, integer, integer, integer,
                loader.loadClass("miuix.animation.utils.EaseManager\$EaseStyle"))
            val abort = scroller.getDeclaredMethod("abortAnimation")
            val touch = nssl.getDeclaredMethod("onScrollTouch", MotionEvent::class.java)
            val keyguard = loader.loadClass("com.android.keyguard.panel.KeyguardPanelViewController")
            val screen = keyguard.getDeclaredMethod("startNotificationWakeAnimation", bool,
                loader.loadClass("com.miui.systemui.notification.view.NotificationScreenOnOffAodType"))
            observe(reset, "reset-scope") { chain, phase ->
                if (main()) {
                    if (phase == "before") {
                        // Null frame masks nesting and failed eligibility reads.
                        push(resets, null)
                        active = null
                        val controller = access.field(requireNotNull(chain.thisObject), "mNotificationStackScrollLayoutController")
                        val stack = access.field(controller, "mView")
                        val nsslInjector = access.field(access.call(stack, "getNsslInjector"), "nsslControllerInjector")
                        val vm = access.lazy(access.field(nsslInjector, "notifContainerViewModel"))
                        val owner = select(access.lazy(access.field(vm, "notifContainerRefactor")))
                        if (owner != null && owner.stack === stack &&
                            (access.value(access.call(vm, "getCurrentsStackState")) as Enum<*>).name == "NUMBER") {
                            val t = Ticket(owner, int(stack, "getTopPadding"), access.number(owner.bounds, "top"),
                                int(stack, "getOwnScrollY"), over(stack, true))
                            if (NumberResetPolicy.paired(t.own, t.previous) && eligible(t)) {
                                active = t
                                resets.get()!![resets.get()!!.lastIndex] = t
                                owner.report("numberReset outcome=begin own=${t.own} topOS=${t.previous}")
                            }
                        }
                    } else {
                        val t = pop(resets)
                        if (active === t && t != null && (phase != "after" || t.listener == null)) active = null
                    }
                }
            }
            observe(setter, "top-request") { chain, phase ->
                if (main()) {
                    if (phase == "before") {
                        push(setters, null)
                        if (chain.getArg(1) == true) {
                            val t = resets.get()?.lastOrNull()
                            val matching = callbacks.get().isNullOrEmpty() && t != null && active === t && t.owner.stack === chain.thisObject &&
                                chain.getArg(0) == 0f && eligible(t)
                            if (matching) setters.get()!![setters.get()!!.lastIndex] = t
                            else if (callbacks.get()?.lastOrNull() !== active || chain.getArg(2) != false ||
                                chain.getArg(3) != false) active = null
                        }
                    } else {
                        val t = pop(setters)
                        if (t != null && active === t) {
                            if (phase != "after") active = null
                            else if (t.listener == null) { publish(t, false); if (active === t) active = null }
                        }
                    }
                }
            }
            observe(ctor, "listener-identity") { chain, phase ->
                if (main() && phase == "after") {
                    val t = setters.get()?.lastOrNull()
                    if (t != null && active === t && chain.getArg(2) == true && eligible(t)) {
                        val source = requireNotNull(chain.getArg(0))
                        if (access.field(source, "hostLayout") === t.owner.stack &&
                            chain.getArg(1) === access.field(source, "OVER_SCROLL_AMOUNT_TOP")) {
                            if (t.listener != null) active = null else {
                                t.listener = chain.thisObject
                                t.owner.report("numberReset outcome=listener-acquired")
                            }
                        }
                    }
                }
            }
            observe(update, "reset-frame") { chain, phase ->
                if (main()) {
                    if (phase == "before") {
                        val t = active?.takeIf { it.listener === chain.thisObject }
                        push(callbacks, t)
                    } else {
                        val t = pop(callbacks)
                        if (t != null && active === t) {
                            if (phase == "after") publish(t, true) else active = null
                        }
                    }
                }
            }
            observe(cancel, "cancel") { chain, phase ->
                if (main() && phase == "before" && active?.listener === chain.thisObject) {
                    active?.owner?.report("numberReset outcome=cancelled")
                    active = null
                }
            }
            observe(complete, "complete") { chain, phase ->
                if (main() && phase == "before") {
                    val t = active?.takeIf { it.listener === chain.thisObject }
                    if (t != null) {
                        try {
                            if (over(t.owner.stack, true) == 0f) {
                                publish(t, true)
                                if (active === t) t.owner.report("numberReset outcome=completed own=${t.own} topOS=0")
                            }
                        }
                        finally { if (active === t) active = null }
                    }
                }
            }
            observe(ownSetter, "own-owner") { chain, phase ->
                if (main() && phase == "before") {
                    val t = active
                    if (t != null && chain.thisObject === t.owner.stack &&
                        !(publishing === t && chain.getArg(3) == t.own)) active = null
                }
            }
            for ((method, name) in listOf(start to "new-scroll", abort to "abort", touch to "touch", screen to "screen"))
                observe(method, name) { _, phase -> if (main() && phase == "before") active = null }
        }?.let { handle -> AutoCloseable {
            active = null
            try { handle.close() } finally { resets.remove(); setters.remove(); callbacks.remove() }
        } }
}
