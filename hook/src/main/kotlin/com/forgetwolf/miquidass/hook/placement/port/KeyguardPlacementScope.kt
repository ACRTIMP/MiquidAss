package com.forgetwolf.miquidass.hook.placement.port

import android.os.Looper
import android.view.Display
import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess

/** A selected, existing placement owner; event adapters never manufacture sessions. */
internal data class KeyguardPlacementOwner(
    val vm: Any, val refactor: Any, val stack: Any, val bounds: Any,
    val stillSelected: () -> Boolean, val report: (String) -> Unit,
    val rootTop: Float? = null,
)

/** Shared synchronous phase checks. No lifecycle writes, timers or collected event caches. */
internal class KeyguardPlacementScope(private val access: HostAccess) {
    fun rejection(current: KeyguardPlacementOwner, fling: Boolean = false, allowDozeTransition: Boolean = false,
                  allowScreenOff: Boolean = false): String? {
        if (Looper.myLooper() != Looper.getMainLooper()) return "not-main"
        val stack = current.stack as? View ?: return "not-view"
        if (access.lazy(access.field(current.refactor, "nssl")) !== stack ||
            access.nullableField(access.call(stack, "getNsslInjector"), "layout") !== stack) return "layout-changed"
        val ambient = access.field(stack, "mAmbientState")
        if (!stack.isAttachedToWindow || (!allowScreenOff && (!stack.isShown || stack.display?.state != Display.STATE_ON))) return "screen"
        if (access.field(ambient, "mStatusBarState") != 1) return "not-keyguard"
        if (!allowDozeTransition && (access.field(ambient, "mDozing") != false || access.number(ambient, "mDozeAmount") != 0f ||
            access.number(ambient, "mHideAmount") != 0f)) return "doze-transition"
        if (access.number(ambient, "mFractionToShade") != 0f || access.field(ambient, "mIsClosing") != false)
            return "shade-transition"
        // Special notifications over an occluding shortcut; ordinary keyguard has false here.
        if (access.field(ambient, "inNotifUnoccludedState") != false) return "shortcut-unoccluded"
        if (access.call(current.vm, "isShowingFullAodNotif") != false) return "full-aod"
        val miuiRepository = access.lazy(access.field(current.vm, "keyguardRepository"))
        val keyguard = access.lazy(access.field(miuiRepository, "keyguardInteractor"))
        val controller = access.field(access.field(keyguard, "repository"), "keyguardStateController")
        if (access.field(controller, "mShowing") != true || access.field(controller, "mOccluded") != false ||
            access.field(controller, "mKeyguardGoingAway") != false ||
            access.field(controller, "mKeyguardFadingAway") != false ||
            access.field(controller, "mMiKeyguardFadingAway") != false ||
            access.field(controller, "mPrimaryBouncerShowing") != false) return "keyguard-transition"
        if (fling && (access.field(controller, "mFlingingToDismissKeyguard") != false ||
                access.field(controller, "mFlingingToDismissKeyguardDuringSwipeGesture") != false)) return "dismiss-fling"
        return null
    }
}
