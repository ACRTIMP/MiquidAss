package com.forgetwolf.miquidass.hook.placement.port

import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.ArgumentScope

/** Bounds an H4 fling endpoint and its feedback inside the same synchronous binder emit. */
internal class FlingTargetAdapter(private val engine: BaseHook, private val access: HostAccess) {
    private val scope = KeyguardPlacementScope(access)
    private class Frame(val owner: KeyguardPlacementOwner, val params: Any, val scroller: Any,
                        val injector: Any, val startX: Int, val startY: Int, val maxY: Int) {
        val exchange = FlingTargetExchange()
        var range: Int? = null
        var reason = "host_path"
    }
    private data class Call(val frame: Frame, val phase: FlingTargetExchange.Phase)
    private val frames = ThreadLocal<MutableList<Frame?>>()
    @Volatile private var failed = false
    private fun current() = frames.get()?.lastOrNull()
    private fun int(owner: Any, name: String) = (access.field(owner, name) as Number).toInt()

    fun install(loader: ClassLoader, owner: (Any) -> KeyguardPlacementOwner?): AutoCloseable? =
        engine.transaction("placement.fling-target") {
            val binder = loader.loadClass("com.miui.systemui.notification.view.viewbinder.NotificationStackScrollFlingBinder\$listenForFling\$2")
            val refactor = loader.loadClass("com.miui.systemui.notification.view.NotificationContainerRefactorImpl")
            val vm = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
            check(binder.getDeclaredField("\$view").type == refactor)
            check(binder.getDeclaredField("\$viewModel").type == vm)
            val emit = binder.getDeclaredMethod("emit", Any::class.java, loader.loadClass("kotlin.coroutines.Continuation"))
            val scroller = loader.loadClass("com.miui.systemui.notification.widget.OverScroller")
            val params = loader.loadClass("com.miui.systemui.notification.widget.OverScroller\$FlingParams")
            listOf("startX", "startY", "maxY").forEach { check(params.getDeclaredField(it).type == Int::class.javaPrimitiveType) }
            val injector = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayoutControllerInjectorImpl")
            val tracking = loader.loadClass("com.miui.systemui.eventTracking.NotificationStackEventTracking\$FlingTopPositionErrorEvent\$FlingTopPositionErrorEventInfo")
            val integer = Int::class.javaPrimitiveType!!
            val start = scroller.getDeclaredMethod("startFolmeScroll", integer, integer, integer, integer,
                loader.loadClass("miuix.animation.utils.EaseManager\$EaseStyle"))
            val feedback = injector.getDeclaredMethod("onFling", Float::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
            val record = tracking.getDeclaredConstructor(integer, String::class.java, integer)
            check(emit.returnType == Any::class.java && start.returnType == Void.TYPE && feedback.returnType == Void.TYPE)

            observe(emit, "emit-scope") { chain, phase ->
                if (phase == "before") {
                    // Install a sentinel before reflection, including nested/unowned emits.
                    val contexts = frames.get() ?: mutableListOf<Frame?>().also(frames::set)
                    contexts.add(null)
                    if (!failed && contexts.size == 1) {
                        val self = requireNotNull(chain.thisObject)
                        val view = access.field(self, "\$view")
                        val selected = owner(view)
                        val input = requireNotNull(chain.getArg(0))
                        if (selected != null && selected.vm === access.field(self, "\$viewModel") && params.isInstance(input)) {
                            val hostScroller = access.call(view, "getOverScroller")
                            val hostInjector = access.lazy(access.field(view, "nsslControllerInjector"))
                            contexts[contexts.lastIndex] = Frame(selected, input, hostScroller, hostInjector,
                                int(input, "startX"), int(input, "startY"), int(input, "maxY"))
                        }
                    }
                } else {
                    val contexts = frames.get()
                    val frame = contexts?.lastOrNull()
                    // Pop first: reporting must not leave an event context active.
                    if (contexts != null && contexts.isNotEmpty()) contexts.removeAt(contexts.lastIndex)
                    if (contexts.isNullOrEmpty()) frames.remove()
                    if (frame != null) {
                        val x = frame.exchange
                        if (x.committed && x.phase != FlingTargetExchange.Phase.DONE) {
                            failed = true // Unknown/throwing protocol: no half-repair or second host call.
                            engine.failure("placement.fling-target.protocol", IllegalStateException("Incomplete fling target exchange: ${x.phase}"))
                        }
                        frame.owner.report("flingTarget outcome=${if (x.phase == FlingTargetExchange.Phase.DONE) "adapted" else "host_or_incomplete"} " +
                            "reason=${frame.reason} phase=${x.phase} start=${frame.startY} motionMax=${frame.maxY} " +
                            "range=${frame.range ?: "unknown"} original=${if (x.committed) x.original else "unknown"} " +
                            "target=${if (x.committed) x.target else "unknown"} completed=${phase == "after"}")
                    }
                }
            }

            scopedArguments(start, "animation-target", { chain ->
                val frame = current()
                val chosen = if (frame == null || chain.thisObject !== frame.scroller ||
                    frame.exchange.phase != FlingTargetExchange.Phase.NEW) null else prepare(frame,
                    (chain.getArg(0) as Number).toInt(), (chain.getArg(1) as Number).toInt(), (chain.getArg(2) as Number).toInt())
                if (chosen == null || frame == null) ArgumentScope<Call?>(null, null)
                else {
                    val arguments = arrayOf<Any?>(chain.getArg(0), chain.getArg(1), chosen.delta,
                        chain.getArg(3), chain.getArg(4))
                    check(frame.exchange.animation(chosen.original, chosen.target))
                    ArgumentScope<Call?>(arguments, Call(frame, FlingTargetExchange.Phase.ANIMATION))
                }
            }, { _, call, completed -> call?.frame?.exchange?.finish(call.phase, completed) })

            scopedArguments(feedback, "target-feedback", { chain ->
                val frame = current()
                val arguments = frame?.let { arrayOf<Any?>(it.exchange.target.toFloat(), chain.getArg(1)) }
                if (frame == null || chain.thisObject !== frame.injector ||
                    !frame.exchange.feedback((chain.getArg(0) as Number).toFloat(), chain.getArg(1) as Boolean))
                    ArgumentScope<Call?>(null, null)
                else ArgumentScope<Call?>(arguments, Call(frame, FlingTargetExchange.Phase.FEEDBACK))
            }, { _, call, completed -> call?.frame?.exchange?.finish(call.phase, completed) })

            scopedArguments(record, "target-tracking", { chain ->
                val frame = current()
                val arguments = frame?.let { arrayOf<Any?>(chain.getArg(0), chain.getArg(1), it.exchange.target) }
                if (frame == null || (chain.getArg(0) as Number).toInt() != frame.startX ||
                    !frame.exchange.tracking((chain.getArg(2) as Number).toInt(), chain.getArg(1) as String))
                    ArgumentScope<Call?>(null, null)
                else ArgumentScope<Call?>(arguments, Call(frame, FlingTargetExchange.Phase.TRACKING))
            }, { _, call, completed -> call?.frame?.exchange?.finish(call.phase, completed) })
        }?.let { installed -> AutoCloseable { installed.close(); frames.remove() } }

    private data class Chosen(val original: Int, val target: Int, val delta: Int)
    private fun prepare(frame: Frame, startX: Int, startY: Int, delta: Int): Chosen? {
        fun skip(reason: String): Chosen? { frame.reason = reason; return null }
        if (startX != frame.startX || startY != frame.startY) return skip("other-animation")
        scope.rejection(frame.owner, fling = true)?.let { return skip(it) }
        if (!frame.owner.stillSelected()) return skip("owner-changed")
        if (access.call(frame.owner.stack, "getOverScroller") !== frame.scroller ||
            access.field(access.call(frame.owner.stack, "getNsslInjector"), "nsslControllerInjector") !== frame.injector)
            return skip("host-changed")
        if (int(frame.params, "startX") != startX || int(frame.params, "startY") != startY ||
            int(frame.params, "maxY") != frame.maxY) return skip("params-changed")
        val top = (access.call(frame.owner.stack, "getTopPadding") as Number).toInt()
        if (top != access.number(frame.owner.bounds, "top").toInt()) return skip("bounds-not-published")
        val own = (access.call(frame.owner.stack, "getOwnScrollY") as Number).toInt()
        if (own != startY) return skip("start-changed")
        val range = (access.call(frame.owner.stack, "getScrollRange") as Number).toInt()
        frame.range = range
        val original = startY.toLong() + delta.toLong()
        if (original !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) return skip("original-overflow")
        val decision = FlingTargetPolicy.decide(original.toInt(), startY, frame.maxY, range)
        val target = decision.target ?: return skip(decision.reason)
        if (!frame.owner.stillSelected() || (access.call(frame.owner.stack, "getOwnScrollY") as Number).toInt() != own ||
            (access.call(frame.owner.stack, "getTopPadding") as Number).toInt() != top ||
            (access.call(frame.owner.stack, "getScrollRange") as Number).toInt() != range) return skip("geometry-changed")
        frame.reason = decision.reason
        return Chosen(original.toInt(), target, requireNotNull(decision.delta))
    }
}
