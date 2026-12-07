package com.forgetwolf.miquidass.hook.placement.anchor

import android.util.Log
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.diagnostics.H4ScreenTrace
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.ArgumentScope
import com.forgetwolf.miquidass.hook.placement.port.KeyguardPlacementOwner
import java.util.concurrent.atomic.AtomicInteger

/** Keep H4 consumer bodies intact: pair the target with every origin read in that invocation. */
internal class H4PositionConsumerAdapter(
    private val engine: BaseHook,
    private val access: HostAccess,
    private val feedback: H4StateFeedbackAdapter,
    private val select: (Any, H4PositionPolicy.Consumer, H4ScreenTrace.Call?) -> KeyguardPlacementOwner?,
) {
    private val scope = H4ConsumerScope()
    private val screenTrace = H4ScreenTrace {
        Log.i("MiquidAssScreen", "rev=screen-fix1 pid=${android.os.Process.myPid()} tid=${android.os.Process.myTid()} $it")
    }
    private val paddingReports = AtomicInteger()
    private var screenReports = 0
    @Synchronized private fun screenReport(message: String) {
        if (screenReports >= 32) return
        screenReports++
        engine.log("anchor.h4 screen $message")
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        val vmType = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
        val info = loader.loadClass("com.miui.systemui.notification.view.KeyguardNotifStackStatusInfo")
        val prefix = "com.miui.systemui.notification.view.viewbinder.NotificationContainerViewBinder"
        val binder = loader.loadClass("$prefix\$\$ExternalSyntheticLambda9")
        val content = loader.loadClass("$prefix\$\$ExternalSyntheticLambda16")
        val classId = binder.getDeclaredField("\$r8\$classId").apply { isAccessible = true }
        val pair = loader.loadClass("kotlin.Pair").getDeclaredConstructor(Any::class.java, Any::class.java)
        fun pairWithTarget(original: Any, target: Float): Any =
            pair.newInstance(target, access.call(original, "getSecond"))

        fun position(vm: Any, refactor: Any, kind: H4PositionPolicy.Consumer, preserve: Boolean,
                     animationOwner: Boolean = false): H4PositionPolicy.Position? {
            val trace = screenTrace.current()?.takeIf { it.screen == true }
            trace?.put("positionEntered", true)
            trace?.stage = "selection"
            val owner = select(vm, kind, trace) ?: run {
                trace?.reject("selection")
                if (kind == H4PositionPolicy.Consumer.SCREEN) screenReport("outcome=host reason=selection vm=${System.identityHashCode(vm)}")
                return null
            }
            trace?.stage = "owner.refactor-stack"
            trace?.put("stack", System.identityHashCode(owner.stack))
            trace?.probe { trace.put("paddingBefore", (access.call(owner.stack, "getTopPadding") as Number).toInt()) }
            if (owner.refactor !== refactor || access.lazy(access.field(refactor, "nssl")) !== owner.stack) {
                trace?.reject("owner.refactor-stack"); return null
            }
            trace?.stage = "owner.injector"
            val injector = access.field(access.call(owner.stack, "getNsslInjector"), "nsslControllerInjector")
            if (access.lazy(access.field(injector, "notifContainerViewModel")) !== vm) {
                trace?.reject("owner.injector"); return null
            }
            if (animationOwner) {
                trace?.stage = "owner.animator"
                val animator = access.lazy(access.field(vm, "notificationScreenOnOffAnimator"))
                if (access.lazy(access.field(animator, "containerViewModel")) !== vm ||
                    access.lazy(access.field(animator, "layout")) !== refactor) {
                    trace?.reject("owner.animator"); return null
                }
            }
            trace?.stage = "busy.read"
            val ambient = access.field(owner.stack, "mAmbientState")
            val dragging = access.field(owner.stack, "mIsBeingDragged") == true
            val flinging = access.field(ambient, "mIsFlinging") == true
            val bottom = access.number(ambient, "mOverScrollBottomAmount")
            val fraction = access.number(ambient, "mFractionToShade")
            val bypass = access.call(access.field(ambient, "mBypassController"), "getBypassEnabled") == true
            val busy = H4PositionPolicy.blocked(kind, dragging, flinging, bottom > 0f, fraction != 0f, bypass)
            trace?.put("dragging", dragging); trace?.put("flinging", flinging)
            trace?.put("bottomOS", bottom); trace?.put("fraction", fraction); trace?.put("bypass", bypass)
            if (kind == H4PositionPolicy.Consumer.SCREEN)
                screenReport("outcome=${if (busy) "host" else "eligible"} vm=${System.identityHashCode(vm)} dragging=$dragging flinging=$flinging bottom=$bottom fraction=$fraction bypass=$bypass")
            // VM origin and strategy targets use root coordinates. A stale NSSL padding is not the source.
            trace?.stage = "position.read"
            val top = access.number(owner.bounds, "top").toInt()
            val own = (access.call(owner.stack, "getOwnScrollY") as Number).toInt()
            val range = (access.call(owner.stack, "getScrollRange") as Number).toInt()
            trace?.put("own", own); trace?.put("range", range)
            trace?.stage = "ordinary.read"
            val ordinary = access.field(ambient, "mStatusBarState") == 1 &&
                access.field(ambient, "mDozing") == false && access.number(ambient, "mDozeAmount") == 0f &&
                access.number(ambient, "mHideAmount") == 0f
            val mode = (access.value(access.field(access.field(vm, "settingsRepository"), "defaultState")) as? Enum<*>)?.name
            val membersStable = if (preserve && ordinary && mode == "LIST")
                (access.call(owner.stack, "getChildrenToRemoveAnimated") as Collection<*>).isEmpty() &&
                    (access.call(refactor, "getChildrenToAddAnimated") as Collection<*>).isEmpty() else false
            trace?.stage = "decide"
            val result = H4PositionPolicy.decide(kind, top, own, range, membersStable, busy) ?: run {
                trace?.reject(if (busy) "busy" else if (top < 0 || range < 0) "position-values" else "arithmetic")
                return null
            }
            trace?.stage = "recheck.selection"
            if (!owner.stillSelected()) { trace?.reject("recheck.selection"); return null }
            trace?.stage = "recheck.own"
            if ((access.call(owner.stack, "getOwnScrollY") as Number).toInt() != own) {
                trace?.reject("recheck.own"); return null
            }
            trace?.probe { trace.put("paddingAfter", (access.call(owner.stack, "getTopPadding") as Number).toInt()) }
            trace?.stage = "position.report"
            owner.report("consumer=$kind outcome=paired top=$top own=$own desired=${result.desiredOwn} range=$range")
            trace?.put("preparedOrigin", result.origin); trace?.put("preparedTarget", result.target)
            return result
        }

        val installed = engine.transaction("placement.h4-consumers") {
            scopedArguments(binder.getDeclaredMethod("invoke", Any::class.java), "position-callback", enter = { chain ->
                val diagnostic = screenTrace.enter()
                try {
                    scope.enter() // Push before reads; an exception must also mask an outer decision.
                    diagnostic.stage = "callback.identity"
                    val self = requireNotNull(chain.thisObject)
                    val vm = access.field(self, "f\$0")
                    val refactor = access.field(self, "f\$1")
                    val id = classId.getInt(self)
                    diagnostic.screen = if (id == 2) true else false
                    diagnostic.put("classId", id)
                    diagnostic.put("vm", System.identityHashCode(vm)); diagnostic.put("refactor", System.identityHashCode(refactor))
                    diagnostic.stage = "callback.input"
                    val input = requireNotNull(chain.getArg(0))
                    var fullAodScreenOn: Boolean? = null
                    val originalTarget = if (id == 0) (input as Number).toFloat()
                        else (access.call(input, "getFirst") as Number).toFloat()
                    diagnostic.put("originalTarget", originalTarget)
                    val kind = when (id) {
                        0, 1 -> H4PositionPolicy.Consumer.DIRECT
                        2 -> {
                            val animation = access.call(input, "getSecond")
                            val aodType = (access.field(animation, "aodType") as Enum<*>).name
                            val fullAod = aodType == "FULL_AOD"
                            val screenOn = access.field(animation, "isScreenOn") == true
                            diagnostic.put("aodType", aodType)
                            diagnostic.put("screenOn", screenOn)
                            if (fullAod) fullAodScreenOn = screenOn
                            H4PositionPolicy.screenConsumer(
                                fullAod, screenOn)
                        }
                        else -> null
                    }
                    val decision = if (kind != null && H4PositionPolicy.validTarget(originalTarget))
                        position(vm, refactor, kind, false, animationOwner = id == 2) else null
                    if (kind == null) diagnostic.reject("unadapted-kind")
                    else if (!H4PositionPolicy.validTarget(originalTarget)) diagnostic.reject("invalid-target")
                    if (decision != null) diagnostic.reject("pass")
                    // Rejected selection may not have read these fields. Distinguish supplemental
                    // samples from decision inputs; failures here cannot change the host path.
                    if (id == 2 && decision == null) diagnostic.probe {
                        val stack = access.lazy(access.field(refactor, "nssl"))
                        val ambient = access.field(stack, "mAmbientState")
                        diagnostic.put("probeOwn", (access.call(stack, "getOwnScrollY") as Number).toInt())
                        diagnostic.put("probePadding", (access.call(stack, "getTopPadding") as Number).toInt())
                        diagnostic.put("probeDragging", access.field(stack, "mIsBeingDragged"))
                        diagnostic.put("probeBottomOS", access.number(ambient, "mOverScrollBottomAmount"))
                        diagnostic.put("probeFraction", access.number(ambient, "mFractionToShade"))
                        diagnostic.put("probeBypass", access.call(access.field(ambient, "mBypassController"), "getBypassEnabled"))
                    }
                    diagnostic.stage = "arguments.prepare"
                    val arguments = decision?.let { arrayOf<Any?>(if (id == 0) it.target else pairWithTarget(input, it.target)) }
                    diagnostic.put("argumentsPrepared", arguments != null)
                    // Last operation: no fallible host reads after a ticket has been created.
                    // Track FULL_AOD even if its early geometry is not yet eligible; refresh itself
                    // still waits for current selected geometry and never overrides scroll/phase.
                    diagnostic.stage = "feedback.begin"
                    val screen = fullAodScreenOn?.let { feedback.beginScreen(vm, it) }
                    diagnostic.put("feedback", if (screen != null) "registered" else "none")
                    diagnostic.put("ticket", screen?.id)
                    // Commit only after feedback owner reads also succeeded. Otherwise an enter
                    // failure could leave a paired origin active while arguments stayed native.
                    if (decision != null) scope.select(H4ConsumerScope.Frame(vm, refactor, decision, false))
                    diagnostic.put("argumentsSubmitted", arguments != null)
                    diagnostic.stage = "host"
                    ArgumentScope(arguments, screen)
                } catch (error: Exception) {
                    diagnostic.put("enterError", error.javaClass.simpleName)
                    diagnostic.put("errorAt", diagnostic.stage)
                    diagnostic.put("argumentsSubmitted", false)
                    throw error
                } catch (error: LinkageError) {
                    diagnostic.put("enterError", error.javaClass.simpleName)
                    diagnostic.put("errorAt", diagnostic.stage)
                    diagnostic.put("argumentsSubmitted", false)
                    throw error
                }
            }, leave = { _, screen, completed ->
                try {
                    scope.exit()
                    screenTrace.current()?.stage = "feedback.complete"
                    feedback.screenCompleted(screen, completed)
                    screenTrace.current()?.stage = "complete"
                } catch (error: Exception) {
                    screenTrace.current()?.put("leaveError", error.javaClass.simpleName)
                    throw error
                } catch (error: LinkageError) {
                    screenTrace.current()?.put("leaveError", error.javaClass.simpleName)
                    throw error
                } finally { screenTrace.finish(completed) }
            })

            scopedArguments(content.getDeclaredMethod("invoke", Any::class.java), "content-callback", enter = { chain ->
                // A synchronous content update must not overwrite its parent SCREEN trace.
                screenTrace.enter().screen = false
                scope.enter()
                val self = requireNotNull(chain.thisObject)
                val vm = access.field(self, "f\$0")
                val refactor = access.field(self, "f\$2")
                val fullAod = access.call(vm, "isFullAodEnabled") == true &&
                    access.value(access.call(access.field(vm, "notificationInteractor"), "isInFullAod")) == true
                val input = requireNotNull(chain.getArg(0))
                val originalTarget = (access.call(input, "getFirst") as Number).toFloat()
                val countsStable = if (!fullAod) {
                    val samples = access.call(input, "getSecond")
                    val old = access.call(samples, "getFirst")
                    val fresh = access.call(samples, "getSecond")
                    listOf("normalNotifCount", "focusNotifCount").all { access.field(old, it) == access.field(fresh, it) }
                } else false
                val decision = if (fullAod || H4PositionPolicy.validTarget(originalTarget))
                    position(vm, refactor, H4PositionPolicy.Consumer.CONTENT, preserve = countsStable, animationOwner = fullAod) else null
                val arguments = if (decision != null && !fullAod) arrayOf<Any?>(pairWithTarget(input, decision.target)) else null
                if (decision != null) scope.select(H4ConsumerScope.Frame(vm, refactor, decision, fullAod))
                ArgumentScope(arguments, Unit)
            }, leave = { _, _, completed ->
                try { scope.exit() } finally { screenTrace.finish(completed) }
            })

            after(vmType.getDeclaredMethod("switchStackStatus", info), "internal-content-target") { chain, original ->
                val frame = scope.current(requireNotNull(chain.thisObject))
                if (frame?.internalContentTarget != true) original else {
                    val target = (original as? Number)?.toFloat()
                    if (target == null || !H4PositionPolicy.validTarget(target)) {
                        scope.reject() // No target was adapted, so the following origin must stay native too.
                        original
                    } else frame.position.target
                }
            }
            after(vmType.getDeclaredMethod("positionWithoutMinScrollRange", Float::class.javaPrimitiveType!!), "paired-origin") { chain, original ->
                val vm = requireNotNull(chain.thisObject)
                if (scope.active) {
                    val paired = scope.current(vm)?.position?.origin?.toFloat()
                    screenTrace.current()?.takeIf { it.screen == true }?.let {
                        it.put("actualOrigin", paired ?: original)
                        it.put("originSource", if (paired != null) "paired" else "host")
                    }
                    paired ?: original
                }
                // State/prediction readers use the same root source, without a downstream publication gate.
                else select(vm, H4PositionPolicy.Consumer.DIRECT, null)?.let { access.number(it.bounds, "top") } ?: original
            }
        } ?: return null
        // Optional observation is independently transactional: failure cannot remove placement.
        val paddingObserver = engine.transaction("diagnostics.h4-padding") {
            val nssl = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
            observe(nssl.getDeclaredMethod("updateTopPadding", Float::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!), "publication") { chain, phase ->
                val index = paddingReports.incrementAndGet()
                if (index <= 128) {
                    val stack = requireNotNull(chain.thisObject)
                    Log.i("MiquidAssScreen", "rev=screen-fix1 event=padding phase=$phase " +
                        "pid=${android.os.Process.myPid()} tid=${android.os.Process.myTid()} " +
                        "stack=${System.identityHashCode(stack)} requested=${chain.getArg(0)} " +
                        "actual=${access.call(stack, "getTopPadding")} " +
                        "own=${access.call(stack, "getOwnScrollY")}")
                } else if (index == 129) Log.i("MiquidAssScreen", "rev=screen-fix1 event=padding-truncated limit=128")
            }
        }
        return AutoCloseable {
            try { paddingObserver?.close() } finally { try { installed.close() } finally { scope.clear() } }
        }
    }
}
