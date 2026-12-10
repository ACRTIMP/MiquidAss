package com.forgetwolf.miquidass.hook.cards

import android.app.Notification
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import com.forgetwolf.miquidass.core.legacy.H3BuilderRules
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.util.WeakHashMap

/** Keep only boolean/numeric Builder inputs; never retain or log notification text. */
internal class H3BuilderAdapter(private val access: HostAccess) {
    data class Plan(val lines: H3BuilderRules.Lines, val source: String)
    private val remoteInputs = WeakHashMap<Any, H3BuilderRules.Input>()
    private val rootInputs = WeakHashMap<View, H3BuilderRules.Input>()

    @Synchronized fun associate(root: View, remoteViews: Any?) {
        val input = remoteViews?.let(remoteInputs::get)
        if (input == null) rootInputs.remove(root) else rootInputs[root] = input
    }

    @Synchronized fun plan(root: View): Plan {
        val body = root.androidView("text") as? TextView
        // Length only, no copy or logging. Preserve H4's resolved summary/extra content.
        val boundText = body?.visibility == View.VISIBLE && !body.text.isNullOrEmpty()
        val subtext = root.androidView("alt_subtext") as? TextView
        val hostExtra = subtext?.visibility == View.VISIBLE && !subtext.text.isNullOrEmpty()
        val captured = rootInputs[root]
        if (captured != null) {
            val lines = H3BuilderRules.lines(captured)
            val extra = (boundText || hostExtra) && !lines.hasSecondLine
            return Plan(if (extra) lines.copy(showText = true) else lines,
                if (extra) "host-builder-inputs+host-extra" else "host-builder-inputs")
        }
        // App-supplied/cloned RemoteViews may not carry a SystemUI Builder observation.
        // Use the host's resolved progress/text state, not visibility alone or raw extras.
        val progress = root.androidView("progress") as? ProgressBar
        val progressVisible = progress?.visibility == View.VISIBLE
        val input = H3BuilderRules.Input(!progressVisible, progress?.max ?: 0,
            progress?.isIndeterminate == true, boundText, boundText)
        val lines = H3BuilderRules.lines(input)
        return Plan(if (hostExtra) lines.copy(showText = true) else lines, "bound-content-fallback")
    }

    @Synchronized fun clear() { remoteInputs.clear(); rootInputs.clear() }

    fun install(into: BaseHook.Installation, loader: ClassLoader) = with(into) {
        val builder = loader.loadClass("android.app.Notification\$Builder")
        val params = loader.loadClass("android.app.Notification\$StandardTemplateParams")
        val result = loader.loadClass("android.app.Notification\$TemplateBindResult")
        val template = builder.getDeclaredMethod("applyStandardTemplate", Int::class.javaPrimitiveType, params, result)
        val rv = loader.loadClass("android.widget.RemoteViews")
        val applies = rv.declaredMethods.filter { it.name == "apply" && it.returnType == View::class.java }
        require(applies.isNotEmpty()) { "Missing RemoteViews.apply entry" }
        // Resolve the complete optional bridge before installing its first interceptor.
        builder.getDeclaredField("mN")
        listOf("mHideProgress", "mText", "mAllowTextWithProgress").forEach { params.getDeclaredField(it) }
        after(template, "builder-lines") { chain, remote ->
            if (remote != null) {
                val p = requireNotNull(chain.getArg(1))
                val n = access.field(requireNotNull(chain.thisObject), "mN") as Notification
                val input = H3BuilderRules.Input(access.field(p, "mHideProgress") as Boolean,
                    n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0),
                    n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false),
                    !(access.nullableField(p, "mText") as? CharSequence).isNullOrEmpty(),
                    access.field(p, "mAllowTextWithProgress") as Boolean)
                synchronized(this@H3BuilderAdapter) { remoteInputs[remote] = input }
            }
            remote
        }
        // Initial synchronous inflate: link the actual returned root to the observed RV.
        applies.forEachIndexed { index, method ->
            after(method, "builder-root-$index") { chain, view ->
                if (view is View) associate(view, chain.thisObject)
                view
            }
        }
    }
}
