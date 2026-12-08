package com.forgetwolf.miquidass.hook.diagnostics

import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.ref.WeakReference
import java.lang.reflect.Executable
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Startup producer observation only: no service lookup, extra calculation, post or state write. */
class WallpaperStartupDiag(private val engine: BaseHook) {
    companion object {
        const val REVISION = "wallpaper-startup-1"
        private const val LIMIT = 384
    }

    private data class Frame(val call: Long, val kind: String, val sampled: Boolean)
    private val calls = AtomicLong()
    private val records = AtomicInteger()
    private val stacks = AtomicInteger()
    private val frames = ThreadLocal<MutableList<Frame>>()
    private val hostLock = Any()
    private data class Host(val ref: WeakReference<Any>, var raw: Any?, var result: Any?, var samples: Int = 0)
    private val hosts = mutableListOf<Host>()

    private fun id(value: Any?): String = if (value == null) "unknown" else
        "${value.javaClass.simpleName}@${System.identityHashCode(value)}"

    private fun field(owner: Any?, name: String): Any? {
        var type: Class<*>? = owner?.javaClass
        while (type != null) {
            try {
                return type.getDeclaredField(name).apply { isAccessible = true }.get(owner)
            } catch (_: NoSuchFieldException) {
                type = type.superclass
            }
        }
        return null
    }

    // Catch locally: a failing diagnostic/report must not reach BaseHook's failure reporter.
    private fun safe(stage: String = "sample", block: () -> Unit) {
        try { block() }
        catch (error: Exception) { errorMarker(stage, error) }
        catch (error: LinkageError) { errorMarker(stage, error) }
    }

    private val errors = AtomicInteger()
    private fun errorMarker(stage: String, error: Throwable) {
        if (errors.incrementAndGet() > 4) return
        try { emit("event=sample.error stage=$stage kind=${error.javaClass.simpleName}") }
        catch (_: Exception) { /* Reporting is optional. */ }
        catch (_: LinkageError) { /* Reporting is optional. */ }
    }

    private fun emit(message: String) {
        val n = records.incrementAndGet()
        if (n <= LIMIT) Log.i("MiquidAssDiag", "[WPSTART] rev=$REVISION " +
            "pid=${Process.myPid()} tid=${Process.myTid()} ns=${SystemClock.elapsedRealtimeNanos()} seq=$n $message")
        else if (n == LIMIT + 1) Log.i("MiquidAssDiag", "[WPSTART] rev=$REVISION limit=$LIMIT reached")
    }

    private fun managerState(manager: Any?): String = "manager=${id(manager)} " +
        "device=${field(manager, "isDeviceSupport")} aod=${field(manager, "mAodEnable")} " +
        "fullScreen=${field(manager, "mAodFullScreenEnable")} support=${field(manager, "isFullAodSupport")} " +
        "handler=${id(field(manager, "mHandler"))}"

    private fun hostState(): String = synchronized(hostLock) {
        hosts.removeAll { it.ref.get() == null }
        // These are observed instances, not an assumed global singleton or a registry lookup.
        "observedHosts=" + hosts.joinToString(",", "[", "]") { item ->
            val host = item.ref.get()
            "${id(host)}:raw=${field(host, "mFullAodEnable")}:lastScreen=${item.result}"
        }
    }

    private fun source(): String = if (stacks.incrementAndGet() > 8) "budget" else
        Throwable().stackTrace.asSequence()
            .filter { it.className.startsWith("com.android.") || it.className.startsWith("com.miui.") }
            .take(7).joinToString("<-") { "${it.className}.${it.methodName}:${it.lineNumber}" }

    fun install(loader: ClassLoader): AutoCloseable {
        safe { emit("event=install.begin expected=6 budget=$LIMIT") }
        val handles = mutableListOf<AutoCloseable>()
        val managerName = "com.android.keyguard.fullaod.MiuiFullAodManager"
        val observerName = "$managerName\$2"
        val runnableName = "$managerName\$2\$\$ExternalSyntheticLambda0"
        var successes = 0

        fun installOne(name: String, resolve: () -> List<Executable>, kind: String,
                       manager: (Any?) -> Any?, details: (Any?) -> String = { "" }) {
            safe("install.$name") {
                val targets = resolve()
                check(targets.isNotEmpty())
                val handle = engine.transaction("diagnostics.wallpaper-startup.$name") {
                    targets.forEachIndexed { index, target ->
                        observe(target, "observe$index") { chain, phase ->
                            val before = phase == "before"
                            // Always balance nested calls, even if a nested call exhausts the budget.
                            val list = frames.get()
                            if (!before && list?.lastOrNull()?.kind != kind) return@observe
                            if (before) safe {
                                val active = list ?: mutableListOf<Frame>().also { frames.set(it) }
                                active += Frame(calls.incrementAndGet(), kind, records.get() < LIMIT)
                            }
                            try {
                                safe {
                                    val active = frames.get().orEmpty()
                                    val frame = active.lastOrNull() ?: return@safe
                                    if (!frame.sampled) return@safe
                                    val args = if (kind == "observer")
                                        "value=${chain.getArg(0)} changed=${chain.getArg(1)}" else ""
                                    emit("event=$kind.$phase call=${frame.call} parent=${active.dropLast(1).lastOrNull()?.call ?: 0} " +
                                        "owner=${id(chain.thisObject)} $args ${details(chain.thisObject)} " +
                                        "${managerState(manager(chain.thisObject))} ${hostState()} " +
                                        if (before && kind == "publish") "source=${source()}" else "")
                                }
                            } finally {
                                if (!before) {
                                    frames.get()?.let { active ->
                                        if (active.isNotEmpty()) active.removeAt(active.lastIndex)
                                        if (active.isEmpty()) frames.remove()
                                    }
                                }
                            }
                        }
                    }
                }
                if (handle != null) { handles += handle; successes++ }
                emit("event=install hook=$name ok=${handle != null}")
            }
        }

        // Install producer methods before constructors; no reflective construction/initialization is requested.
        installOne("observer", {
            listOf(loader.loadClass(observerName).getDeclaredMethod("handleValueChanged",
                Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!))
        }, "observer", { field(it, "this\$0") }, { "classId=${field(it, "\$r8\$classId")}" })
        installOne("posted", { listOf(loader.loadClass(runnableName).getDeclaredMethod("run")) },
            "posted", { field(field(it, "f\$0"), "this\$0") },
            { "observer=${id(field(it, "f\$0"))} classId=${field(it, "\$r8\$classId")}" })
        installOne("publish", { listOf(loader.loadClass(managerName).getDeclaredMethod("updateFullAodEnable")) },
            "publish", { it })
        installOne("settings", { listOf(loader.loadClass(managerName).getDeclaredMethod("updateSettings")) },
            "settings", { it })
        installOne("managerCtor", { loader.loadClass(managerName).declaredConstructors.toList() },
            "construct", { it })

        safe("install.host") {
            val target = loader.loadClass("com.android.keyguard.injector.DozeServiceHostInjector")
                .getDeclaredMethod("isCurrentScreenFullAodEnabled")
            val handle = engine.transaction("diagnostics.wallpaper-startup.host") {
                after(target, "read") { chain, result ->
                    safe {
                        if (records.get() < LIMIT) {
                            val owner = chain.thisObject
                            if (owner != null) synchronized(hostLock) {
                                hosts.removeAll { it.ref.get() == null }
                                val raw = field(owner, "mFullAodEnable")
                                val item = hosts.firstOrNull { it.ref.get() === owner }
                                    ?: Host(WeakReference(owner), null, null).also {
                                        if (hosts.size == 4) hosts.removeAt(0)
                                        hosts += it
                                    }
                                val changed = raw != item.raw || result != item.result
                                item.raw = raw; item.result = result
                                val active = frames.get()?.lastOrNull()
                                if (item.samples++ < 12 || changed || active != null)
                                    emit("event=host.read host=${id(owner)} raw=$raw screenResult=$result " +
                                        "parent=${active?.call ?: 0} scope=${active?.kind ?: "none"}")
                            }
                        }
                    }
                    result
                }
            }
            if (handle != null) { handles += handle; successes++ }
            emit("event=install hook=host ok=${handle != null}")
        }
        safe { emit("event=install.complete groups=$successes expected=6 budget=$LIMIT") }
        return AutoCloseable {
            handles.asReversed().forEach { handle -> safe { handle.close() } }
            synchronized(hostLock) { hosts.clear() }
            frames.remove()
        }
    }
}
