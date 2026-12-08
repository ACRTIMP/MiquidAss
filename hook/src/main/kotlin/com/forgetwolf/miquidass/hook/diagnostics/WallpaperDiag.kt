package com.forgetwolf.miquidass.hook.diagnostics

import android.content.Context
import android.os.Process
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Diagnostic-only wallpaper/AOD observation. It never changes arguments, results or
 * lifecycle state; the only output is logcat under MiquidAssDiag[WP].
 */
class WallpaperDiag(private val engine: BaseHook) {
    private val tag = "MiquidAssDiag"

    companion object { const val REVISION = "wallpaper-diag-3-startup" }
    private val records = AtomicInteger()
    private val sequence = AtomicLong()
    private val runnable = ThreadLocal<String>()

    // Bound sampling work, not just Log output. Arguments to log() are otherwise eager.
    private inline fun sample(block: () -> Unit) {
        if (records.get() <= 2400) block()
    }

    private fun id(owner: Any?): String = if (owner == null) "null" else
        "${owner.javaClass.simpleName}@${System.identityHashCode(owner)}"

    private fun log(message: String) {
        val count = records.incrementAndGet()
        if (count <= 2400) Log.i(tag,
            "[WP] rev=$REVISION pid=${Process.myPid()} tid=${Process.myTid()} " +
                "t=${SystemClock.elapsedRealtime()} ns=${SystemClock.elapsedRealtimeNanos()} seq=${sequence.incrementAndGet()} " +
                "run=${runnable.get() ?: "none"} $message")
        else if (count == 2401) Log.i(tag, "[WP] rev=$REVISION pid=${Process.myPid()} limit=2400 reached")
    }

    private fun field(owner: Any?, name: String): Any? {
        if (owner == null) return null
        var type: Class<*>? = owner.javaClass
        while (type != null) {
            try {
                val f = type.getDeclaredField(name)
                f.isAccessible = true
                return f.get(owner)
            } catch (_: NoSuchFieldException) {
                type = type.superclass
            } catch (_: Throwable) {
                return null
            }
        }
        return null
    }

    private fun stack(): String = if (records.get() >= 2400) "limit" else try {
        Throwable().stackTrace.asSequence()
            .filter { it.className.startsWith("com.android.") || it.className.startsWith("com.miui.") }
            .filterNot { it.className.startsWith("com.forgetwolf.") }
            .take(12)
            .joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
    } catch (_: Throwable) {
        "stack-error"
    }

    private fun state(owner: Any?): String =
        "mShowing=${field(owner, "mShowing")} mAodShowing=${field(owner, "mAodShowing")} " +
            "mDozing=${field(owner, "mDozing")} mWakeAndUnlocking=${field(owner, "mWakeAndUnlocking")} " +
            "mOccluded=${field(owner, "mOccluded")}"

    private fun method(loader: ClassLoader, className: String, name: String, vararg params: Class<*>): Method {
        val type = loader.loadClass(className)
        val m = type.getDeclaredMethod(name, *params)
        m.isAccessible = true
        return m
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        log("install.begin sdk=${android.os.Build.VERSION.SDK_INT}")
        val b = Boolean::class.javaPrimitiveType!!
        val keyguard = "com.android.systemui.keyguard.KeyguardViewMediator"
        val setShowing = method(loader, keyguard, "setShowingLocked", b, b, String::class.java)
        val doKeyguard = method(loader, keyguard, "doKeyguardLocked", Bundle::class.java, b)
        val handleHide = method(loader, keyguard, "handleHide")
        val run = method(loader,
            "com.android.keyguard.injector.KeyguardViewMediatorInjector\$updateActivityLockScreenState\$1",
            "run")
        val needDelay = method(loader,
            "com.android.keyguard.wallpaper.MiuiKeyguardWallPaperManager",
            "needDelaySetWallPaper")
        val setTarget = method(loader,
            "com.miui.keyguard.biometrics.MiuiBiometricUnlockController",
            "setWallpaperAsTarget",
            b)

        val installed = engine.transaction("diagnostics.wallpaper") {
            observe(setShowing, "setShowing") { chain, phase ->
                sample {
                    log("setShowing.$phase showing=${chain.getArg(0)} force=${chain.getArg(1)} " +
                        "reason=${chain.getArg(2)} ${state(chain.thisObject)} t=${SystemClock.elapsedRealtime()}")
                }
            }
            observe(run, "updateActivity") { chain, phase ->
                try {
                    sample {
                        val self = chain.thisObject
                        if (phase == "before") runnable.set(id(self))
                        val injector = field(self, "this\$0")
                        log("updateActivity.$phase showing=${field(self, "\$showing")} aod=${field(self, "\$aodShowing")} " +
                            "reason=${field(self, "\$reason")} mKeyguardShowing=${field(injector, "mKeyguardShowing")} " +
                            "owner=${id(injector)} ${state(field(injector, "keyguardViewMediator"))}")
                    }
                } finally {
                    if (phase != "before") runnable.remove()
                }
            }
            after(needDelay, "needDelay") { _, result ->
                sample { log("needDelay.result=$result") }
                result
            }
            observe(setTarget, "setWallpaperAsTarget") { chain, phase ->
                sample {
                    val owner = chain.thisObject
                    val flag = try {
                        owner!!.javaClass.getDeclaredField("mIsWallpaperastarget").apply { isAccessible = true }.get(null)
                    } catch (_: Exception) { "unavailable" }
                    log("setWallpaperAsTarget.$phase arg=${chain.getArg(0)} owner=${id(owner)} " +
                        "cachedTarget=$flag wmPresent=${field(owner, "mWindowManager") != null} " +
                        "methodPresent=${field(owner, "mDeclaredMethod") != null}")
                    if (phase == "before") log("setWallpaperAsTarget.stack=${stack()}")
                }
            }
            observe(doKeyguard, "doKeyguard") { chain, phase ->
                sample {
                    log("doKeyguard.$phase bundlePresent=${chain.getArg(0) != null} z=${chain.getArg(1)} ${state(chain.thisObject)}")
                }
            }
            observe(handleHide, "handleHide") { chain, phase ->
                sample {
                    log("handleHide.$phase ${state(chain.thisObject)} t=${SystemClock.elapsedRealtime()}")
                    if (phase == "before") log("handleHide.stack=${stack()}")
                }
            }
        }
        log("install.core result=${installed != null} hooks=setShowing,updateActivity,needDelay,setTarget,doKeyguard,handleHide")
        // Optional observers install separately: one unavailable getter cannot remove core diagnostics.
        val optional = mutableListOf<AutoCloseable>()
        fun getter(className: String, name: String, vararg params: Class<*>) {
            try {
                val target = method(loader, className, name, *params)
                val handle = engine.transaction("diagnostics.wallpaper.$name") {
                    after(target, name) { chain, result ->
                        sample { log("condition.$name owner=${id(chain.thisObject)} result=$result") }
                        result
                    }
                }
                if (handle != null) optional += handle
                log("install.optional name=$name result=${handle != null}")
            } catch (error: Exception) {
                log("install.optional name=$name error=${error.javaClass.simpleName}")
            } catch (error: LinkageError) {
                log("install.optional name=$name error=${error.javaClass.simpleName}")
            }
        }
        getter("com.android.keyguard.injector.DozeServiceHostInjector", "isCurrentScreenFullAodEnabled")
        getter("com.miui.keyguard.KeyguardCommonSettingObserver", "getMiuiWallpaperContentState")
        getter("com.miui.systemui.util.CommonUtil", "isTopActivityLauncher", Context::class.java)
        getter("com.miui.systemui.util.CommonUtil", "isDefaultLockScreenTheme")
        return AutoCloseable {
            optional.asReversed().forEach { it.close() }
            installed?.close()
        }
    }
}
