package com.forgetwolf.miquidass.hook.diagnostics

import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.reflect.Method

/**
 * Diagnostic-only wallpaper/AOD observation. It never changes arguments, results or
 * lifecycle state; the only output is logcat under MiquidAssDiag[WP].
 */
class WallpaperDiag(private val engine: BaseHook) {
    private val tag = "MiquidAssDiag"

    private fun log(message: String) = Log.i(tag, "[WP] $message")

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

    private fun needDelay(owner: Any?): Any? {
        val manager = field(owner, "miuiKeyguardWallPaperManager") ?: return null
        return try {
            val method = manager.javaClass.getDeclaredMethod("needDelaySetWallPaper")
            method.isAccessible = true
            method.invoke(manager)
        } catch (_: Throwable) {
            "ERR"
        }
    }

    private fun stack(): String = try {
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
            "mDozing=${field(owner, "mDozing")} mOccluded=${field(owner, "mOccluded")}"

    private fun method(loader: ClassLoader, className: String, name: String, vararg params: Class<*>): Method {
        val type = loader.loadClass(className)
        val m = type.getDeclaredMethod(name, *params)
        m.isAccessible = true
        return m
    }

    fun install(loader: ClassLoader): AutoCloseable? {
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

        return engine.transaction("diagnostics.wallpaper") {
            observe(setShowing, "setShowing") { chain, phase ->
                log("setShowing.$phase showing=${chain.getArg(0)} aod=${chain.getArg(1)} " +
                    "reason=${chain.getArg(2)} ${state(chain.thisObject)} t=${SystemClock.elapsedRealtime()}")
            }
            observe(run, "updateActivity") { chain, phase ->
                val self = chain.thisObject
                val injector = field(self, "this\$0")
                log("updateActivity.$phase showing=${field(self, "\$showing")} aod=${field(self, "\$aodShowing")} " +
                    "reason=${field(self, "\$reason")} mKeyguardShowing=${field(injector, "mKeyguardShowing")} " +
                    "needDelay=${needDelay(injector)} t=${SystemClock.elapsedRealtime()}")
            }
            after(needDelay, "needDelay") { _, result ->
                log("needDelay.result=$result")
                result
            }
            observe(setTarget, "setWallpaperAsTarget") { chain, phase ->
                log("setWallpaperAsTarget.$phase arg=${chain.getArg(0)} t=${SystemClock.elapsedRealtime()}")
                if (phase == "before") log("setWallpaperAsTarget.stack=${stack()}")
            }
            observe(doKeyguard, "doKeyguard") { chain, phase ->
                log("doKeyguard.$phase bundle=${chain.getArg(0)} z=${chain.getArg(1)} ${state(chain.thisObject)}")
            }
            observe(handleHide, "handleHide") { chain, phase ->
                log("handleHide.$phase ${state(chain.thisObject)} t=${SystemClock.elapsedRealtime()}")
                if (phase == "before") log("handleHide.stack=${stack()}")
            }
        }.also {
            Log.i(tag, "[WP] installed=${it != null} sdk=${android.os.Build.VERSION.SDK_INT}")
        }
    }
}
