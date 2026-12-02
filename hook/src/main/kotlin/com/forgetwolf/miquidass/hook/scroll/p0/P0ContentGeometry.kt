package com.forgetwolf.miquidass.hook.scroll.p0

import android.graphics.Rect
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.forgetwolf.miquidass.hook.diagnostics.P0Diagnostics
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** A single event-driven sample after layout/scroll; never posts, polls or requests a layout. */
internal class P0ContentGeometry(private val host: P0ContentHost, private val a: P0StageOneHook, private val diag: P0Diagnostics) : AutoCloseable {
    private val pending = WeakHashMap<ViewGroup, Sample>()
    private inner class Sample(stack: ViewGroup, token: Any, var update: Long?, var source: String) : ViewTreeObserver.OnPreDrawListener {
        val view = WeakReference(stack)
        val session = WeakReference(token)
        override fun onPreDraw(): Boolean {
            val stack = view.get() ?: return true
            if (stack.viewTreeObserver.isAlive) stack.viewTreeObserver.removeOnPreDrawListener(this)
            pending.remove(stack)
            try {
                val r = a.contentReadiness(stack) ?: return true
                if (r.token !== session.get() || r.readiness == "unready") return true
                val row = host.lastShowable(stack) ?: return true
                val rect = Rect(); val visible = stack.getGlobalVisibleRect(rect)
                diag.record("p0.geometry", P0Diagnostics.Link(r.sessionId, null, null, 1, System.identityHashCode(stack), update = update),
                    "wProbeOnly=true wApplied=false sampleSource=pre_draw trigger=$source sameRound=unknown " +
                        "viewportVisible=$visible viewportGlobalRect=${rect.left},${rect.top},${rect.right},${rect.bottom} " +
                        "${host.rowBounds(row)} ${host.content(stack)}")
            } catch (_: Exception) { } catch (_: LinkageError) { }
            return true
        }
    }
    fun schedule(stack: ViewGroup, update: Long?, source: String) {
        val r = a.contentReadiness(stack) ?: return
        if (r.readiness == "unready") return
        pending[stack]?.let { old ->
            if (old.session.get() === r.token) { old.update = update; old.source = source; return }
            if (stack.viewTreeObserver.isAlive) stack.viewTreeObserver.removeOnPreDrawListener(old)
        }
        if (!stack.viewTreeObserver.isAlive) return
        val sample = Sample(stack, r.token, update, source)
        pending[stack] = sample
        stack.viewTreeObserver.addOnPreDrawListener(sample)
    }
    override fun close() {
        pending.entries.toList().forEach { (stack, sample) ->
            if (stack.viewTreeObserver.isAlive) stack.viewTreeObserver.removeOnPreDrawListener(sample)
        }
        pending.clear()
    }
}
