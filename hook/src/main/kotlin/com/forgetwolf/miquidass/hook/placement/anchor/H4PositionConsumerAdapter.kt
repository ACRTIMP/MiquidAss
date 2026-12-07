package com.forgetwolf.miquidass.hook.placement.anchor

import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.ArgumentScope
import com.forgetwolf.miquidass.hook.placement.port.KeyguardPlacementOwner

/** Keep H4 consumer bodies intact: pair the target with every origin read in that invocation. */
internal class H4PositionConsumerAdapter(
    private val engine: BaseHook,
    private val access: HostAccess,
    private val feedback: H4StateFeedbackAdapter,
    private val select: (Any) -> KeyguardPlacementOwner?,
) {
    private val scope = H4ConsumerScope()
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
            val owner = select(vm) ?: run {
                if (kind == H4PositionPolicy.Consumer.SCREEN) screenReport("outcome=host reason=selection vm=${System.identityHashCode(vm)}")
                return null
            }
            if (owner.refactor !== refactor || access.lazy(access.field(refactor, "nssl")) !== owner.stack) return null
            val injector = access.field(access.call(owner.stack, "getNsslInjector"), "nsslControllerInjector")
            if (access.lazy(access.field(injector, "notifContainerViewModel")) !== vm) return null
            if (animationOwner) {
                val animator = access.lazy(access.field(vm, "notificationScreenOnOffAnimator"))
                if (access.lazy(access.field(animator, "containerViewModel")) !== vm ||
                    access.lazy(access.field(animator, "layout")) !== refactor) return null
            }
            val ambient = access.field(owner.stack, "mAmbientState")
            val dragging = access.field(owner.stack, "mIsBeingDragged") == true
            val flinging = access.field(ambient, "mIsFlinging") == true
            val bottom = access.number(ambient, "mOverScrollBottomAmount")
            val fraction = access.number(ambient, "mFractionToShade")
            val bypass = access.call(access.field(ambient, "mBypassController"), "getBypassEnabled") == true
            val busy = H4PositionPolicy.blocked(kind, dragging, flinging, bottom > 0f, fraction != 0f, bypass)
            if (kind == H4PositionPolicy.Consumer.SCREEN)
                screenReport("outcome=${if (busy) "host" else "eligible"} vm=${System.identityHashCode(vm)} dragging=$dragging flinging=$flinging bottom=$bottom fraction=$fraction bypass=$bypass")
            // VM origin and strategy targets use root coordinates. A stale NSSL padding is not the source.
            val top = access.number(owner.bounds, "top").toInt()
            val own = (access.call(owner.stack, "getOwnScrollY") as Number).toInt()
            val range = (access.call(owner.stack, "getScrollRange") as Number).toInt()
            val ordinary = access.field(ambient, "mStatusBarState") == 1 &&
                access.field(ambient, "mDozing") == false && access.number(ambient, "mDozeAmount") == 0f &&
                access.number(ambient, "mHideAmount") == 0f
            val mode = (access.value(access.field(access.field(vm, "settingsRepository"), "defaultState")) as? Enum<*>)?.name
            val membersStable = if (preserve && ordinary && mode == "LIST")
                (access.call(owner.stack, "getChildrenToRemoveAnimated") as Collection<*>).isEmpty() &&
                    (access.call(refactor, "getChildrenToAddAnimated") as Collection<*>).isEmpty() else false
            val result = H4PositionPolicy.decide(kind, top, own, range, membersStable, busy) ?: return null
            if (!owner.stillSelected() || (access.call(owner.stack, "getOwnScrollY") as Number).toInt() != own) return null
            owner.report("consumer=$kind outcome=paired top=$top own=$own desired=${result.desiredOwn} range=$range")
            return result
        }

        val installed = engine.transaction("placement.h4-consumers") {
            scopedArguments(binder.getDeclaredMethod("invoke", Any::class.java), "position-callback", enter = { chain ->
                scope.enter() // Push before reads; an exception must also mask an outer decision.
                val self = requireNotNull(chain.thisObject)
                val vm = access.field(self, "f\$0")
                val refactor = access.field(self, "f\$1")
                val id = classId.getInt(self)
                val input = requireNotNull(chain.getArg(0))
                var fullAodScreenOn: Boolean? = null
                val originalTarget = if (id == 0) (input as Number).toFloat()
                    else (access.call(input, "getFirst") as Number).toFloat()
                val kind = when (id) {
                    0, 1 -> H4PositionPolicy.Consumer.DIRECT
                    2 -> {
                        val animation = access.call(input, "getSecond")
                        val fullAod = (access.field(animation, "aodType") as Enum<*>).name == "FULL_AOD"
                        val screenOn = access.field(animation, "isScreenOn") == true
                        if (fullAod) fullAodScreenOn = screenOn
                        H4PositionPolicy.screenConsumer(
                            fullAod, screenOn)
                    }
                    else -> null
                }
                val decision = if (kind != null && H4PositionPolicy.validTarget(originalTarget))
                    position(vm, refactor, kind, false, animationOwner = id == 2) else null
                val arguments = decision?.let { arrayOf<Any?>(if (id == 0) it.target else pairWithTarget(input, it.target)) }
                // Last operation: no fallible host reads after a ticket has been created.
                // Track FULL_AOD even if its early geometry is not yet eligible; refresh itself
                // still waits for current selected geometry and never overrides scroll/phase.
                val screen = fullAodScreenOn?.let { feedback.beginScreen(vm, it) }
                // Commit only after feedback owner reads also succeeded. Otherwise an enter
                // failure could leave a paired origin active while arguments stayed native.
                if (decision != null) scope.select(H4ConsumerScope.Frame(vm, refactor, decision, false))
                ArgumentScope(arguments, screen)
            }, leave = { _, screen, completed ->
                scope.exit()
                feedback.screenCompleted(screen, completed)
            })

            scopedArguments(content.getDeclaredMethod("invoke", Any::class.java), "content-callback", enter = { chain ->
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
            }, leave = { _, _, _ -> scope.exit() })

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
                if (scope.active) scope.current(vm)?.position?.origin?.toFloat() ?: original
                // State/prediction readers use the same root source, without a downstream publication gate.
                else select(vm)?.let { access.number(it.bounds, "top") } ?: original
            }
        } ?: return null
        return AutoCloseable { try { installed.close() } finally { scope.clear() } }
    }
}
