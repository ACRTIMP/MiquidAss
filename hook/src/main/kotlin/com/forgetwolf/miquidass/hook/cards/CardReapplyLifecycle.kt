package com.forgetwolf.miquidass.hook.cards

import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Observe SystemUI's own apply/listener/cancel lifecycle. Never invoke, wrap or retry it. */
internal class CardReapplyLifecycle(
    private val access: HostAccess,
    private val diagnostics: CardDiagnostics,
    private val builder: H3BuilderAdapter,
    private val restore: (View) -> Unit,
    private val apply: (Any, String) -> Unit,
) {
    private val ready = WeakHashMap<Any, WeakReference<View>>()
    private val registry = CardReapplyRegistry()
    private val contexts = ThreadLocal<MutableList<CardReapplyRegistry.Pass?>>()
    private val binderFrames = ThreadLocal<MutableList<CardReapplyRegistry.Pass?>>()
    private val listenerFrames = ThreadLocal<MutableList<CardReapplyRegistry.Pass?>>()
    private val cancelFrames = ThreadLocal<MutableList<List<CardReapplyRegistry.Pass>>>()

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
            "inflationId=${pass.inflationId} wrapperId=${pass.wrapper.get()?.let(System::identityHashCode)} " +
            "withdrawn=${pass.withdrawn} accepted=$accepted")
    }

    private fun withdraw(pass: CardReapplyRegistry.Pass, source: String) {
        if (!registry.beginWrite(pass)) return
        val root = pass.root.get() as? View ?: return
        trace(pass, "withdraw-$source-begin")
        restore(root)
        trace(pass, "withdraw-$source-done")
    }

    private fun recover(pass: CardReapplyRegistry.Pass, source: String) {
        if (!registry.canRecover(pass)) return
        val owner = pass.wrapper.get() ?: return
        val root = pass.root.get() as? View ?: return
        if (ready[owner]?.get() !== root) return
        apply(owner, source)
        trace(pass, source)
    }

    private fun terminate(pass: CardReapplyRegistry.Pass, source: String) {
        val accepted = registry.finish(pass)
        trace(pass, source, accepted)
        if (accepted) recover(pass, "$source-recover")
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
        require(types[1] == Boolean::class.javaPrimitiveType && types[9] == Boolean::class.javaPrimitiveType)
        val callbackType = loader.loadClass(prefix + "NotificationRowContentBinderImpl\$ApplyCallback")
        require(types[16] == callbackType)
        val getRemote = callbackType.getDeclaredMethod("getRemoteView").apply { isAccessible = true }
        val listener = loader.loadClass(prefix + "NotificationRowContentBinderImpl\$Companion\$applyRemoteView\$listener\$1")
        listOf("\$runningInflations", "\$inflationId", "\$newContentView", "\$isNewView",
            "\$existingWrapper", "\$existingView").forEach { listener.getDeclaredField(it) }
        val inflated = listener.getDeclaredMethod("onViewInflated", View::class.java)
        val applied = listener.getDeclaredMethod("onViewApplied", View::class.java)
        val error = listener.getDeclaredMethod("onError", Exception::class.java)
        val listenerConstructor = listener.getDeclaredConstructor()
        fun listenerPass(owner: Any): CardReapplyRegistry.Pass? {
            if (access.field(owner, "\$isNewView") != false) return null
            return registry.findListener(owner, access.field(owner, "\$runningInflations"),
                (access.field(owner, "\$inflationId") as Number).toInt())?.takeIf {
                registry.current(it) && it.wrapper.get() === access.nullableField(owner, "\$existingWrapper") &&
                    it.root.get() === access.nullableField(owner, "\$existingView")
            }
        }

        // The inspected binder creates this listener inline, before assigning its fields.
        // Bind its identity to the captured dispatch, not a future lookup of the latest slot.
        after(listenerConstructor, "host-listener-identity") { chain, result ->
            binderFrames.get()?.lastOrNull()?.let { pass ->
                registry.bindListener(requireNotNull(chain.thisObject), pass)
            }
            result
        }

        observe(binder, "host-reapply") { chain, phase ->
            if (phase == "before") {
                var pass: CardReapplyRegistry.Pass? = null
                try {
                    val root = chain.getArg(13) as? View
                    val owner = chain.getArg(14)
                    if (chain.getArg(9) == false && root != null) builder.associate(root, getRemote.invoke(chain.getArg(16)))
                    if (chain.getArg(9) == false && root != null && owner != null && ready[owner]?.get() === root) {
                        pass = registry.begin(root, owner, requireNotNull(chain.getArg(15)), chain.getArg(5) as Int)
                        trace(pass, "begin")
                        // Async dispatch must leave the displayed layout intact while the
                        // background task prepares actions. Sync reapply writes immediately.
                        if (chain.getArg(1) == true) withdraw(pass, "sync")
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
                    terminate(pass, if (phase == "throw") "host-throw" else "sync-return-without-reinflate")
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

        // Verified framework order on the main thread: onViewInflated -> actions.apply ->
        // onViewApplied. The latter is too late to withdraw: host values already changed.
        after(inflated, "host-write-boundary") { chain, result ->
            val pass = listenerPass(requireNotNull(chain.thisObject))
            if (pass != null && pass.root.get() === chain.getArg(0)) withdraw(pass, "async")
            result
        }
        listOf(applied, error).forEach { method ->
            observe(method, "host-${method.name}") { chain, phase ->
                if (phase == "before") {
                    var pass: CardReapplyRegistry.Pass? = null
                    try {
                        val owner = requireNotNull(chain.thisObject)
                        pass = listenerPass(owner)
                        // Failed preparation skips onViewInflated. The host retries
                        // synchronously inside onError; withdraw once before that retry.
                        if (method == error && pass != null) withdraw(pass, "error-retry")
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
                        terminate(pass, "${method.name}-ended-without-reinflate")
                    }
                }
            }
        }
        observe(tracker.getDeclaredMethod("cancelAll"), "host-cancel") { chain, phase ->
            if (phase == "before") {
                val passes = registry.cancel(requireNotNull(chain.thisObject))
                (cancelFrames.get() ?: mutableListOf<List<CardReapplyRegistry.Pass>>().also(cancelFrames::set)).add(passes)
                passes.forEach { trace(it, "host-cancelled") }
            } else {
                val stack = cancelFrames.get()
                val passes = if (!stack.isNullOrEmpty()) stack.removeAt(stack.lastIndex) else emptyList()
                if (stack.isNullOrEmpty()) cancelFrames.remove()
                // Nothing was withdrawn for a cancelled preparation. If actions had
                // started, recover only the still-current instance after host cancellation.
                passes.forEach { recover(it, "host-cancelled-recover") }
            }
        }
    }

    fun clear() {
        ready.clear(); registry.clear(); contexts.remove(); binderFrames.remove(); listenerFrames.remove(); cancelFrames.remove()
    }
}
