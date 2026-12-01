package com.forgetwolf.miquidass.hook.scroll

import android.view.MotionEvent
import android.view.View
import com.forgetwolf.miquidass.core.legacy.NativeCardRules
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.Replacement
import com.forgetwolf.miquidass.hook.diagnostics.AdaptationDiagnostics

/** Independent opt-out of the H4 ordinary-keyguard scroll channel, not panel gestures. */
class KeyguardScrollHook(private val engine: BaseHook) {
    fun install(loader: ClassLoader): AutoCloseable? {
        val type = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
        val access = HostAccess()
        val diagnostics = AdaptationDiagnostics("MiquidAssScroll", "H3SCROLL", 80)
        return engine.transaction("keyguard.disable-scroll") {
            listOf("onInterceptTouchEventScroll", "onScrollTouch").forEach { name ->
                replace(type.getDeclaredMethod(name, MotionEvent::class.java), name) { chain ->
                    val ambient = access.field(requireNotNull(chain.thisObject), "mAmbientState")
                    val bypass = access.call(access.field(ambient, "mBypassController"), "getBypassEnabled") == true
                    val block = NativeCardRules.blockScroll(access.field(ambient, "mStatusBarState") == 1,
                        access.field(ambient, "mDozing") == true, access.number(ambient, "mFractionToShade"),
                        bypass)
                    diagnostics.record(chain.thisObject as View, name,
                        "outcome=${if (block) "blocked" else "host"} status=${access.field(ambient, "mStatusBarState")} " +
                            "dozing=${access.field(ambient, "mDozing")} fraction=${access.number(ambient, "mFractionToShade")} " +
                            "bypass=$bypass requested=true installed=true")
                    if (block) Replacement(false) else null
                }
            }
        }
    }
}
