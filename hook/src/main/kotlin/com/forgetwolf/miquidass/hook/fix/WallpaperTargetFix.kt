package com.forgetwolf.miquidass.hook.fix

import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicInteger

/** Completes a missed host request after real publication, using the host controller/queue. */
class WallpaperTargetFix(private val engine: BaseHook, private val enabled: Boolean) {
    private val lock = Any()
    private val cycle = WallpaperCycle()
    private val records = AtomicInteger()
    private var closed = false
    private data class Owner(val token: Long, val mediator: Any, val injector: Any)
    private var pendingOwner: Owner? = null
    private data class RunContext(val cycle: Long, val edge: Boolean, val cached: Boolean?, var trueSent: Boolean = false)
    private val contexts = ThreadLocal<MutableList<RunContext>>()
    private lateinit var targetClass: Class<*>
    private lateinit var needDelay: Method
    private lateinit var theme: Method
    private lateinit var setTarget: Method

    private fun log(event: String) {
        diagnostic {
            val n = records.incrementAndGet()
            if (n <= 1200) Log.i("MiquidAssFix", "[FIXWP] rev=wallpaper-fix-2-continuation " +
                "pid=${Process.myPid()} tid=${Process.myTid()} t=${SystemClock.elapsedRealtime()} " +
                "seq=$n toggle=$enabled $event")
            else if (n == 1201) Log.i("MiquidAssFix", "[FIXWP] limit=1200 reached pid=${Process.myPid()}")
        }
    }
    private inline fun diagnostic(block: () -> Unit) {
        try { block() } catch (_: Exception) { } catch (_: LinkageError) { }
    }
    private fun reset() { cycle.reset(); pendingOwner = null }
    private fun resolve(token: Long) {
        cycle.resolve(token)
        if (pendingOwner?.token == token) pendingOwner = null
    }
    private fun field(owner: Any, name: String): Any? {
        var type: Class<*>? = owner.javaClass
        while (type != null) {
            try { return type.getDeclaredField(name).apply { isAccessible = true }.get(owner) }
            catch (_: NoSuchFieldException) { type = type.superclass }
        }
        error("Missing field $name")
    }
    private fun bool(owner: Any, name: String) = field(owner, name) as? Boolean
    private fun cached() = targetClass.getDeclaredField("mIsWallpaperastarget")
        .apply { isAccessible = true }.get(null) as? Boolean
    private fun method(type: Class<*>, name: String, vararg args: Class<*>) =
        type.getDeclaredMethod(name, *args).apply { isAccessible = true }

    fun install(loader: ClassLoader): AutoCloseable? {
        val b = Boolean::class.javaPrimitiveType!!
        val mediator = loader.loadClass("com.android.systemui.keyguard.KeyguardViewMediator")
        val run = loader.loadClass("com.android.keyguard.injector.KeyguardViewMediatorInjector\$updateActivityLockScreenState\$1")
        targetClass = loader.loadClass("com.miui.keyguard.biometrics.MiuiBiometricUnlockController")
        needDelay = method(loader.loadClass("com.android.keyguard.wallpaper.MiuiKeyguardWallPaperManager"), "needDelaySetWallPaper")
        theme = method(loader.loadClass("com.miui.systemui.util.CommonUtil"), "isDefaultLockScreenTheme")
        setTarget = method(targetClass, "setWallpaperAsTarget", b)
        val installed = engine.transaction("fix.wallpaper-target") {
            observe(method(run, "run"), "edge") { chain, phase ->
                synchronized(lock) {
                    if (phase == "before") {
                        val list = contexts.get() ?: mutableListOf<RunContext>().also { contexts.set(it) }
                        // Push before reflection so exceptional observation still has a balanced pop.
                        list += RunContext(cycle.id, false, null)
                        val self = chain.thisObject!!
                        val injector = field(self, "this\$0")!!
                        list[list.lastIndex] = RunContext(cycle.id,
                            bool(self, "\$showing") == true && bool(injector, "mKeyguardShowing") == false, cached())
                    } else {
                        val list = contexts.get()
                        val ctx = list?.lastOrNull()
                        try {
                            val injector = field(chain.thisObject!!, "this\$0")!!
                            if (!closed && phase == "after" && ctx != null && ctx.edge && ctx.cached == false &&
                                !ctx.trueSent && cached() == false && bool(injector, "mKeyguardShowing") == true && ctx.cycle == cycle.id) {
                                cycle.miss(ctx.cycle)
                                // Repeated observations must not replace the identity of queued work.
                                if (pendingOwner == null && cycle.eligible(ctx.cycle))
                                    pendingOwner = Owner(ctx.cycle, field(injector, "keyguardViewMediator")!!, injector)
                                log("event=edge.noSend cycle=${ctx.cycle} missedReason=unknown")
                                evaluate("edge.complete", sourceEvent = true)
                            }
                        } finally {
                            if (!list.isNullOrEmpty()) list.removeAt(list.lastIndex)
                            if (list.isNullOrEmpty()) contexts.remove()
                        }
                    }
                }
            }
            observe(setTarget, "sent") { chain, phase ->
                if (phase == "before" && chain.getArg(0) == true) {
                    contexts.get()?.lastOrNull()?.trueSent = true
                    synchronized(lock) { resolve(cycle.id) }
                }
            }
            // Successful original publication only; never force initialization or rewrite its output.
            after(method(loader.loadClass("com.android.keyguard.fullaod.MiuiFullAodManager"),
                "updateFullAodEnable"), "publication") { _, result ->
                synchronized(lock) { if (!closed) evaluate("fullAod.published", sourceEvent = true) }
                result
            }
            observe(method(mediator, "handleHide"), "hide") { chain, phase ->
                if (phase == "before") synchronized(lock) {
                    if (pendingOwner == null || pendingOwner?.mediator === chain.thisObject) {
                        log("event=cancel reason=handleHide cycle=${cycle.id}")
                        reset()
                    }
                }
            }
            after(method(mediator, "setShowingLocked", b, b, String::class.java), "trigger") { chain, result ->
                synchronized(lock) {
                    if (!closed) {
                        if (chain.getArg(0) == false) reset()
                        else if (pendingOwner?.mediator === chain.thisObject)
                            evaluate(chain.getArg(2) as? String ?: "", sourceEvent = false)
                    }
                }
                result
            }
        }
        log("event=install result=${installed != null}")
        if (installed == null) return null
        return AutoCloseable {
            synchronized(lock) { closed = true; reset() }
            installed.close()
        }
    }

    // Called under lock. Owner comes from the actual missed Runnable, never Lazy.get().
    private fun evaluate(reason: String, sourceEvent: Boolean) {
        val owner = pendingOwner ?: return
        val injector = owner.injector
        val token = cycle.id
        if (owner.token != token || !cycle.eligible(token)) return
        if (!qualified(owner, reason, sourceEvent)) {
            log("event=defer cycle=$token source=$reason skip=state")
            return
        }
        if (cached() == true) { resolve(token); log("event=resolved cycle=$token"); return }
        if (cached() != false) return
        val wallpaper = field(injector, "miuiKeyguardWallPaperManager")!!
        if (needDelay.invoke(wallpaper) != true || theme.invoke(null) != true) {
            log("event=trigger cycle=$token would=false skip=conditionFalse")
            return
        }
        if (!enabled) {
            if (cycle.logWould(token)) log("event=would cycle=$token would=true reason=$reason note=same-probe")
            return
        }
        val queue = field(injector, "uiOffloadThread")!!
        val controller = field(injector, "miuiBiometricUnlockController")!!
        if (!cycle.queue(token)) return
        try {
            method(queue.javaClass, "execute", Runnable::class.java).invoke(queue, Runnable {
                synchronized(lock) {
                    if (closed || pendingOwner !== owner || !cycle.active(token)) return@synchronized
                    try {
                        log("event=task.start cycle=$token")
                        if (!qualified(owner, reason, sourceEvent)) {
                            cycle.cancel(token); log("event=task.cancel cycle=$token reason=stateChanged")
                        } else if (cached() == true) {
                            resolve(token); log("event=resolved cycle=$token")
                        } else if (cached() != false || needDelay.invoke(wallpaper) != true || theme.invoke(null) != true) {
                            cycle.cancel(token); log("event=task.cancel cycle=$token reason=conditionFalse")
                        } else if (cycle.attempt(token)) {
                            pendingOwner = null
                            diagnostic { log("event=apply cycle=$token source=$reason arg=true wmBefore=${field(controller, "mWindowManager") != null} methodBefore=${field(controller, "mDeclaredMethod") != null}") }
                            setTarget.invoke(controller, true)
                            diagnostic { log("event=attempt.after cycle=$token cachedAfter=${cached()} wmAfter=${field(controller, "mWindowManager") != null} methodAfter=${field(controller, "mDeclaredMethod") != null} success=unverified") }
                        }
                    } catch (error: Exception) {
                        cycle.cancel(token)
                        log("event=error cycle=$token stage=task kind=${error.javaClass.simpleName}")
                        diagnostic { engine.failure("wallpaper-fix.task", error) }
                    } catch (error: LinkageError) {
                        cycle.cancel(token)
                        diagnostic { engine.failure("wallpaper-fix.task-link", error) }
                    }
                }
            })
            log("event=queue cycle=$token source=$reason thread=uiOffload")
        } catch (error: Exception) {
            cycle.cancel(token)
            log("event=error cycle=$token stage=queue kind=${error.javaClass.simpleName}")
            throw error
        }
    }

    private fun qualified(owner: Owner, reason: String, sourceEvent: Boolean): Boolean {
        val mediator = owner.mediator
        val state = field(mediator, "mKeyguardStateController") ?: return false
        return WallpaperRequestPolicy.permits(
            bool(mediator, "mShowing"), bool(mediator, "mOccluded"),
            bool(owner.injector, "mKeyguardShowing"), bool(mediator, "mHiding"),
            bool(mediator, "mWakeAndUnlocking"), bool(state, "mKeyguardGoingAway"),
            sourceEvent, bool(mediator, "mDozing"), reason.startsWith("handleShowInner"))
    }
}
