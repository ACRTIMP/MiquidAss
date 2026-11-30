package com.forgetwolf.miquidass.hook.diagnostics

import android.os.SystemClock
import android.util.Log
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Observation only. No lazy initialization, collectors, setters or notification contents. */
class GeometryTraceDiagnostics(private val engine: BaseHook) {
    private val access = HostAccess()
    private val traces = ConcurrentHashMap<String, AtomicInteger>()
    private val recorder = DiagnosticRecorder(1600) { Log.i("MiquidAssGeometry", it) }
    private fun read(block: () -> Any?): Any? = try { block() }
        catch (_: Exception) { null } catch (_: LinkageError) { null }
    private fun field(owner: Any?, name: String): Any? = owner?.let { read { access.nullableField(it, name) } }
    private fun value(owner: Any?): Any? = owner?.let { read { access.call(it, "getValue") } }
    private fun id(owner: Any?): String = owner?.let {
        "${it.javaClass.simpleName}@${System.identityHashCode(it)}"
    } ?: "?"
    private fun scalar(value: Any?): String = when (value) {
        null -> "?"
        is Number, is Boolean, is Enum<*> -> value.toString()
        else -> id(value)
    }
    private fun fields(owner: Any?, names: List<String>) = names.joinToString(",") { "$it=${scalar(field(owner, it))}" }
    private val infoFields = listOf("normalNotifCount", "focusNotifCount", "notificationBottomOnKeyguard", "keyguardClockMinHeight", "scrimTopPadding",
        "notifsHeight", "focusNotifsHeight", "nsslTopYPositionWithoutOverScroll", "isNotifEmpty")
    private fun argument(value: Any?): String = if (value?.javaClass?.simpleName == "KeyguardNotifStackStatusInfo")
        "${id(value)}{${fields(value, infoFields)}}" else scalar(value)
    private fun result(value: Any?): String = if (value?.javaClass?.name == "com.miui.interfaces.keyguard.data.ClockResult")
        "${id(value)}{${fields(value, listOf("timeWidth", "timeHeight", "timeWeight", "clockTranslationY", "magazineTranslationY"))}}"
        else scalar(value)

    private fun state(owner: Any?): String {
        val ambient = field(owner, "mAmbientState")
        val repository = field(owner, "repository")
        return "ownScroll=${scalar(field(owner, "mOwnScrollY"))} " +
            "ambient={${fields(ambient, listOf("mScrollY", "mTopPadding", "mStackY", "mOverScrollTopAmount", "mIsClosing", "mDozing", "mStatusBarState"))}} " +
            "refactor=${id(field(owner, "view"))} " +
            "clockRepo=${id(repository)} minClockBottom=${scalar(value(field(repository, "minClockBottom")))} " +
            "notifY=${scalar(value(field(repository, "notifY")))} " +
            "compact=${scalar(field(owner, "saveSpaceOnLockscreen"))}"
    }

    private fun record(event: String, phase: String, owner: Any?, args: List<Any?>, result: Any? = null, trace: Boolean = false) {
        if (recorder.exhausted) return
        // Capture call sites early; avoid a Throwable allocation on every animation frame.
        val calls = if (trace && traces.computeIfAbsent(event) { AtomicInteger() }.incrementAndGet() <= 24) {
            Throwable().stackTrace.asSequence().filter {
                (it.className.startsWith("com.android.") || it.className.startsWith("com.miui.")) &&
                    !it.className.startsWith("com.forgetwolf.")
            }.take(10).joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
        } else "omitted"
        recorder.record("$event.$phase", "t=${SystemClock.elapsedRealtime()} tid=${Thread.currentThread().id} " +
            "owner=${id(owner)} args=[${args.joinToString(";", transform = ::argument)}] result=${result(result)} ${state(owner)} callers=$calls")
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        fun host(name: String) = loader.loadClass(name)
        val f = Float::class.javaPrimitiveType!!
        val i = Int::class.javaPrimitiveType!!
        val b = Boolean::class.javaPrimitiveType!!
        val layout = host("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
        val refactor = host("com.miui.systemui.notification.view.NotificationContainerRefactorImpl")
        val clock = host("com.android.keyguard.interactor.KeyguardClockNotifInteractor")
        val container = host("com.android.keyguard.clock.KeyguardClockContainer")
        val info = host("com.miui.systemui.notification.view.KeyguardNotifStackStatusInfo")
        val strategies = listOf("List", "Stack", "Number").flatMap { mode ->
            val type = host("com.miui.systemui.notification.view.strategy.KeyguardNotification${mode}StateStrategy")
            listOf(type.getDeclaredMethod("calculateTargetYPosition", info),
                type.getDeclaredMethod("calculateTargetYPosition", info, info)).map { "$mode-target-${it.parameterCount}" to it }
        }
        val writers = listOf(
            "scroll-write" to layout.getDeclaredMethod("setOwnScrollY", b, b, b, i),
            "top-padding" to layout.getDeclaredMethod("updateTopPadding", f, b),
            "target-write" to refactor.getDeclaredMethod("updateStackNotificationScrollY", f, i),
            "animated-target" to refactor.getDeclaredMethod("updateStackNotifTopWithAnimation", f),
            "clock-input" to clock.getDeclaredMethod("setNotifY", f),
            "clock-notification" to container.getDeclaredMethod("notifStateChange", f, b,
                host("com.miui.systemui.notification.data.repository.NotificationTopChangeType")),
        )
        val outputs = listOf(
            "clock-result" to clock.getDeclaredMethod("calculateClockSqueezeInternal"),
            "height" to host("com.android.systemui.statusbar.notification.stack.NotificationStackSizeCalculator")
                .getDeclaredMethod("computeHeight", layout, i, f),
            "origin" to host("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
                .getDeclaredMethod("positionWithoutMinScrollRange", f),
        )
        return engine.transaction("diagnostics.geometry") {
            fun args(method: Method, get: (Int) -> Any?) = (0 until method.parameterCount).map(get)
            writers.forEach { (event, method) ->
                observe(method, event) { chain, phase ->
                    record(event, phase, chain.thisObject, args(method) { chain.getArg(it) }, trace = phase == "before")
                }
            }
            (strategies + outputs).forEach { (event, method) ->
                after(method, event) { chain, result ->
                    record(event, "after", chain.thisObject, args(method) { chain.getArg(it) }, result)
                    result
                }
            }
        }.also {
            Log.i("MiquidAssGeometry", "installed=${it != null} build=alpha10 limit=1600 callerSamples=24/event; unavailable=?")
        }
    }
}
