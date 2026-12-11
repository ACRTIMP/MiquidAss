package com.forgetwolf.miquidass.hook.cards

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.diagnostics.AdaptationDiagnostics
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** One-shot, read-only apply/predraw pairs. No measurement, polling or retained notification content. */
internal class CardGeometryDiagnostics {
    private val trace = AdaptationDiagnostics("MiquidAssCard", "H3GEOM", 64)
    private val access = HostAccess()
    private val pending = WeakHashMap<View, Sample>()
    private var sequence = 0

    fun applied(root: View, row: Any, role: CardRole, generation: Long, source: String, secondLine: Boolean) {
        cancel(root)
        if (sequence >= 32 || trace.isExhausted()) return
        val sample = Sample(root, row,
            "pair=${++sequence} role=$role gen=$generation lineSource=$source secondLine=$secondLine")
        try {
            sample.snapshot("apply")
            pending[root] = sample
            sample.install()
        } catch (_: Exception) { cancel(root) }
        catch (_: LinkageError) { cancel(root) }
    }

    fun cancel(root: View) { pending.remove(root)?.remove() }
    fun clear() { pending.values.toList().forEach { it.remove() }; pending.clear() }

    private inner class Sample(root: View, row: Any, private val identity: String) :
        ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        private val rootRef = WeakReference(root)
        private val rowRef = WeakReference(row)
        private var observer: ViewTreeObserver? = null

        fun snapshot(phase: String) {
            val root = rootRef.get() ?: return
            val row = rowRef.get() ?: return
            val column = root.androidView("notification_headerless_view_column")
            val line = root.androidView("notification_top_line")
            val text = root.androidView("text")
            val parent = text?.parent as? View
            val button = root.androidView("expand_button")
            val touch = button?.parent as? View
            fun margins(view: View?) = view?.layoutParams as? ViewGroup.MarginLayoutParams
            fun id(view: Any?) = view?.let(System::identityHashCode)
            val content = listOf("mPrivateLayout", "mPublicLayout").mapNotNull { access.nullableField(row, it) }
                .singleOrNull { access.nullableField(it, "mContractedChild") === root }
            trace.record(root, "geometry-$phase", "$identity " +
                "attached=${root.isAttachedToWindow} visibility=${root.visibility} shown=${root.isShown} " +
                "rootLp=${root.layoutParams?.height} rootMin=${root.minimumHeight} rootMeasured=${root.measuredHeight} " +
                "columnTop=${margins(column)?.topMargin} columnBottom=${margins(column)?.bottomMargin} " +
                "lineLp=${line?.layoutParams?.height} lineMin=${line?.minimumHeight} lineMeasured=${line?.measuredHeight} " +
                "textId=${id(text)} textTop=${margins(text)?.topMargin} textY=${text?.top} " +
                "textLp=${text?.layoutParams?.height} textMin=${text?.minimumHeight} textMeasured=${text?.measuredHeight} textParentId=${id(parent)} " +
                "textParentClass=${parent?.javaClass?.simpleName} parentBottom=${margins(parent)?.bottomMargin} " +
                "buttonLp=${button?.layoutParams?.height} buttonGravity=${(button?.layoutParams as? FrameLayout.LayoutParams)?.gravity} " +
                "buttonMin=${button?.minimumHeight} buttonPaddingTop=${button?.paddingTop} buttonPaddingBottom=${button?.paddingBottom} " +
                "buttonY=${button?.top} buttonMeasured=${button?.measuredHeight} touchMeasured=${touch?.measuredHeight} " +
                "contentId=${id(content)} small=${content?.let { access.nullableField(it, "mSmallHeight") }} " +
                "minContracted=${content?.let { access.nullableField(it, "mMinContractedHeight") }}")
        }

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
            try { snapshot("predraw") } catch (_: Exception) {} catch (_: LinkageError) {}
            return true
        }
    }
}
