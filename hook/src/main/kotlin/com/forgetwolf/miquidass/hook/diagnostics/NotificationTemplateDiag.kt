package com.forgetwolf.miquidass.hook.diagnostics

import android.content.Context
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.TextView
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Read-only template observations. No template eligibility or geometry is changed. */
internal class NotificationTemplateDiag(private val engine: BaseHook) {
    private val access = HostAccess()
    private val trace = AdaptationDiagnostics("MiquidAssCard", "H3CARD", 240)
    private val generations = WeakHashMap<View, Long>()
    private val pending = WeakHashMap<View, Sample>()
    private var closed = false
    private val tags = setOf("headsUp", "compactHUN", "compactMessagingHUN", "bigText", "bigPicture")
    private val wrappers = setOf("NotificationTemplateViewWrapper",
        "NotificationCompactHeadsUpTemplateViewWrapper", "NotificationCompactMessagingTemplateViewWrapper",
        "NotificationBigTextTemplateViewWrapper", "NotificationBigPictureTemplateViewWrapper")

    fun install(loader: ClassLoader): AutoCloseable? {
        val path = "com.android.systemui.statusbar.notification.row."
        val row = loader.loadClass(path + "ExpandableNotificationRow")
        val base = loader.loadClass(path + "wrapper.NotificationViewWrapper")
        val hooks = engine.transaction("diagnostics.card-templates") {
            after(base.getDeclaredMethod("wrap", Context::class.java, View::class.java, row), "wrap") { chain, result ->
                if (result != null) capture(result, chain.getArg(2), "wrap")
                result
            }
            wrappers.map { name -> loader.loadClass(path + "wrapper." + name)
                .getMethod("onContentUpdated", row) }.distinct().forEachIndexed { index, method ->
                observe(method, "update-$index") { chain, phase ->
                    // Subclasses are observed after their own override, not halfway through super.
                    val owner = chain.thisObject
                    if (phase == "after" && owner != null &&
                        owner.javaClass.getMethod("onContentUpdated", row).declaringClass == method.declaringClass)
                        capture(owner, chain.getArg(0), "content")
                }
            }
        }
        Log.i("MiquidAssCard", "[H3CARD] phase=template-install result=${hooks != null} diag=templates cap=240")
        if (hooks == null) return null
        return AutoCloseable {
            closed = true
            pending.values.toList().forEach { it.remove() }
            pending.clear()
            hooks.close()
        }
    }

    private fun capture(owner: Any, row: Any?, phase: String) {
        if (closed || trace.isExhausted()) return
        val root = access.field(owner, "mView") as View
        val tag = root.tag as? String
        if (tag !in tags || owner.javaClass.simpleName !in wrappers) return
        val gen = (generations[root] ?: 0) + 1
        generations[root] = gen
        pending.remove(root)?.remove()
        snapshot(root, owner, row, phase, gen)
        if (trace.isExhausted()) return
        if (pending.size >= 32) {
            trace.record(root, "template-sample-skipped", "diag=templates diagGen=$gen reason=pending-cap")
            return
        }
        Sample(root, owner, row, gen).also { pending[root] = it; it.install() }
    }

    private fun snapshot(root: View, owner: Any?, row: Any?, phase: String, gen: Long) {
        val tag = root.tag as? String ?: "unknown"
        var kind = "unknown"
        var slot = "unknown"
        if (row != null) for ((field, label) in listOf("mPrivateLayout" to "private", "mPublicLayout" to "public")) {
            val layout = access.nullableField(row, field) ?: continue
            for ((child, name) in listOf("mContractedChild" to "contracted", "mExpandedChild" to "expanded", "mHeadsUpChild" to "headsup")) {
                if (access.nullableField(layout, child) === root) { kind = label; slot = name }
            }
        }
        fun find(name: String): View? {
            val id = root.resources.getIdentifier(name, "id", "android")
            return if (id == 0) null else root.findViewById(id)
        }
        val text = find("big_text") as? TextView
        val picture = find("big_picture")
        val actual = when (tag) {
            "bigText" -> owner?.let { access.nullableField(it, "mBigtext") as? View }
            "bigPicture" -> owner?.let { access.nullableField(it, "mImageView") as? View }
            else -> null
        }
        val named = if (tag == "bigText") text else picture
        val main = find("notification_main_column")
        val margins = main?.layoutParams as? ViewGroup.MarginLayoutParams
        val header = find("notification_header")
        val button = find("expand_button")
        fun visibility(view: View?) = when (view?.visibility) {
            View.VISIBLE -> "visible"; View.INVISIBLE -> "invisible"; View.GONE -> "gone"; else -> "missing"
        }
        fun dimen(name: String): Int? {
            val id = root.resources.getIdentifier(name, "dimen", "android")
            return if (id == 0) null else root.resources.getDimensionPixelSize(id)
        }
        val common = "diag=templates phase=$phase template=$tag tag=$tag slot=$slot layoutKind=$kind " +
            "wrapper=${owner?.javaClass?.simpleName ?: "unknown"} rootId=${System.identityHashCode(root)} " +
            "diagGen=$gen genSource=diagnostic-observation attached=${root.isAttachedToWindow} " +
            "rootVisibility=${visibility(root)} shown=${root.isShown} rootMinHeight=${root.minimumHeight} " +
            "rootLpHeight=${root.layoutParams?.height} measuredHeight=${root.measuredHeight} " +
            "hasHeaderlessColumn=${find("notification_headerless_view_column") != null} " +
            "hasTopLine=${find("notification_top_line") != null} hasExpandButton=${button != null} " +
            "mainColumnStart=${margins?.marginStart} mainColumnTop=${margins?.topMargin} " +
            "mainColumnPaddingStart=${main?.paddingStart} mainColumnPaddingTop=${main?.paddingTop} " +
            "density=${root.resources.displayMetrics.density} headerHeight=${header?.height} " +
            "headerLpHeight=${header?.layoutParams?.height} expanderLpHeight=${button?.layoutParams?.height} " +
            "expanderMeasuredHeight=${button?.measuredHeight}"
        val identity = if (tag in setOf("headsUp", "compactHUN", "compactMessagingHUN")) "" else " wrapperViewFound=${actual != null} " +
            "wrapperViewId=${actual?.id} namedViewId=${named?.id} " +
            "wrapperMatchesNamed=${if (actual == null || named == null) "unknown" else (actual === named).toString()}"
        val specific = when (tag) {
            "bigText" -> " bigTextFound=${text != null} bigTextVisibility=${visibility(text)} " +
                "bigTextLineCount=${text?.lineCount} bigTextTextSize=${text?.textSize} bigTextMaxLines=${text?.maxLines}"
            "bigPicture" -> " bigPictureFound=${picture != null} bigPictureVisibility=${visibility(picture)} " +
                "bigPictureMeasuredWidth=${picture?.measuredWidth} bigPictureMeasuredHeight=${picture?.measuredHeight} " +
                "bigPictureLpWidth=${picture?.layoutParams?.width} bigPictureLpHeight=${picture?.layoutParams?.height} " +
                "imageMaxWidth=${(picture as? ImageView)?.maxWidth} imageMaxHeight=${(picture as? ImageView)?.maxHeight} " +
                "scaleType=${(picture as? ImageView)?.scaleType} " +
                "resourceMaxWidth=${dimen("notification_big_picture_max_width")} " +
                "resourceMaxHeight=${dimen("notification_big_picture_max_height")}"
            else -> ""
        }
        trace.record(root, "template-$phase", common + identity + specific)
    }

    private inner class Sample(root: View, owner: Any, row: Any?, private val gen: Long) :
        ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        private val rootRef = WeakReference(root)
        private val ownerRef = WeakReference(owner)
        private val rowRef = WeakReference(row)
        private var observer: ViewTreeObserver? = null
        fun install() {
            val root = rootRef.get() ?: return
            root.addOnAttachStateChangeListener(this)
            if (root.isAttachedToWindow) attach(root)
        }
        private fun attach(root: View) {
            observer = root.viewTreeObserver.also { it.addOnPreDrawListener(this) }
        }
        fun remove() {
            observer?.let { if (it.isAlive) it.removeOnPreDrawListener(this) }
            observer = null
            rootRef.get()?.removeOnAttachStateChangeListener(this)
        }
        override fun onViewAttachedToWindow(view: View) { attach(view) }
        override fun onViewDetachedFromWindow(view: View) {
            remove()
            if (pending[view] === this) pending.remove(view)
        }
        override fun onPreDraw(): Boolean {
            remove()
            val root = rootRef.get() ?: return true
            if (pending[root] !== this) return true
            pending.remove(root)
            if (!closed && !trace.isExhausted() && generations[root] == gen) {
                try { snapshot(root, ownerRef.get(), rowRef.get(), "predraw", gen) }
                catch (error: Exception) { engine.failure("template-diag.sample", error) }
                catch (error: LinkageError) { engine.failure("template-diag.sample-link", error) }
            }
            return true
        }
    }
}
