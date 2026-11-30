package com.forgetwolf.miquidass.hook.fix

import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicInteger

/** Experimental replay of a missed wallpaper request, through the host's own controller/queue. */
class WallpaperTargetFix(private val engine: BaseHook, private val enabled: Boolean) {
    private val lock = Any()
    private val cycle = WallpaperCycle()
    private val records = AtomicInteger()
    private var closed = false
    private data class RunContext(val cycle: Long, val edge: Boolean, val cached: Boolean?, var trueSent: Boolean = false)
    private val contexts = ThreadLocal<MutableList<RunContext>>()
    private lateinit var targetClass: Class<*>
    private lateinit var needDelay: Method
    private lateinit var theme: Method
    private lateinit var setTarget: Method

    private fun log(event: String) {
        val n = records.incrementAndGet()
        if (n <= 1200) Log.i("MiquidAssFix", "[FIXWP] rev=wallpaper-fix-1-alpha14 " +
            "pid=${Process.myPid()} tid=${Process.myTid()} t=${SystemClock.elapsedRealtime()} " +
            "seq=$n toggle=$enabled $event")
        else if (n == 1201) Log.i("MiquidAssFix", "[FIXWP] limit=1200 reached pid=${Process.myPid()}")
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
                                log("event=edge.noSend cycle=${ctx.cycle} missedReason=unknown")
                            }
                        } finally {
                            if (!list.isNullOrEmpty()) list.removeAt(list.lastIndex)
                            if (list.isNullOrEmpty()) contexts.remove()
                        }
                    }
                }
            }
            observe(setTarget, "sent") { chain, phase ->
                if (phase == "before" && chain.getArg(0) == true) contexts.get()?.lastOrNull()?.trueSent = true
            }
            after(method(mediator, "setShowingLocked", b, b, String::class.java), "trigger") { chain, result ->
                synchronized(lock) {
                    if (!closed) {
                        if (chain.getArg(0) == false) cycle.reset()
                        else evaluate(chain.thisObject!!, chain.getArg(2) as? String ?: "")
                    }
                }
                result
            }
        }
        log("event=install result=${installed != null}")
        if (installed == null) return null
        return AutoCloseable {
            synchronized(lock) { closed = true; cycle.reset() }
            installed.close()
        }
    }

    // Called under lock; the original setShowingLocked already obtained this injector.
    private fun evaluate(mediator: Any, reason: String) {
        val token = cycle.id
        if (!cycle.eligible(token)) return
        if (bool(mediator, "mShowing") != true || bool(mediator, "mOccluded") != false) return
        if (bool(mediator, "mDozing") != true && !reason.startsWith("handleShowInner")) return
        val lazy = field(mediator, "mKeyguardViewMediatorInjector")!!
        val injector = lazy.javaClass.getMethod("get").apply { isAccessible = true }.invoke(lazy)!!
        if (bool(injector, "mKeyguardShowing") != true) return
        if (cached() == true) { cycle.resolve(token); log("event=resolved cycle=$token"); return }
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
                    if (closed || !cycle.active(token)) return@synchronized
                    try {
                        log("event=task.start cycle=$token")
                        if (bool(mediator, "mShowing") != true || bool(mediator, "mOccluded") != false ||
                            bool(injector, "mKeyguardShowing") != true ||
                            (bool(mediator, "mDozing") != true && !reason.startsWith("handleShowInner"))) {
                            cycle.cancel(token); log("event=task.cancel cycle=$token reason=stateChanged")
                        } else if (cached() == true) {
                            cycle.resolve(token); log("event=resolved cycle=$token")
                        } else if (cached() != false || needDelay.invoke(wallpaper) != true || theme.invoke(null) != true) {
                            cycle.cancel(token); log("event=task.cancel cycle=$token reason=conditionFalse")
                        } else if (cycle.attempt(token)) {
                            log("event=apply cycle=$token arg=true wmBefore=${field(controller, "mWindowManager") != null} methodBefore=${field(controller, "mDeclaredMethod") != null}")
                            setTarget.invoke(controller, true)
                            log("event=attempt.after cycle=$token cachedAfter=${cached()} wmAfter=${field(controller, "mWindowManager") != null} methodAfter=${field(controller, "mDeclaredMethod") != null} success=unverified")
                        }
                    } catch (error: Exception) {
                        cycle.cancel(token)
                        log("event=error cycle=$token stage=task kind=${error.javaClass.simpleName}")
                        engine.failure("wallpaper-fix.task", error)
                    } catch (error: LinkageError) {
                        cycle.cancel(token)
                        engine.failure("wallpaper-fix.task-link", error)
                    }
                }
            })
            log("event=queue cycle=$token thread=uiOffload")
        } catch (error: Exception) {
            cycle.cancel(token)
            log("event=error cycle=$token stage=queue kind=${error.javaClass.simpleName}")
            throw error
        }
    }
}
