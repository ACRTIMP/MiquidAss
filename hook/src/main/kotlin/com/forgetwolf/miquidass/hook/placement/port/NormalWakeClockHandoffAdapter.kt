package com.forgetwolf.miquidass.hook.placement.port

import android.os.Handler
import android.os.Looper
import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.ArgumentScope
import com.forgetwolf.miquidass.hook.engine.BaseHook.Replacement
import kotlin.math.abs

/** Prevent this reset's obsolete transition; reuse the host's synchronous layout/signature path. */
internal class NormalWakeClockHandoffAdapter(private val engine: BaseHook, private val access: HostAccess) {
    private class Frame(val panel: Any, val owner: KeyguardPlacementOwner, val clock: Any,
                        val container: Any, val top: Int, val bound: Float, val own: Int) {
        val exchange = NormalWakeExchange()
        var config: Any? = null
    }
    private val displays = NormalWakeScope<Frame>()
    private val resets = NormalWakeScope<Frame>()
    private val producers = NormalWakeScope<Frame>()
    private val notifications = NormalWakeScope<Frame>()
    private val scope = KeyguardPlacementScope(access)
    @Volatile private var failed = false
    private var reports = 0
    private fun main() = Looper.myLooper() == Looper.getMainLooper()
    private fun int(o: Any, method: String) = (access.call(o, method) as Number).toInt()
    private fun flag(o: Any, name: String) = access.field(o, name) == true
    private fun over(stack: Any, top: Boolean) = (stack.javaClass.getMethod("getCurrentOverScrollAmount",
        Boolean::class.javaPrimitiveType).invoke(stack, top) as Number).toFloat()
    private fun container(panel: Any): Any? =
        access.nullableField(access.field(panel, "keyguardClockInjector"), "keyguardClockView")
    private fun clock(panel: Any): Any? {
        val container = container(panel) ?: return null
        val helper = access.nullableField(container, "mAnimationHelper") ?: return null
        return access.nullableField(helper, "mClockAnima")
    }
    private fun idle(clock: Any) = !flag(clock, "folmeClockAnimRunning") && !flag(clock, "isAodAnimation")
    private fun report(message: String) {
        if (reports++ < 48) engine.log("normalWakeClock $message")
    }
    private fun fault(t: Frame, id: String, error: Throwable) {
        failed = true
        t.exchange.fail()
        // Even diagnostic failure after commitment must not fall through to the original again.
        try { engine.failure("placement.normal-wake-clock.$id", error) }
        catch (_: Exception) { } catch (_: LinkageError) { }
    }
    private fun same(t: Frame): Boolean {
        val panel = t.panel
        if ((access.value(access.field(access.field(t.owner.vm, "settingsRepository"), "defaultState")) as? Enum<*>)?.name != "LIST") return false
        if (!main() || clock(panel) !== t.clock ||
            container(panel) !== t.container ||
            access.nullableField(panel, "notificationStackScrollLayout") !== t.owner.stack || !t.owner.stillSelected()) return false
        if (scope.rejection(t.owner, fling = true, allowDozeTransition = true, allowScreenOff = true) != null ||
            access.call(access.field(panel, "keyguardCommonSettingObserver"), "getAodEnable") != false ||
            int(panel, "wakeupAnimationState") != 0 || access.field(panel, "statusBarState") != 1 ||
            access.field(panel, "isDefaultTheme") != true || flag(panel, "isFlipFold") ||
            flag(panel, "keyguardOccluded") || flag(panel, "keyguardBouncerShowing") ||
            flag(panel, "isGoingToDismissKeyguard") ||
            (access.field(panel, "editorState") as Enum<*>).name != "IDEL" || flag(t.clock, "mToAod")) return false
        val stack = t.owner.stack
        val ambient = access.field(stack, "mAmbientState")
        return int(stack, "getTopPadding") == t.top && access.number(t.owner.bounds, "top") == t.bound &&
            !flag(stack, "mIsBeingDragged") && !flag(stack, "mExpandingNotification") &&
            !flag(ambient, "mIsFlinging") && access.number(ambient, "mOverExpansion") == 0f &&
            access.call(access.field(ambient, "mBypassController"), "getBypassEnabled") == false &&
            over(stack, true) == 0f && over(stack, false) == 0f &&
            (access.value(access.call(t.owner.vm, "getCurrentsStackState")) as Enum<*>).name != "NUMBER"
    }

    fun install(loader: ClassLoader, select: (Any) -> KeyguardPlacementOwner?): AutoCloseable? =
        engine.transaction("placement.normal-wake-clock") {
            val panelType = loader.loadClass("com.android.keyguard.panel.KeyguardPanelViewController")
            val callback = loader.loadClass("com.android.keyguard.panel.KeyguardPanelViewController\$keyguardUpdateMonitorInjectorCallback\$1")
            val clockType = loader.loadClass("com.android.keyguard.clock.animation.allinone.AllInOneClockAnimation")
            val animState = loader.loadClass("miuix.animation.controller.AnimState")
            val animConfig = loader.loadClass("miuix.animation.base.AnimConfig")
            val change = loader.loadClass("com.miui.systemui.notification.data.repository.NotificationTopChangeType")
            val bool = Boolean::class.javaPrimitiveType!!
            val float = Float::class.javaPrimitiveType!!
            val display = callback.getDeclaredMethod("onDisplayStateOn")
            val reset = panelType.getDeclaredMethod("resetAnimationState")
            val producer = panelType.getDeclaredMethod("startNotificationWakeAnimation", bool,
                loader.loadClass("com.miui.systemui.notification.view.NotificationScreenOnOffAodType"))
            val notif = clockType.getDeclaredMethod("notifStateChange", float, bool, change)
            val update = clockType.getDeclaredMethod("updateClockComponentStyle",
                loader.loadClass("com.miui.interfaces.keyguard.data.ClockResult"), bool, change)
            val transform = clockType.getDeclaredMethod("transformClock", animState, animConfig)
            val complete = clockType.getDeclaredMethod("clockAnimationComplete")
            // This overload is inspected: lookup only, never creates/cleans a named target.
            val findTarget = loader.loadClass("miuix.animation.Folme").getDeclaredMethod("getTarget", Any::class.java)
            fun targetIdle(): Boolean {
                check(main())
                val target = findTarget.invoke(null, "all_in_one_clock") ?: return true
                val rawHandler = access.nullableField(target, "handler")
                if (rawHandler !is Handler) {
                    report("outcome=host reason=${if (rawHandler == null) "target-handler-null" else "target-handler-type"}")
                    return false
                }
                if (rawHandler.looper !== Looper.getMainLooper()) {
                    report("outcome=host reason=target-thread")
                    return false
                }
                val manager = access.field(target, "animManager")
                // Read-only quiescence gate. Never edit these queues or hook the scheduler.
                return listOf("mPrepareInfo", "mRunningInfo", "mTempTransMap", "mTempTransForUpdateMap")
                    .all { (access.field(manager, it) as Map<*, *>).isEmpty() } &&
                    (access.field(manager, "mWaitState") as Collection<*>).isEmpty()
            }
            fun candidate(panel: Any): Frame? {
                if (failed || !main()) return null
                val view = access.nullableField(panel, "notificationPanelView") as? View ?: return null
                if (view.visibility == View.VISIBLE) return null
                val clock = clock(panel) ?: return null
                if (clock.javaClass != clockType || !idle(clock) || !targetIdle()) return null
                val stack = access.nullableField(panel, "notificationStackScrollLayout") ?: return null
                val owner = select(stack) ?: return null
                if ((access.value(access.field(access.field(owner.vm, "settingsRepository"), "defaultState")) as? Enum<*>)?.name != "LIST") return null
                if (owner.stack !== stack) return null
                val own = int(stack, "getOwnScrollY")
                val range = int(stack, "getScrollRange")
                if (own <= 0 || own > range) return null
                val oldY = access.number(access.field(clock, "lockScreenStyle"), "clockTranslationY")
                if (!oldY.isFinite() || oldY >= 0f) return null
                val container = container(panel) ?: return null
                val t = Frame(panel, owner, clock, container,
                    int(stack, "getTopPadding"), access.number(owner.bounds, "top"), own)
                return t.takeIf { same(it) }
            }
            fun recover(t: Frame, normal: Boolean) {
                if (t.exchange.phase != NormalWakeExchange.Phase.SUPPRESSED) return
                try {
                    if (t.exchange.restore(normal, normal && same(t) && idle(t.clock) && targetIdle())) {
                        val fresh = access.field(t.clock, "clockLockScreenAnimState")
                        val config = requireNotNull(t.config)
                        access.setField(t.clock, "isAodAnimation", true)
                        transform.invoke(t.clock, fresh, config)
                        t.exchange.restored()
                    }
                    report("exit=${t.exchange.phase}")
                } catch (error: Exception) { fault(t, "restore", error) }
                catch (error: LinkageError) { fault(t, "restore-link", error) }
            }
            observe(display, "display") { chain, phase ->
                if (phase == "before") {
                    val nested = displays.active
                    displays.current?.exchange?.abandon()
                    displays.enter() // Reflection failure or nested display cannot expose its parent.
                    if (!nested) candidate(access.field(requireNotNull(chain.thisObject), "this\$0"))?.let(displays::select)
                } else {
                    val t = displays.leave()
                    if (t != null) recover(t, phase == "after")
                }
            }
            observe(reset, "reset") { chain, phase ->
                if (phase == "before") {
                    val nested = resets.active
                    resets.enter()
                    val t = displays.current
                    if (!nested && t != null && chain.thisObject === t.panel && same(t) && idle(t.clock) &&
                        targetIdle() && int(t.owner.stack, "getOwnScrollY") == t.own) resets.select(t)
                } else resets.leave()
            }
            replace(transform, "suppress-reset-transform") { chain ->
                val t = displays.current ?: return@replace null
                if (chain.thisObject !== t.clock) return@replace null
                if (t.exchange.phase == NormalWakeExchange.Phase.SYNCING) {
                    fault(t, "unexpected-transform", IllegalStateException("Native layout did not take its synchronous branch"))
                    return@replace null
                }
                if (resets.current !== t || t.exchange.phase != NormalWakeExchange.Phase.READY) {
                    t.exchange.abandon() // A different transition took ownership: do not restore over it.
                    return@replace null
                }
                if (!same(t) || flag(t.clock, "folmeClockAnimRunning") || !targetIdle() ||
                    !flag(t.clock, "isAodAnimation") || access.nullableField(t.clock, "mAnimationTracker") != null ||
                    chain.getArg(0) !== access.field(t.clock, "clockLockScreenAnimState")) return@replace null
                t.config = requireNotNull(chain.getArg(1))
                check(t.exchange.suppress())
                try {
                    access.setField(t.clock, "isAodAnimation", false)
                    report("outcome=suppressed own=${t.own}")
                } catch (error: Exception) { fault(t, "suppress", error) }
                catch (error: LinkageError) { fault(t, "suppress-link", error) }
                Replacement(null) // Committed: even a read/logging failure must never replay transform.
            }
            observe(producer, "producer") { chain, phase ->
                if (phase == "before") {
                    val nested = producers.active
                    producers.enter()
                    val t = displays.current
                    if (!nested && t != null && chain.thisObject === t.panel && chain.getArg(0) == true &&
                        (chain.getArg(1) as? Enum<*>)?.name == "NORMAL_AOD" &&
                        t.exchange.phase == NormalWakeExchange.Phase.SUPPRESSED && same(t)) producers.select(t)
                } else producers.leave()
            }
            observe(notif, "notification") { chain, phase ->
                if (phase == "before") {
                    val nested = notifications.active
                    notifications.enter()
                    val t = producers.current
                    val y = (chain.getArg(0) as Number).toFloat()
                    if (!nested && t != null && displays.current === t && chain.thisObject === t.clock &&
                        (chain.getArg(2) as Enum<*>).name == "NOTIFS_CHANGED" &&
                        (!y.isFinite() || abs(y - t.bound) >= 0.5f))
                        report("outcome=host reason=notification-origin y=$y expected=${t.bound}")
                    if (!nested && t != null && displays.current === t && chain.thisObject === t.clock &&
                        (chain.getArg(2) as Enum<*>).name == "NOTIFS_CHANGED" && y.isFinite() &&
                        abs(y - t.bound) < 0.5f && same(t) && int(t.owner.stack, "getOwnScrollY") == 0)
                        notifications.select(t)
                } else notifications.leave()
            }
            scopedArguments(update, "native-synchronous-layout", { chain ->
                val t = notifications.current
                if (t == null || displays.current !== t || producers.current !== t || chain.thisObject !== t.clock ||
                    chain.getArg(0) == null || (chain.getArg(2) as Enum<*>).name != "NOTIFS_CHANGED" ||
                    !same(t) || !idle(t.clock) || !targetIdle() || int(t.owner.stack, "getOwnScrollY") != 0 ||
                    !t.exchange.synchronize()) {
                    // An unmatched update can itself apply a synchronous layout without calling
                    // transformClock. It also takes ownership; do not restore over it on exit.
                    displays.current?.takeIf { it.clock === chain.thisObject }?.exchange?.abandon()
                    ArgumentScope<Frame?>(null, null)
                }
                else ArgumentScope(arrayOf(chain.getArg(0), false, chain.getArg(2)), t)
            }, { _, t, completed ->
                if (t != null) {
                    if (!completed) fault(t, "layout", IllegalStateException("Native synchronous layout threw"))
                    else try {
                        check(same(t) && idle(t.clock) && int(t.owner.stack, "getOwnScrollY") == 0)
                        check(t.exchange.synchronized()) // Consume before completion/colour callbacks can reenter.
                        complete.invoke(t.clock)
                        report("outcome=synchronized own=0 completion=host")
                    } catch (error: Exception) { fault(t, "complete", error) }
                    catch (error: LinkageError) { fault(t, "complete-link", error) }
                }
            })
        }?.let { handle -> AutoCloseable {
            failed = true
            try { handle.close() } finally {
                displays.clear(); resets.clear(); producers.clear(); notifications.clear()
            }
        } }
}
