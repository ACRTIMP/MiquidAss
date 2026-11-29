package com.forgetwolf.miquidass.hook.diagnostics

import android.os.SystemClock
import android.util.Log
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.ref.WeakReference

/** Diagnostic build only: original host calls run once; all references are weak. */
class ClockStateDiagnostics(private val engine: BaseHook) {
    private val access = HostAccess()
    private var panel = WeakReference<Any>(null)
    private var container = WeakReference<Any>(null)
    private var viewModel = WeakReference<Any>(null)
    private var sampled = WeakReference<Any>(null)
    private val recorder = DiagnosticRecorder { message ->
        val line = "t=${SystemClock.elapsedRealtime()} tid=${Thread.currentThread().id} $message"
        // Logcat remains available even when framework module logging is disabled.
        Log.i("MiquidAssDiag", line)
        engine.log("diag: $line")
    }
    private object Unknown { override fun toString() = "?" }
    private fun read(block: () -> Any?): Any? = try { block() }
        catch (_: Exception) { Unknown } catch (_: LinkageError) { Unknown }
    private fun field(owner: Any?, name: String): Any? = when (owner) {
        null -> null; Unknown -> Unknown; else -> read { access.nullableField(owner, name) }
    }
    private fun call(owner: Any?, name: String): Any? = when (owner) {
        null -> null; Unknown -> Unknown; else -> read { access.call(owner, name) }
    }
    private fun value(flow: Any?) = call(flow, "getValue")
    private fun lazyValue(owner: Any?, name: String): Any? {
        val lazy = field(owner, name)
        // Never initialize a lazy flow or start its collectors just to observe it.
        return if (call(lazy, "isInitialized") == true) value(lazy) else Unknown
    }
    private fun id(owner: Any?): String = when (owner) {
        null -> "null"; Unknown -> "?"
        else -> "${owner.javaClass.simpleName}@${Integer.toHexString(System.identityHashCode(owner))}"
    }
    private fun info(owner: Any?) = "${field(owner, "normalNotifCount")}/${field(owner, "focusNotifCount")}/${field(owner, "notifsHeight") }"

    private fun snapshot(event: String, note: String = "", helperOwner: Any? = null, eventContainer: Any? = null, deduplicate: Boolean = false) {
        if (recorder.exhausted) return
        val p = panel.get()
        val panelClock = field(field(p, "keyguardClockInjector"), "keyguardClockView")
        val c = eventContainer ?: (if (panelClock === Unknown) null else panelClock) ?: container.get()
        val boundHelper = field(c, "mAnimationHelper")
        val h = helperOwner ?: boundHelper
        val a = field(h, "mClockAnima")
        val vm = viewModel.get()
        val ambient = field(p, "ambientState")
        val fullAod = field(h, "miuiFullAodManager") ?: field(p, "miuiFullAodManager")
        val interactor = field(c, "keyguardClockNotifInteractor")
        val staticAod = if (h == null || h === Unknown) Unknown else read { h.javaClass.getField("sToAod").get(null) }
        recorder.record(event, "$note P=${id(p)} visible=${field(p, "hasVisibleNotification")} has=${field(p, "hasNotification")} bar=${field(p, "statusBarState")} interactive=${field(p, "interactive")} " +
            "panelC=${id(panelClock)} C=${id(c)} has=${field(c, "mHasNotification")} toAod=${field(c, "mToAod")} " +
            "boundH=${id(boundHelper)} H=${id(h)} has=${field(h, "mHasNotification")} sToAod=$staticAod " +
            "A=${id(a)} has=${field(a, "mHasNotification")} toAod=${field(a, "mToAod")} type=${field(h, "mClockType")} " +
            "fullAod=${call(fullAod, "fullAodEnable")} fullNotif=${call(fullAod, "isFullAodNotificationEnable")} cachedFull=${field(field(p, "dozeServiceHost"), "mFullAodEnable")} " +
            "linkage=${call(field(h, "keyguardCommonSettingObserver"), "isLinkageStateWithoutTiny")} clockFlow=${value(field(interactor, "hasVisibleNotifsOnKeyguard"))} " +
            "clockY=${value(field(interactor, "notificationYState"))} VM=${id(vm)} raw=${info(value(field(vm, "_stackInfo")))} sampled=${info(value(sampled.get()))} " +
            "configured=${value(field(field(vm, "settingsRepository"), "defaultState"))} " +
            "state=${value(lazyValue(vm, "currentsStackState\$delegate"))} num=${value(lazyValue(vm, "isInNumState\$delegate"))} " +
            "showing=${value(lazyValue(vm, "isShowingKeyguardNotification\$delegate"))} visibleFlow=${value(lazyValue(vm, "hasVisibleNotifsOnKeyguard\$delegate"))} " +
            "scroll=${field(ambient, "mScrollY")} over=${field(ambient, "mOverScrollTopAmount")} top=${field(ambient, "mTopPadding")}", deduplicate)
    }

    fun install(loader: ClassLoader, placementInstalled: Boolean): AutoCloseable? {
        fun host(name: String) = loader.loadClass(name)
        val p = host("com.android.keyguard.panel.KeyguardPanelViewController")
        val c = host("com.android.keyguard.clock.KeyguardClockContainer")
        val h = host("com.android.keyguard.clock.animation.AnimationHelper")
        val vm = host("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
        val listener = host("com.android.keyguard.clock.KeyguardClockContainer\$miuiClockInfoListener\$1")
        val status = host("com.android.keyguard.panel.KeyguardPanelViewController\$statusBarStateControllerCallback\$1")
        val calculator = host("com.android.systemui.statusbar.notification.stack.NotificationStackSizeCalculator")
        val bool = Boolean::class.javaPrimitiveType!!
        val tracker = host("com.android.keyguard.clock.animation.AnimationTracker")
        val installation = engine.transaction("diagnostics.clock") {
            after(vm.getDeclaredMethod("getOnUpdateChildSampleStackInfo"), "capture-vm") { chain, original ->
                viewModel = WeakReference(requireNotNull(chain.thisObject))
                sampled = WeakReference(original)
                original
            }
            observe(p.getDeclaredMethod("access\$updateNotificationState", p, bool), "notification") { chain, phase ->
                panel = WeakReference(chain.getArg(0))
                snapshot("notification.$phase", "incoming=${chain.getArg(1)}")
            }
            observe(status.getDeclaredMethod("onStateChanged", Int::class.javaPrimitiveType!!), "status") { chain, phase ->
                val owner = field(chain.thisObject, "this\$0")
                if (owner != null && owner !== Unknown) panel = WeakReference(owner)
                snapshot("status.$phase", "incoming=${chain.getArg(0)}")
            }
            observe(c.getDeclaredMethod("doAnimationToAod", bool, bool, bool, tracker), "container-aod") { chain, phase ->
                container = WeakReference(chain.thisObject)
                snapshot("container-aod.$phase", "incoming=${chain.getArg(0)}", eventContainer = chain.thisObject)
            }
            observe(h.getDeclaredMethod("doAnimationToNotification", bool, bool), "helper-notification") { chain, phase ->
                snapshot("helper-notification.$phase", "incoming=${chain.getArg(0)} fromKeyguard=${chain.getArg(1)}", chain.thisObject)
            }
            observe(h.getDeclaredMethod("doAnimationToAod", bool, bool, bool, bool, tracker), "helper-aod") { chain, phase ->
                snapshot("helper-aod.$phase", "incoming=${chain.getArg(0)} hasArg=${chain.getArg(1)}", chain.thisObject)
            }
            observe(listener.getDeclaredMethod("clockChange", bool), "clock-init") { chain, phase ->
                val owner = field(chain.thisObject, "this\$0")
                if (owner != null && owner !== Unknown) container = WeakReference(owner)
                snapshot("clock-init.$phase", eventContainer = owner)
            }
            after(calculator.getDeclaredMethod("computeHeight", host("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout"), Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!), "height") { _, original ->
                snapshot("height.after", deduplicate = true)
                original
            }
        }
        recorder.record("installed", "diagnostics=${installation != null} placement=$placementInstalled build=alpha08")
        return installation
    }
}
