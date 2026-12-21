package com.forgetwolf.miquidass.hook.diagnostics

import android.os.SystemClock
import android.os.Looper
import android.util.Log
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.placement.port.NumberExitPolicy
import java.lang.ref.WeakReference

/** Bounded, observe-only reset/intent/write trace. No animation listener hooks. */
internal class NumberResetDiagnostics(private val engine: BaseHook) {
    private val access = HostAccess()
    private var stack = WeakReference<Any>(null)
    private val budget = NumberResetSampling()
    private var sequence = 0
    private var call = 0
    private var controls = 0
    private var screenCalls = 0
    private var intentCalls = 0
    private var captureLimitReported = false
    private val lastWrites = linkedMapOf<String, String>()
    private data class Snapshot(val own: Int, val over: Float, val current: String,
                                val dragging: Boolean, val text: String) {
        val relevant get() = current == "NUMBER" || own < 0 || over > 0f
    }
    private data class Write(val view: Any, val before: Snapshot, val time: Long,
                             val call: Int, val epoch: Int)
    private data class Wake(val panel: Any, val view: Any?, val screens: Int, val intents: Int)

    private fun wakeDetail(panel: Any): String {
        val notificationPanel = access.nullableField(panel, "notificationPanelView") as? android.view.View
        val repository = access.field(panel, "miuiKeyguardRepository")
        return "panel=${System.identityHashCode(panel)} " +
            "wakeState=${access.call(panel, "wakeupAnimationState")} " +
            "panelVisibility=${notificationPanel?.visibility} " +
            "showingNotif=${access.value(access.call(repository, "isShowingKeyguardNotification"))} " +
            "defaultTheme=${access.field(panel, "isDefaultTheme")} " +
            "flipFold=${access.field(panel, "isFlipFold")} " +
            "panelBar=${access.field(panel, "statusBarState")}"
    }

    private fun vm(view: Any): Any = access.lazy(access.field(
        access.field(access.call(view, "getNsslInjector"), "nsslControllerInjector"), "notifContainerViewModel"))
    private fun capture(viewModel: Any): Any = access.lazy(access.field(
        access.lazy(access.field(viewModel, "notifContainerRefactor")), "nssl"))
        .also { stack = WeakReference(it) }

    private fun snapshot(view: Any): Snapshot {
        val ambient = access.field(view, "mAmbientState")
        val owner = vm(view)
        val own = (access.call(view, "getOwnScrollY") as Number).toInt()
        val over = access.number(ambient, "mOverScrollTopAmount")
        val current = (access.value(access.call(owner, "getCurrentsStackState")) as Enum<*>).name
        val dragging = access.field(view, "mIsBeingDragged") == true
        val paired = if (!over.isFinite()) "unknown" else (over == NumberExitPolicy.topForAnimation(own)).toString()
        val context = if (dragging) "gesture" else if (own < 0) "negative-own" else "nonnegative-own"
        return Snapshot(own, over, current, dragging,
            "stack=${System.identityHashCode(view)} own=$own topOS=$over current=$current " +
                "paired=$paired pairContext=$context dragging=$dragging " +
                "bottomOS=${access.number(ambient, "mOverScrollBottomAmount")} " +
                "dozing=${access.field(ambient, "mDozing")} bar=${access.field(ambient, "mStatusBarState")} " +
                "padding=${access.call(view, "getTopPadding")} " +
                "configured=${access.value(access.field(access.field(owner, "settingsRepository"), "defaultState"))}")
    }

    private fun emit(event: String, text: String) {
        Log.i("MiquidAssReset", "rev=3 seq=${++sequence} epoch=${budget.epoch} t=${SystemClock.uptimeMillis()} " +
            "pid=${android.os.Process.myPid()} tid=${android.os.Process.myTid()} event=$event $text")
    }
    private fun flush(reason: String) {
        lastWrites.forEach { (kind, text) -> emit("last-observed-write", "kind=$kind reason=$reason $text") }
        lastWrites.clear()
    }
    private fun control(event: String, view: Any?, detail: String, begin: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        val state = view?.let(::snapshot)
        if (begin) {
            if (budget.active) flush("next-epoch")
            if (!budget.begin(state?.relevant == true)) {
                if (budget.exhausted && !captureLimitReported) {
                    captureLimitReported = true
                    emit("capture-limit", "epochs=16 furtherCapture=false")
                }
                return
            }
            controls = 0
        } else if (!budget.arm(state?.relevant == true)) return
        if (!budget.active || budget.exhausted || controls++ >= 16) return
        emit(event, "$detail ${state?.text ?: "stack=unknown"}")
    }
    private fun beforeWrite(view: Any): Write? {
        if (budget.exhausted || Looper.myLooper() != Looper.getMainLooper()) return null
        if (stack.get() != null && stack.get() !== view) return null
        val state = snapshot(view)
        if (!budget.arm(state.relevant)) return null
        stack = WeakReference(view)
        return Write(view, state, SystemClock.uptimeMillis(), ++call, budget.epoch)
    }
    private fun afterWrite(frame: Write?, kind: String, detail: String, completed: Boolean) {
        if (frame == null || budget.exhausted) return
        val after = snapshot(frame.view)
        val text = "call=${frame.call} beginEpoch=${frame.epoch} beginT=${frame.time} completed=$completed " +
            "$detail before={${frame.before.text}} after={${after.text}}"
        // Retain only one scalar snapshot per writer kind, even after line sampling is full.
        lastWrites[kind] = text
        val important = frame.before.current != after.current ||
            (frame.before.own < 0 && after.own >= 0) || (frame.before.over > 0f && after.over == 0f)
        when (budget.write(important)) {
            NumberResetSampling.Result.LINE -> emit(kind, text)
            NumberResetSampling.Result.LIMIT -> {
                emit("write-sampling-limit", "detail=96 key=16 laterWritesRetainedInMemory=true")
                flush("sampling-limit-not-animation-end")
                lastWrites[kind] = text
            }
            NumberResetSampling.Result.SKIP -> Unit
        }
    }

    fun install(loader: ClassLoader): AutoCloseable? = engine.transaction("diagnostics.number-reset") {
        val panel = loader.loadClass("com.android.systemui.shade.NotificationPanelViewController")
        val keyguardPanel = loader.loadClass("com.android.keyguard.panel.KeyguardPanelViewController")
        val displayCallback = loader.loadClass("com.android.keyguard.panel.KeyguardPanelViewController\$keyguardUpdateMonitorInjectorCallback\$1")
        val aodType = loader.loadClass("com.miui.systemui.notification.view.NotificationScreenOnOffAodType")
        val viewType = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
        val collector = loader.loadClass("com.miui.systemui.notification.view.viewbinder.NotificationContainerViewBinder\$listenForClickShowList\$\$inlined\$map\$1\$2")
        val classId = collector.getDeclaredField("\$r8\$classId").apply { isAccessible = true }
        check(classId.type == Int::class.javaPrimitiveType)
        val bool = Boolean::class.javaPrimitiveType!!
        scopedAfter(displayCallback.getDeclaredMethod("onDisplayStateOn"), "display-on",
            enter = { chain ->
                if (budget.exhausted || Looper.myLooper() != Looper.getMainLooper()) null else {
                    val owner = access.field(requireNotNull(chain.thisObject), "this\$0")
                    val view = access.nullableField(owner, "notificationStackScrollLayout")
                        ?.takeIf(viewType::isInstance)
                    // Capture gates before the host updates visibility. Never call updateVisibility here.
                    val frame = Wake(owner, view, screenCalls, intentCalls)
                    control("display.before", view, wakeDetail(owner), true)
                    frame
                }
            }, transform = { _, _, original -> original }, leave = { _, frame, completed ->
                if (frame != null) control("display.after", frame.view,
                    "completed=$completed screenCalls=${screenCalls - frame.screens} " +
                        "intentCalls=${intentCalls - frame.intents} scope=synchronous-callback " +
                        wakeDetail(frame.panel), false)
            })
        observe(panel.getDeclaredMethod("resetViews", bool), "reset") { chain, phase ->
            val controller = access.field(requireNotNull(chain.thisObject), "mNotificationStackScrollLayoutController")
            val view = access.field(controller, "mView").also { stack = WeakReference(it) }
            control("reset.$phase", view, "animate=${chain.getArg(0)}", phase == "before")
        }
        observe(keyguardPanel.getDeclaredMethod("startNotificationWakeAnimation", bool, aodType), "screen-producer") { chain, phase ->
            if (phase == "before" && Looper.myLooper() == Looper.getMainLooper()) screenCalls++
            control("screen.$phase", stack.get(), "on=${chain.getArg(0)} aodType=${chain.getArg(1)}", phase == "before")
        }
        observe(collector.getDeclaredMethod("emit", Any::class.java, loader.loadClass("kotlin.coroutines.Continuation")), "screen-intent") { chain, phase ->
            val self = requireNotNull(chain.thisObject)
            if (classId.getInt(self) == 7) {
                if (phase == "before" && Looper.myLooper() == Looper.getMainLooper()) intentCalls++
                val input = requireNotNull(chain.getArg(0))
                val info = access.call(input, "getFirst")
                val screen = access.call(input, "getSecond")
                val view = capture(access.field(self, "\$viewModel\$inlined"))
                control("intent.$phase", view, "event=${access.field(info, "stackShowEvent")} " +
                    "on=${access.field(screen, "isScreenOn")} aodType=${access.field(screen, "aodType")}", false)
            }
        }
        scopedAfter(viewType.getDeclaredMethod("setOwnScrollY", bool, bool, bool, Int::class.javaPrimitiveType!!),
            "own-write", enter = { beforeWrite(requireNotNull(it.thisObject)) },
            transform = { _, _, original -> original }, leave = { chain, frame, completed ->
                afterWrite(frame, "own", "requested=${chain.getArg(3)} animate=${chain.getArg(1)}", completed)
            })
        scopedAfter(viewType.getDeclaredMethod("setOverScrollAmount", Float::class.javaPrimitiveType!!, bool, bool, bool, bool),
            "overscroll-write", enter = { beforeWrite(requireNotNull(it.thisObject)) },
            transform = { _, _, original -> original }, leave = { chain, frame, completed ->
                val writer = if (chain.getArg(2) == true) "animation-request"
                    else if (chain.getArg(3) == true) "direct-with-cancel" else "write-without-cancel"
                val side = if (chain.getArg(1) == true) "top" else "bottom"
                afterWrite(frame, "overscroll-$side", "requested=${chain.getArg(0)} side=$side writer=$writer " +
                    "rubberbanded=${chain.getArg(4)}", completed)
            })
    }
}
