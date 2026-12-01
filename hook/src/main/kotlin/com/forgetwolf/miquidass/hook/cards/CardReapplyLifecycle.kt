package com.forgetwolf.miquidass.hook.cards

import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.diagnostics.AdaptationDiagnostics
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Observe SystemUI's own apply/listener/cancel lifecycle. Never invoke, wrap or retry it. */
internal class CardReapplyLifecycle(
    private val access: HostAccess,
    private val diagnostics: AdaptationDiagnostics,
    private val builder: H3BuilderAdapter,
    private val restore: (View) -> Unit,
    private val apply: (Any, String) -> Unit,
) {
    private val ready = WeakHashMap<Any, WeakReference<View>>()
    private val registry = CardReapplyRegistry()
    private val contexts = ThreadLocal<MutableList<CardReapplyRegistry.Pass?>>()
    private val binderFrames = ThreadLocal<MutableList<CardReapplyRegistry.Pass?>>()
    private val listenerFrames = ThreadLocal<MutableList<CardReapplyRegistry.Pass?>>()

    fun ready(wrapper: Any, root: View) { ready[wrapper] = WeakReference(root) }
    fun pending(root: View) = registry.pending(root)
    fun generation(root: View) = registry.generation(root)
    private fun push(store: ThreadLocal<MutableList<CardReapplyRegistry.Pass?>>, pass: CardReapplyRegistry.Pass?) {
        (store.get() ?: mutableListOf<CardReapplyRegistry.Pass?>().also(store::set)).add(pass)
    }
    private fun pop(store: ThreadLocal<MutableList<CardReapplyRegistry.Pass?>>): CardReapplyRegistry.Pass? {
        val stack = store.get() ?: return null
        val pass = if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else null
        if (stack.isEmpty()) store.remove()
        return pass
    }
    private fun trace(pass: CardReapplyRegistry.Pass, phase: String, accepted: Boolean? = null) {
        val root = pass.root.get() as? View ?: return
        diagnostics.record(root, "rebind", "phase=$phase gen=${pass.generation} " +
            "inflationId=${pass.inflationId} wrapperId=${pass.wrapper.get()?.let(System::identityHashCode)} accepted=$accepted")
    }

    fun install(into: BaseHook.Installation, loader: ClassLoader) = with(into) {
        val prefix = "com.android.systemui.statusbar.notification.row."
        val wrapper = loader.loadClass(prefix + "wrapper.NotificationViewWrapper")
        val tracker = loader.loadClass(prefix + "NotificationRowContentBinderImpl\$InflationTaskTracker")
        val companion = loader.loadClass(prefix + "NotificationRowContentBinderImpl\$Companion")
        // Exact inspected SDK37 signature: two ints are reInflateFlags and inflationId.
        val binder = companion.declaredMethods.single { it.name == "applyRemoteView" }
        val types = binder.parameterTypes
        require(types.size == 18 && types[13] == View::class.java && types[14] == wrapper && types[15] == tracker)
        val callbackType = loader.loadClass(prefix + "NotificationRowContentBinderImpl\$ApplyCallback")
        require(types[16] == callbackType)
        val getRemote = callbackType.getDeclaredMethod("getRemoteView").apply { isAccessible = true }

        observe(binder, "host-reapply") { chain, phase ->
            if (phase == "before") {
                var pass: CardReapplyRegistry.Pass? = null
                try {
                    val root = chain.getArg(13) as? View
                    val owner = chain.getArg(14)
                    if (chain.getArg(9) == false && root != null) builder.associate(root, getRemote.invoke(chain.getArg(16)))
                    if (chain.getArg(9) == false && root != null && owner != null && ready[owner]?.get() === root) {
                        pass = registry.begin(root, owner, requireNotNull(chain.getArg(15)), chain.getArg(5) as Int)
                        // Registration precedes restore so a host exception can still clean it.
                        restore(root)
                        trace(pass, "begin")
                    }
                } finally {
                    push(binderFrames, pass)
                    push(contexts, pass)
                }
            } else {
                val pass = pop(binderFrames)
                pop(contexts)
                // A successful asynchronous *dispatch* is not completion. Completion and
                // cancellation are observed below; no timeout or polling owns this state.
                if (pass != null && (phase == "throw" || chain.getArg(1) == true) && registry.current(pass)) {
                    trace(pass, if (phase == "throw") "host-throw" else "sync-return-without-reinflate", registry.finish(pass))
                }
            }
        }

        after(wrapper.getDeclaredMethod("onReinflated"), "host-reinflated") { chain, result ->
            val owner = requireNotNull(chain.thisObject)
            val root = ready[owner]?.get()
            if (root != null) {
                // Match the captured host operation, not the latest generation read at callback time.
                val pass = contexts.get()?.lastOrNull { it?.wrapper?.get() === owner }
                if (pass != null && pass.root.get() === root) {
                    val accepted = registry.finish(pass)
                    trace(pass, "reapply-done", accepted)
                    if (accepted) apply(owner, "reapply-done")
                } else diagnostics.record(root, "rebind-unmatched", "phase=reinflated no-host-operation=true")
            }
            // Construction calls onReinflated before wrap.after; those instances are not ready.
            result
        }

        val listener = loader.loadClass(prefix + "NotificationRowContentBinderImpl\$Companion\$applyRemoteView\$listener\$1")
        listOf("\$runningInflations", "\$inflationId", "\$newContentView", "\$isNewView",
            "\$existingWrapper", "\$existingView").forEach { listener.getDeclaredField(it) }
        listOf(listener.getDeclaredMethod("onViewApplied", View::class.java),
            listener.getDeclaredMethod("onError", Exception::class.java)).forEach { method ->
            observe(method, "host-${method.name}") { chain, phase ->
                if (phase == "before") {
                    var pass: CardReapplyRegistry.Pass? = null
                    try {
                        val owner = requireNotNull(chain.thisObject)
                        val candidate = registry.find(access.field(owner, "\$runningInflations"),
                            (access.field(owner, "\$inflationId") as Number).toInt())
                        pass = candidate?.takeIf {
                            it.wrapper.get() === access.nullableField(owner, "\$existingWrapper") &&
                                it.root.get() === access.nullableField(owner, "\$existingView")
                        }
                        if (method.name == "onViewApplied" &&
                            (access.field(owner, "\$isNewView") == true || (pass != null && registry.current(pass)))) {
                            (chain.getArg(0) as? View)?.let { builder.associate(it, access.field(owner, "\$newContentView")) }
                        }
                    } finally {
                        push(listenerFrames, pass)
                        push(contexts, pass)
                    }
                } else {
                    val pass = pop(listenerFrames)
                    pop(contexts)
                    // onError may synchronously recover and call onViewApplied itself.
                    // If completion already consumed the pass, do not clear a newer pass.
                    if (pass != null && registry.current(pass)) {
                        trace(pass, "${method.name}-ended-without-reinflate", registry.finish(pass))
                    }
                }
            }
        }
        observe(tracker.getDeclaredMethod("cancelAll"), "host-cancel") { chain, phase ->
            if (phase == "before") registry.cancel(requireNotNull(chain.thisObject)).forEach {
                trace(it, "host-cancelled")
            }
        }
    }

    fun clear() {
        ready.clear(); registry.clear(); contexts.remove(); binderFrames.remove(); listenerFrames.remove()
    }
}
