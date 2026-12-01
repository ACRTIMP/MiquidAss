package com.forgetwolf.miquidass.hook.diagnostics

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.IdentityHashMap

/**
 * Diagnostic-only notification identity probe.
 *
 * Never reads or prints notification title/text. Records package, key hash, channel,
 * group-summary flags, wrapper/root identity, real button resource lookup and one-shot
 * layout geometry. Used to distinguish classic group headers from native individual rows.
 */
class NotificationIdentityDiag(private val engine: BaseHook) {
    companion object {
        const val REVISION = "card-identity-3-alpha15"
        private val TARGETS = setOf("com.tencent.mobileqq", "com.android.shell", "android")
        private const val SYSTEMUI = "com.android.systemui"
        private const val ANDROID = "android"
    }

    private val access = HostAccess()
    private val recorder = DiagnosticRecorder(900) { Log.i("MiquidAssCard", "[NID] $it") }
    private val pendingLayouts = IdentityHashMap<View, () -> Unit>()
    private val bindDepth = ThreadLocal.withInitial { 0 }
    private val wrapperCounts = Collections.synchronizedMap(WeakHashMap<Any, Int>())
    private val headerCounts = Collections.synchronizedMap(WeakHashMap<Any, Int>())
    private val layoutCounts = Collections.synchronizedMap(WeakHashMap<Any, Int>())

    private fun allow(store: MutableMap<Any, Int>, key: Any, max: Int): Boolean = synchronized(store) {
        val next = (store[key] ?: 0) + 1
        store[key] = next
        next <= max
    }

    private fun read(block: () -> Any?): Any? = try { block() }
        catch (_: Exception) { null } catch (_: LinkageError) { null }
    private fun field(owner: Any?, name: String): Any? = owner?.let { read { access.nullableField(it, name) } }
    private fun call(owner: Any?, name: String): Any? = owner?.let { read { access.call(it, name) } }
    private fun id(owner: Any?): String = owner?.let { "${it.javaClass.simpleName}@${System.identityHashCode(it)}" } ?: "absent"

    private fun resourceName(view: View): String = try {
        view.resources.getResourceName(view.id)
    } catch (_: Throwable) {
        "0x${Integer.toHexString(view.id)}"
    }

    private fun visual(view: View?): String {
        if (view == null) return "absent"
        return "${view.javaClass.name} id=${resourceName(view)} instance=${id(view)} vis=${view.visibility} w=${view.width} h=${view.height}"
    }

    private fun geometry(view: View?): String {
        if (view == null) return "absent"
        val lp = view.layoutParams
        val lpText = if (lp == null) "lp=?" else "lp=${lp.javaClass.simpleName}:${lp.width}x${lp.height}"
        val margin = if (lp is ViewGroup.MarginLayoutParams) {
            " m=${lp.leftMargin},${lp.topMargin},${lp.rightMargin},${lp.bottomMargin} relative=${lp.marginStart},${lp.marginEnd}"
        } else ""
        return "${view.javaClass.name} id=${resourceName(view)} vis=${view.visibility} instance=${id(view)} " +
            "l=${view.left} t=${view.top} r=${view.right} b=${view.bottom} " +
            "w=${view.width} h=${view.height} mw=${view.measuredWidth} mh=${view.measuredHeight} " +
            "min=${view.minimumWidth}x${view.minimumHeight} $lpText$margin pad=${view.paddingLeft},${view.paddingTop},${view.paddingRight},${view.paddingBottom} " +
            "trans=${view.translationX},${view.translationY} laidOut=${view.isLaidOut} requested=${view.isLayoutRequested}"
    }

    private fun safeTag(view: View?): String {
        val tag = view?.tag ?: return "null"
        return if (tag is String && tag in setOf("base", "big", "oneLine", "oneLine_transparent", "bigText", "bigPicture", "inbox",
            "messaging", "conversation", "call", "progress", "media", "bigMediaNarrow")) {
            tag
        } else {
            tag.javaClass.simpleName
        }
    }

    private fun drawableInfo(view: View?): String {
        if (view == null) return "absent"
        val background = view.background
        val image = (view as? ImageView)?.drawable
        val pill = field(view, "mPillDrawable")
        return "bg=${background?.javaClass?.name ?: "null"} " +
            "drawable=${image?.javaClass?.name ?: "null"} pill=${id(pill)}"
    }

    private fun findStatus(root: View?, name: String, pkg: String): String {
        if (root == null) return "root_absent"
        val id = try { root.resources.getIdentifier(name, "id", pkg) } catch (error: Throwable) {
            return "lookup_error:${error.javaClass.simpleName}"
        }
        if (id == 0) return "no_resource"
        val view = read { root.findViewById<View>(id) } as? View
        return if (view == null) "id=$id absent" else "id=$id ${visual(view)}"
    }

    private fun find(root: View?, name: String, pkg: String): View? {
        if (root == null) return null
        val id = try { root.resources.getIdentifier(name, "id", pkg) } catch (_: Throwable) { 0 }
        if (id == 0) return null
        return read { root.findViewById<View>(id) } as? View
    }

    private fun findAny(root: View?, name: String): View? =
        find(root, name, SYSTEMUI) ?: find(root, name, ANDROID)

    private fun target(row: Any?): Pair<String, Any?>? {
        if (row == null) return null
        val entry = call(row, "getEntry") ?: return null
        val sbn = field(entry, "mSbn") ?: return null
        val pkg = call(sbn, "getPackageName") as? String ?: return null
        if (pkg !in TARGETS) return null
        return pkg to sbn
    }

    private fun identity(row: Any?, sbn: Any?): String {
        val notification = call(sbn, "getNotification")
        val key = call(sbn, "getKey") as? String
        val channel = (call(sbn, "getChannelId") as? String)
            ?: (call(notification, "getChannelId") as? String) ?: "?"
        val summary = call(notification, "isGroupSummary") as? Boolean
        val child = call(row, "isChildInGroup") as? Boolean
        val children = (call(row, "getAttachedChildren") as? Collection<*>)?.size
        return "keyHash=${key?.hashCode() ?: "?"} channel=$channel summary=$summary child=$child children=$children"
    }

    private fun staticBoolean(method: Method): Any? = try { method.invoke(null) }
        catch (_: Exception) { null } catch (_: LinkageError) { null }

    private fun expandGetter(wrapper: Any?): String {
        if (wrapper == null) return "absent"
        val value = read { wrapper.javaClass.getMethod("getExpandButton").invoke(wrapper) }
        return visual(value as? View)
    }

    private fun scheduleLayout(key: Any, view: View?, tag: String, block: () -> Unit) {
        if (view == null || recorder.exhausted || pendingLayouts.containsKey(view)) return
        if (!allow(layoutCounts, key, 4)) return
        if (view.isLaidOut && !view.isLayoutRequested && view.width > 0 && view.height > 0) {
            block()
            return
        }
        val observer = view.viewTreeObserver
        lateinit var listener: ViewTreeObserver.OnPreDrawListener
        lateinit var detach: View.OnAttachStateChangeListener
        fun remove() {
            if (observer.isAlive) observer.removeOnPreDrawListener(listener)
            val current = view.viewTreeObserver
            if (current !== observer && current.isAlive) current.removeOnPreDrawListener(listener)
            view.removeOnAttachStateChangeListener(detach)
            pendingLayouts.remove(view)
        }
        listener = ViewTreeObserver.OnPreDrawListener {
            remove()
            if (!recorder.exhausted) {
                try {
                    if (view.isLaidOut && !view.isLayoutRequested && view.width > 0 && view.height > 0) block()
                    else recorder.record("layout-unavailable", "tag=$tag view=${id(view)}")
                } catch (error: Exception) { engine.failure("card-identity.layout", error) }
                catch (error: LinkageError) { engine.failure("card-identity.layout-link", error) }
            }
            true
        }
        detach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) { remove() }
        }
        pendingLayouts[view] = { remove() }
        try {
            view.addOnAttachStateChangeListener(detach)
            observer.addOnPreDrawListener(listener)
        } catch (error: Exception) {
            remove()
            engine.failure("card-identity.layout-listener", error)
        }
    }

    private fun logWrap(
        row: Any?,
        wrapper: Any?,
        google: Method,
        nativeCheck: Method,
        phase: String = "create",
    ) {
        if (recorder.exhausted || wrapper == null) return
        if (!allow(wrapperCounts, wrapper, 6)) return
        val (pkg, sbn) = target(row) ?: return
        val root = field(wrapper, "mView") as? View
        val native = try { nativeCheck.invoke(null, wrapper) } catch (_: Exception) { null }
        val payload = "phase=$phase t=${SystemClock.elapsedRealtime()} pkg=$pkg ${identity(row, sbn)} " +
            "row=${id(row)} wrapperId=${id(wrapper)} rootId=${id(root)} google=${staticBoolean(google)} wrapper=${wrapper.javaClass.name} native=$native " +
            "root=${visual(root)} rootTag=${safeTag(root)} getExpand=${expandGetter(wrapper)} " +
            "expand_button=${findStatus(root, "expand_button", ANDROID)} " +
            "flagSendMotionEvents=${findStatus(root, "flagSendMotionEvents", ANDROID)} " +
            "expand_pill=${findStatus(root, "expand_button_pill", ANDROID)} " +
            "expand_icon=${findStatus(root, "expand_button_icon", ANDROID)} " +
            "expand_number=${findStatus(root, "expand_button_number", ANDROID)} " +
            "expand_touch=${findStatus(root, "expand_button_touch_container", ANDROID)} " +
            "collapse=${findStatus(root, "collapse_button", SYSTEMUI)} " +
            "miuiAction=${findStatus(root, "miui_action", SYSTEMUI)} " +
            "leftIcon=${findStatus(root, "left_icon", ANDROID)} " +
            "expandDrawable=${drawableInfo(find(root, "expand_button", ANDROID))} " +
            "collapseDrawable=${drawableInfo(find(root, "collapse_button", SYSTEMUI))}"
        recorder.record("wrap", payload)

        scheduleLayout(wrapper, root, "wrap") {
            val prefix = "phase=layout t=${SystemClock.elapsedRealtime()} pkg=$pkg ${identity(row, sbn)} " +
                "row=${id(row)} wrapperId=${id(wrapper)} rootId=${id(root)} trigger=$phase native=$native rootTag=${safeTag(root)} "
            // One view per record: a complete tree snapshot can exceed logcat's entry size.
            val views = linkedMapOf("root" to root)
            for (name in listOf("expand_button", "expand_button_pill", "expand_button_icon",
                "expand_button_number", "expand_button_touch_container", "left_icon", "icon",
                "notification_headerless_view_row", "notification_headerless_view_column",
                "notification_top_line", "notification_main_column", "title", "text")) {
                views[name] = find(root, name, ANDROID)
            }
            for (name in listOf("app_icon", "app_im_icon", "icon_slot", "row_icon_and_main", "notification_main_column")) {
                views["sysui/$name"] = find(root, name, SYSTEMUI)
            }
            views["collapse_button"] = find(root, "collapse_button", SYSTEMUI)
            views["miui_action"] = find(root, "miui_action", SYSTEMUI)
            views.forEach { (name, view) ->
                recorder.record("view", prefix + "slot=$name ${geometry(view)} ${drawableInfo(view)}")
            }
        }
    }

    private fun logGroupHeader(injector: Any?, google: Method) {
        val container = field(injector, "view") ?: return
        val row = field(container, "mContainingNotification")
            ?: call(container, "getContainingNotification")
            ?: return
        val (pkg, sbn) = target(row) ?: return
        val miuiHeader = field(injector, "mMiuiGroupHeader")
        val collapsed = field(injector, "mCollapsedButton") as? View
        val groupInfo = field(injector, "mGroupInfo") as? View
        val frameworkHeader = field(container, "mGroupHeader") as? View
        val headerKey = miuiHeader ?: frameworkHeader ?: return
        if (!allow(headerCounts, headerKey, 2)) return
        val payload = "phase=create t=${SystemClock.elapsedRealtime()} pkg=$pkg ${identity(row, sbn)} " +
            "google=${staticBoolean(google)} miuiHeader=${id(miuiHeader)} " +
            "collapse=${visual(collapsed)} groupInfo=${visual(groupInfo)} " +
            "frameworkHeader=${visual(frameworkHeader)}"
        recorder.record("groupHeader", payload)

        val layoutTarget = (miuiHeader as? View) ?: frameworkHeader
        scheduleLayout(headerKey, layoutTarget, "group-header") {
            val layout = "phase=layout t=${SystemClock.elapsedRealtime()} pkg=$pkg ${identity(row, sbn)} " +
                "google=${staticBoolean(google)} miuiHeader=${geometry(miuiHeader as? View)} " +
                "collapse=${geometry(collapsed)} groupInfo=${geometry(groupInfo)} " +
                "frameworkHeader=${geometry(frameworkHeader)} " +
                "collapseDrawable=${drawableInfo(collapsed)}"
            recorder.record("groupHeader", layout)
        }
    }

    private fun installWrap(loader: ClassLoader): AutoCloseable? {
        val wrapperType = loader.loadClass("com.android.systemui.statusbar.notification.row.wrapper.NotificationViewWrapper")
        val rowType = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow")
        val injectorType = loader.loadClass("com.android.systemui.statusbar.notification.row.wrapper.NotificationViewWrapperInjector")
        val settingsType = loader.loadClass("com.miui.systemui.notification.NotificationSettingsHelper")

        val wrap = wrapperType.getDeclaredMethod("wrap", Context::class.java, View::class.java, rowType)
        val nativeCheck = injectorType.getDeclaredMethod("isNativeNotificationViewWrapper", wrapperType)
        val google = settingsType.getDeclaredMethod("showGoogleStyle")

        return engine.transaction("diagnostics.card-identity.wrap") {
            after(wrap, "wrap") { chain, result ->
                try {
                    logWrap(chain.getArg(2), result, google, nativeCheck)
                } catch (_: Exception) {
                } catch (_: LinkageError) {
                }
                result
            }
            val updates = listOf("NotificationHeaderViewWrapper", "NotificationTemplateViewWrapper",
                "MiuiNotificationViewWrapper").map { name ->
                loader.loadClass("com.android.systemui.statusbar.notification.row.wrapper.$name")
                    .getDeclaredMethod("onContentUpdated", rowType)
            }
            updates.forEachIndexed { index, method ->
                observe(method, "content-$index") { chain, phase ->
                    if (phase == "before") bindDepth.set((bindDepth.get() ?: 0) + 1)
                    else {
                        val depth = ((bindDepth.get() ?: 0) - 1).coerceAtLeast(0)
                        bindDepth.set(depth)
                        if (depth == 0) {
                            bindDepth.remove()
                            if (phase == "after") logWrap(chain.getArg(0), chain.thisObject, google, nativeCheck, "bound")
                        }
                    }
                }
            }

        }
    }

    private fun installGroupHeader(loader: ClassLoader): AutoCloseable? {
        val groupType = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationChildrenContainerInjectorImpl")
        val settingsType = loader.loadClass("com.miui.systemui.notification.NotificationSettingsHelper")
        val updateHeader = groupType.getDeclaredMethod(
            "updateMiuiHeader",
            Boolean::class.javaPrimitiveType!!,
        )
        val google = settingsType.getDeclaredMethod("showGoogleStyle")

        return engine.transaction("diagnostics.card-identity.group-header") {
            after(updateHeader, "miui-header") { chain, result ->
                try {
                    logGroupHeader(chain.thisObject, google)
                } catch (_: Exception) {
                } catch (_: LinkageError) {
                }
                result
            }
        }
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        val handles = mutableListOf<AutoCloseable>()
        try {
            installWrap(loader)?.let { handles += it }
        } catch (error: Exception) {
            engine.failure("card-identity.wrap.initialize", error)
        } catch (error: LinkageError) {
            engine.failure("card-identity.wrap.link", error)
        }
        try {
            installGroupHeader(loader)?.let { handles += it }
        } catch (error: Exception) {
            engine.failure("card-identity.group.initialize", error)
        } catch (error: LinkageError) {
            engine.failure("card-identity.group.link", error)
        }

        if (handles.isEmpty()) return null
        engine.log("card identity: $REVISION installed=${handles.size}")
        return AutoCloseable {
            handles.asReversed().forEach { it.close() }
            pendingLayouts.values.toList().forEach { it() }
            bindDepth.remove()
        }
    }
}
