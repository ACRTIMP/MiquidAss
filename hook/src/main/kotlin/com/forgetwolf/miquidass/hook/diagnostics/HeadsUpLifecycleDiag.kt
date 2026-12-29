package com.forgetwolf.miquidass.hook.diagnostics

import android.app.Notification
import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.util.WeakHashMap

/** Bounded, read-only HUN creation/binding/selection trace. No notification text or keys. */
internal class HeadsUpLifecycleDiag(private val engine: BaseHook) {
    private val access = HostAccess()
    private var count = 0
    private val visibleSamples = WeakHashMap<Any, String>()
    @Volatile private var closed = false
    private fun id(value: Any?) = value?.let(System::identityHashCode) ?: 0
    private fun field(value: Any?, name: String): Any? = value?.let {
        runCatching { access.nullableField(it, name) }.getOrNull()
    }
    @Synchronized private fun available() = !closed && count < 320
    @Synchronized private fun record(event: String, detail: String) {
        if (closed || count >= 320) return
        count++
        Log.i("MiquidAssHun", "rev=hun1 t=${SystemClock.uptimeMillis()} tid=${android.os.Process.myTid()} n=$count event=$event $detail")
        if (count == 320) Log.i("MiquidAssHun", "rev=hun1 event=truncated cap=320")
    }
    private fun remote(value: Any?): String = "rv=${id(value)} layout=${(value as? RemoteViews)?.layoutId}"
    private fun view(value: Any?): String {
        val v = value as? View ?: return "0"
        val tag = (v.tag as? String)?.takeIf { it in setOf("base", "headsUp", "compactHUN",
            "compactMessagingHUN", "conversation", "big", "bigText", "bigPicture") } ?: "other"
        return "${id(v)}:$tag:h${v.height}:mh${v.measuredHeight}:v${v.visibility}"
    }
    private fun snapshot(content: Any, event: String, result: Any? = null) {
        if (!available()) return
        if (event == "visible" && field(content, "mHeadsUpChild") == null &&
            field(content, "mIsHeadsUp") != true && field(content, "mHeadsUpAnimatingAway") != true) return
        val row = field(content, "mContainingNotification")
        val detail = "content=${id(content)} row=${id(row)} result=$result " +
            "visible=${field(content, "mVisibleType")} start=${field(content, "mTransformationStartVisibleType")} " +
            "small=${field(content, "mSmallHeight")} hunHeight=${field(content, "mHeadsUpHeight")} " +
            "contentHeight=${field(content, "mContentHeight")} unrestricted=${field(content, "mUnrestrictedContentHeight")} " +
            "headsUp=${field(content, "mIsHeadsUp")} away=${field(content, "mHeadsUpAnimatingAway")} " +
            "compact=${field(content, "mIsHUNCompact")} keyguard=${field(row, "mOnKeyguard")} " +
            "rowHun=${field(row, "mIsHeadsUp")} actual=${field(row, "mActualHeight")} " +
            "private=${id(field(row, "mPrivateLayout"))} public=${id(field(row, "mPublicLayout"))} " +
            "contracted=${view(field(content, "mContractedChild"))} " +
            "expanded=${view(field(content, "mExpandedChild"))} hun=${view(field(content, "mHeadsUpChild"))} " +
            "wrapper=${field(content, "mHeadsUpWrapper")?.javaClass?.simpleName}"
        if (event == "visible") synchronized(visibleSamples) {
            if (visibleSamples[content] == detail) return
            visibleSamples[content] = detail
        }
        record(event, detail)
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        val handles = mutableListOf<AutoCloseable>()
        fun ability(name: String, install: BaseHook.Installation.() -> Unit) {
            engine.transaction("diagnostics.hun-$name", install)?.let(handles::add)
        }
        val prefix = "com.android.systemui.statusbar.notification.row."
        for (name in listOf("createHeadsUpContentView", "createCompactHeadsUpContentView")) {
            ability("builder-$name") {
                after(Notification.Builder::class.java.getDeclaredMethod(name), name) { chain, result ->
                    if (available()) record("create", "kind=$name builder=${id(chain.thisObject)} " +
                        "notification=${id(field(chain.thisObject, "mN"))} ${remote(result)}")
                    result
                }
            }
        }
        ability("one-line") {
            val injector = loader.loadClass(prefix + "NotificationRowContentBinderInjectorImpl")
            after(injector.getDeclaredMethod("useOneLine", Context::class.java, Context::class.java,
                Notification::class.java), "decision") { chain, result ->
                if (available()) record("one-line", "notification=${id(chain.getArg(2))} result=$result")
                result
            }
            after(injector.getDeclaredMethod("buildOneLineContent", Notification::class.java,
                Boolean::class.javaPrimitiveType!!, Context::class.java), "create") { chain, result ->
                if (available()) record("create-one-line", "notification=${id(chain.getArg(0))} " +
                    "headsUp=${chain.getArg(1)} ${remote(result)}")
                result
            }
        }
        ability("apply") {
            val companion = loader.loadClass(prefix + "NotificationRowContentBinderImpl\$Companion")
            val wrapper = loader.loadClass(prefix + "wrapper.NotificationViewWrapper")
            val tracker = loader.loadClass(prefix + "NotificationRowContentBinderImpl\$InflationTaskTracker")
            val callback = loader.loadClass(prefix + "NotificationRowContentBinderImpl\$ApplyCallback")
            val method = companion.declaredMethods.single { it.name == "applyRemoteView" }
            val types = method.parameterTypes
            require(types.size == 18 && types[13] == View::class.java && types[14] == wrapper &&
                types[15] == tracker && types[16] == callback && types[5] == Int::class.javaPrimitiveType &&
                types[1] == Boolean::class.javaPrimitiveType && types[9] == Boolean::class.javaPrimitiveType)
            val getRemote = callback.getDeclaredMethod("getRemoteView").apply { isAccessible = true }
            observe(method, "dispatch") { chain, phase ->
                if (available() && chain.getArg(5) == 4) record("apply-$phase",
                    "entry=${id(chain.getArg(7))} row=${id(chain.getArg(8))} tracker=${id(chain.getArg(15))} " +
                        "inflation=4 sync=${chain.getArg(1)} new=${chain.getArg(9)} " +
                        "existing=${view(chain.getArg(13))} wrapper=${id(chain.getArg(14))} " +
                        remote(getRemote.invoke(chain.getArg(16))))
            }
        }
        ability("listener") {
            val type = loader.loadClass(prefix + "NotificationRowContentBinderImpl\$Companion\$applyRemoteView\$listener\$1")
            for (name in listOf("\$inflationId", "\$row", "\$runningInflations", "\$newContentView",
                "\$existingView", "\$existingWrapper", "\$isNewView")) type.getDeclaredField(name)
            for ((name, arg) in listOf("onViewApplied" to View::class.java, "onError" to Exception::class.java)) {
                observe(type.getDeclaredMethod(name, arg), name) { chain, phase ->
                    val self = chain.thisObject
                    if (available() && field(self, "\$inflationId") == 4) record("$name-$phase",
                        "listener=${id(self)} row=${id(field(self, "\$row"))} " +
                            "tracker=${id(field(self, "\$runningInflations"))} inflation=4 " +
                            "new=${field(self, "\$isNewView")} existing=${view(field(self, "\$existingView"))} " +
                            "wrapper=${id(field(self, "\$existingWrapper"))} " +
                            "applied=${if (name == "onViewApplied") view(chain.getArg(0)) else "none"} " +
                            remote(field(self, "\$newContentView")))
                }
            }
        }
        ability("cancel") {
            val binder = loader.loadClass(prefix + "NotificationRowContentBinderImpl")
            val row = loader.loadClass(prefix + "ExpandableNotificationRow")
            val entry = loader.loadClass("com.android.systemui.statusbar.notification.collection.NotificationEntry")
            observe(binder.getDeclaredMethod("cancelBind", entry, row), "cancel-bind") { chain, phase ->
                if (available()) record("cancel-$phase", "entry=${id(chain.getArg(0))} row=${id(chain.getArg(1))} " +
                    "task=${id(field(chain.getArg(0), "mRunningTask"))}")
            }
            val task = loader.loadClass(prefix + "NotificationRowContentBinderImpl\$AsyncInflationTask")
            task.getDeclaredField("entry"); task.getDeclaredField("row")
            observe(task.getDeclaredMethod("abort"), "abort") { chain, phase ->
                if (available()) record("abort-$phase", "task=${id(chain.thisObject)} " +
                    "entry=${id(field(chain.thisObject, "entry"))} row=${id(field(chain.thisObject, "row"))}")
            }
        }
        ability("selection") {
            val type = loader.loadClass(prefix + "NotificationContentView")
            after(type.getDeclaredMethod("setHeadsUpChild", View::class.java), "child") { chain, result ->
                snapshot(requireNotNull(chain.thisObject), "child-bound")
                result
            }
            after(type.getDeclaredMethod("calculateVisibleType"), "visible") { chain, result ->
                snapshot(requireNotNull(chain.thisObject), "visible", result)
                result
            }
        }
        if (handles.isEmpty()) return null
        return AutoCloseable {
            closed = true
            synchronized(visibleSamples) { visibleSamples.clear() }
            handles.asReversed().forEach { it.close() }
        }
    }
}
