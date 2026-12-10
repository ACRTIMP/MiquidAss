package com.forgetwolf.miquidass.hook.fix.color

import android.app.Notification
import android.content.Context
import android.content.res.Resources
import android.os.Looper
import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import java.lang.reflect.Method

/** Inspected H4 contracts. Scheduling, cache invalidation and construction remain in the host. */
internal class NativeColorRecoveryHost(loader: ClassLoader) {
    private val access = HostAccess()
    private val base = "com.android.systemui.statusbar.notification."
    val controllerClass = loader.loadClass(base + "fullaod.NotifiFullAodController")
    private val contentClass = loader.loadClass(base + "row.NotificationContentViewInjectorImpl")
    private val wrapperClass = loader.loadClass(base + "row.wrapper.NotificationViewWrapper")
    private val rowClass = loader.loadClass(base + "row.ExpandableNotificationRow")
    private val entryClass = loader.loadClass(base + "collection.NotificationEntry")
    private val stageClass = loader.loadClass(base + "row.RowContentBindStage")
    private val adapterClass = loader.loadClass(base + "collection.EntryAdapter")
    private val callbackClass = loader.loadClass(base + "row.NotifBindPipeline\$BindCallback")
    private val taskClass = loader.loadClass(base + "row.NotificationRowContentBinderImpl\$AsyncInflationTask")
    val paint: Method = contentClass.getDeclaredMethod("updateNativeContentTextColor", View::class.java, wrapperClass, Context::class.java)
    val publication: Method = controllerClass.getDeclaredMethod("updateNotificationStyle")
    val completion: Method = taskClass.getDeclaredMethod("onAsyncInflationFinished")
    val error: Method = taskClass.getDeclaredMethod("handleError", Exception::class.java)
    val cancellation: Method = taskClass.getDeclaredMethod("abort")
    private val full = controllerClass.getDeclaredField("mEnableFullAod")
    private val dark = controllerClass.getDeclaredField("mDarkMode")
    // Verified against the host DEX and framework resource table. JADX labels this operand
    // materialColorShadow incorrectly; a resource entry need not have an android.R field.
    // Resolve only the ID here; getColor below still uses each caller's themed Context.
    private val textColor = Resources.getSystem()
        .getIdentifier("materialColorOnSurface", "color", "android")
        .also { check(it != 0) { "Missing android:color/materialColorOnSurface" } }
    private val google = loader.loadClass("com.miui.systemui.notification.NotificationSettingsHelper")
        .getDeclaredMethod("showGoogleStyle")
    private val native = loader.loadClass(base + "row.wrapper.NotificationViewWrapperInjector")
        .getDeclaredMethod("isNativeNotificationViewWrapper", wrapperClass)
    private val miuiAction = loader.loadClass("com.miui.systemui.notification.MiuiNotificationCompat")
        .getDeclaredMethod("getMiuiAction", Notification::class.java)
    private val custom = loader.loadClass("com.miui.systemui.notification.MiuiBaseNotifUtil")
        .getDeclaredMethod("isCustomViewNotification", Notification::class.java)
    private val progress = loader.loadClass("com.miui.systemui.notification.MiuiBaseNotifUtil")
        .getDeclaredMethod("hasProgressbar", Notification::class.java)
    private val prepare = adapterClass.getMethod("prepareForInflation")
    private val mark = adapterClass.getMethod("markForReinflation", stageClass)
    private val rebind = stageClass.getDeclaredMethod("requestRebind", entryClass, callbackClass)
    private val bindFlags = taskClass.getDeclaredMethod("getReInflateFlags")
    private val slots = listOf("Contracted", "Expanded", "HeadsUp")

    data class Owner(val row: Any, val entry: Any, val sbn: Any, val controller: Any)

    init {
        listOf(paint, publication, completion, error, cancellation, google, native, miuiAction, custom, progress, prepare, mark, rebind, bindFlags)
            .forEach { it.isAccessible = true }
        full.isAccessible = true
        dark.isAccessible = true
    }

    fun mainThread() = Looper.myLooper() === Looper.getMainLooper()

    fun phase(controller: Any, entering: Boolean): Boolean {
        val fullAod = full.get(null) as? Boolean
        val darkMode = dark.get(null) as? Boolean
        val googleStyle = google.invoke(null) as? Boolean
        if (fullAod != entering || darkMode != false || googleStyle != true ||
            access.nullableField(controller, "mIsGlassMode") != false) return false
        val material = access.lazy(access.field(controller, "mNotificationMaterialStateInteractor"))
        return ColorRecoveryPolicy.permits(fullAod, darkMode,
            access.call(material, "isGlassMaterialType") as? Boolean, googleStyle, entering)
    }

    fun owner(row: Any): Owner {
        val entry = access.call(row, "getEntry")
        val injector = access.call(row, "getInjector")
        return Owner(row, entry, access.field(entry, "mSbn"), access.field(injector, "notifiFullAodController"))
    }

    fun ordinary(owner: Owner): Boolean {
        val row = owner.row
        if (!rowClass.isInstance(row) || access.call(row, "isChildInGroup") != true ||
            access.field(row, "mRemoved") != false || access.field(row, "mDismissed") != false ||
            access.call(row, "getNotificationParent").let { access.field(it, "mIsSummaryWithChildren") } != true ||
            access.call(row, "isPromotedOngoing") != false ||
            access.field(owner.sbn, "mIsFocusNotification") != false) return false
        val notification = access.call(owner.sbn, "getNotification") as Notification
        // USB ongoing notifications without functional actions remain eligible.
        // Do not call isStickyAndNotDemoted(): that host query also writes mIsDemoted.
        if (notification.fullScreenIntent != null || notification.category == Notification.CATEGORY_CALL ||
            access.field(owner.sbn, "isMediaNotification") != false ||
            progress.invoke(null, notification) != false ||
            custom.invoke(null, notification) != false || miuiAction.invoke(null, notification) != null ||
            (notification.flags and Notification.FLAG_ONGOING_EVENT != 0 && !notification.actions.isNullOrEmpty())) return false
        return true
    }

    data class Paint(val owner: Owner, val slot: String)

    fun paintOwner(root: View, wrapper: Any, requested: Context): Paint? {
        if (!ColorRecoveryPolicy.standardWrapper(wrapper.javaClass.simpleName) || native.invoke(null, wrapper) != true) return null
        val row = access.field(wrapper, "mRow")
        if (access.field(wrapper, "mView") !== root) return null
        val owner = owner(row)
        if (!ordinary(owner) || !phase(owner.controller, entering = true) ||
            access.field(owner.sbn, "showingFullAodStyle") != false) return null
        val slot = currentSlot(row, root, wrapper) ?: return null
        // Actual effective host paint on ordinary-context content; never inspect notification text.
        val normal = root.context.getColor(textColor)
        return if (requested.getColor(textColor) != normal) Paint(owner, slot) else null
    }

    private fun currentSlot(row: Any, root: Any, wrapper: Any): String? {
        val content = access.call(row, "getPrivateLayout")
        return slots.firstOrNull { access.nullableField(content, "m${it}Child") === root &&
            access.nullableField(content, "m${it}Wrapper") === wrapper }
    }

    fun current(row: Any, record: ColorRecoveryRegistry.Record): Owner? {
        val owner = owner(row)
        if (owner.entry !== record.entry.get() || owner.sbn !== record.sbn.get() ||
            owner.controller !== record.controller.get() || !ordinary(owner)) return null
        return owner.takeIf { record.roots.any { root ->
            val view = root.root.get(); val wrapper = root.wrapper.get()
            view != null && wrapper != null && currentSlot(row, view, wrapper) == root.slot
        } }
    }

    fun hostRestoring(owner: Owner) = access.field(owner.sbn, "showingFullAodStyle") == true

    fun rebind(owner: Owner) {
        val stage = access.field(owner.row, "mRowContentBindStage")
        // getStageParams otherwise manufactures an unregistered fallback; do not submit orphan rows.
        val params = access.field(stage, "mContentParams") as Map<*, *>
        check(params.containsKey(owner.entry)) { "No registered host bind parameters" }
        val listener = access.field(stage, "mBindRequestListener")
        val pipeline = access.field(listener, "f\$0")
        val bindings = access.field(pipeline, "mBindEntries") as Map<*, *>
        val binding = checkNotNull(bindings[owner.entry]) { "No registered host bind entry" }
        check(access.nullableField(binding, "row") === owner.row) { "Host bind row changed" }
        val adapter = access.call(owner.row, "getEntryAdapter")
        check(access.call(adapter, "isViewBacked") == true)
        prepare.invoke(adapter)  // clearPackageContext
        mark.invoke(adapter, stage)  // host-owned content flags and RemoteViews cache invalidation
        rebind.invoke(stage, owner.entry, null)  // host queue, task cancellation and completion
    }

    fun taskOwner(task: Any) = access.field(task, "row") to access.field(task, "entry")
    fun activeTask(task: Any, entry: Any) = access.nullableField(entry, "mRunningTask") === task
    fun completedFlags(task: Any) = bindFlags.invoke(task) as Int

    /** Exit phase alone cannot settle a task constructed earlier with the AOD dark context. */
    fun normalTaskContext(task: Any, row: Any): Boolean {
        val context = access.field(task, "context") as Context
        val normal = (row as View).context
        return context.getColor(textColor) == normal.getColor(textColor)
    }
}
