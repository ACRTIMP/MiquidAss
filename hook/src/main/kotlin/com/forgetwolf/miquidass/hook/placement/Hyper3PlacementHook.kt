package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.compat.HostFlows
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.Replacement
import com.forgetwolf.miquidass.hook.placement.port.Hyper3BoundsBinding
import com.forgetwolf.miquidass.hook.placement.port.Hyper3CapacityAdapter
import com.forgetwolf.miquidass.hook.placement.port.Hyper3Visibility
import com.forgetwolf.miquidass.hook.placement.port.Hyper3StateSource
import com.forgetwolf.miquidass.hook.placement.port.Hyper3ScrollRebind
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View

/** HyperOS 3 retained implementation + HyperOS 4 call-site adapters. See docs/hyper3-port.md. */
class Hyper3PlacementHook(private val engine: BaseHook) {
    private val access = HostAccess()
    @Volatile private var binding: Hyper3BoundsBinding? = null
    @Volatile private var scrollRebind: Hyper3ScrollRebind? = null

    fun install(loader: ClassLoader): AutoCloseable? {
        val factory = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerBoundsViewModel\$\$ExternalSyntheticLambda0")
        val vm = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
        val strategy = loader.loadClass("com.miui.systemui.notification.view.strategy.KeyguardNotificationListStateStrategy")
        val stackStrategy = loader.loadClass("com.miui.systemui.notification.view.strategy.KeyguardNotificationStackStateStrategy")
        val info = loader.loadClass("com.miui.systemui.notification.view.KeyguardNotifStackStatusInfo")
        val resolvedCount = loader.loadClass("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder\$bind\$2\$2\$resolvedMaxNotifications\$1")
        val production = factory.getDeclaredMethod("invoke")
        val position = vm.getDeclaredMethod("positionWithoutMinScrollRange", Float::class.javaPrimitiveType)
        val initial = strategy.getDeclaredMethod("calculateTargetYPosition", info)
        val change = strategy.getDeclaredMethod("calculateTargetYPosition", info, info)
        val stackInitial = stackStrategy.getDeclaredMethod("calculateTargetYPosition", info)
        val stackChange = stackStrategy.getDeclaredMethod("calculateTargetYPosition", info, info)
        val count = resolvedCount.getDeclaredMethod("invoke", Any::class.java, Any::class.java,
            Any::class.java, Any::class.java)
        listOf("f\$0", "f\$1", "f\$2").forEach { factory.getDeclaredField(it) }
        info.getDeclaredField("isNotifEmpty")
        val flows = HostFlows(loader)
        val main = Handler(Looper.getMainLooper())
        val sample = vm.getDeclaredMethod("getOnUpdateChildSampleStackInfo")
        val screenBinder = loader.loadClass("com.miui.systemui.notification.view.viewbinder.NotificationContainerViewBinder\$\$ExternalSyntheticLambda9")
        val screen = screenBinder.getDeclaredMethod("invoke", Any::class.java)
        screenBinder.getDeclaredField("\$r8\$classId")
        val events = loader.loadClass("com.miui.coroutines.syncflow.SynchronousSharedFlowImpl")
        val emit = events.getDeclaredMethod("tryEmit", Any::class.java).apply { isAccessible = true }
        events.getDeclaredMethod("getSubscriptionCount")
        vm.getDeclaredField("switchDefault")
        vm.getDeclaredField("_isBeingDraggedOrAnimating")
        val unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null)
        val stateMap = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel\$currentsStackState_delegate\$lambda\$38\$\$inlined\$map\$1")
        val collectorType = loader.loadClass("kotlinx.coroutines.flow.FlowCollector")
        val collectState = stateMap.getDeclaredMethod("collect", collectorType, loader.loadClass("kotlin.coroutines.Continuation"))
        stateMap.getDeclaredField("\$r8\$classId")
        val stateType = loader.loadClass("com.miui.systemui.notification.data.KeyguardNotificationState")
        val stateSource = Hyper3StateSource(collectorType, stateType.getField("LIST").get(null),
            stateType.getField("NUMBER").get(null), { activeBounds() != null },
            { engine.log("hyper3.state: NUMBER -> LIST before native publication") },
            { engine.failure("hyper3.state-source", it) })
        val capacity = Hyper3CapacityAdapter(loader, access, engine::log).also { it.preflight() }
        val capacityFactory = loader.loadClass("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder\$\$ExternalSyntheticLambda0")
        val calculateCapacity = capacityFactory.getDeclaredMethod("invoke", Any::class.java, Any::class.java)
        capacityFactory.getDeclaredField("f\$0")
        val floatType = Float::class.javaPrimitiveType!!
        val boolType = Boolean::class.javaPrimitiveType!!
        val viewType = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableView")
        val gap = loader.loadClass("com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm")
            .getDeclaredMethod("getGapHeightForChild", viewType, viewType)
        val stacking = loader.loadClass("com.miui.systemui.notification.domain.interactor.NotificationStackingInteractor")
        val viewBase = loader.loadClass("com.miui.systemui.notification.row.ExpandableViewBase")
        val empty = loader.loadClass("com.miui.systemui.notification.view.NotificationRowStackingInfo").getField("EMPTY").get(null)
        val rowCalculations = listOf(
            stacking.getDeclaredMethod("calculateStackingInfo", viewBase, floatType, floatType, boolType, floatType),
            stacking.getDeclaredMethod("updateChildStackingInfo", viewBase, floatType, floatType),
            stacking.getDeclaredMethod("updateParentStackingInfo", viewBase, floatType, floatType),
            stacking.getDeclaredMethod("handleHeader", floatType, floatType, floatType, floatType))
        val predictedTop = stacking.getDeclaredMethod("calculateKeyguardNotifTop", floatType, floatType, floatType)
        val normalAlpha = loader.loadClass("com.miui.systemui.notification.view.animator.NormalNotificationsVisibleAnimatorImpl")
            .getDeclaredMethod("updateAlpha", floatType, boolType)
        val numberAlpha = loader.loadClass("com.miui.systemui.notification.view.NotificationNumStateView")
            .getDeclaredMethod("setNumStateAlpha", floatType)
        normalAlpha.isAccessible = true
        numberAlpha.isAccessible = true
        val visibility = Hyper3Visibility(
            { owner, alpha, animate -> normalAlpha.invoke(owner, alpha, animate); Unit },
            { owner, alpha -> numberAlpha.invoke(owner, alpha); Unit })
        fun oldRowsActive() = capacity.ready && activeBounds() != null

        return engine.transaction("placement.hyper3") {
            after(sample, "rebind-layout-event") { _, original ->
                scrollRebind?.hostEvent()
                original
            }
            after(screen, "rebind-screen-event") { chain, original ->
                if ((access.field(requireNotNull(chain.thisObject), "\$r8\$classId") as Number).toInt() == 2)
                    scrollRebind?.hostEvent()
                original
            }
            arguments(collectState, "list-state-source") { chain ->
                // classId=0 is the current-state producer. Other merged R8 branches
                // publish heights/booleans and must remain untouched.
                if ((access.field(requireNotNull(chain.thisObject), "\$r8\$classId") as Number).toInt() != 0) null
                else arrayOf(stateSource.collector(chain.getArg(0)), chain.getArg(1))
            }
            replace(calculateCapacity, "capacity") { chain ->
                if (activeBounds() == null) null else {
                    val countValue = try {
                        val value = capacity.calculate(access.field(requireNotNull(chain.thisObject), "f\$0"), chain.getArg(1) as Boolean)
                        visibility.enable()
                        value
                    } catch (error: Exception) { capacity.invalidate(); visibility.disable(); throw error }
                    catch (error: LinkageError) { capacity.invalidate(); visibility.disable(); throw error }
                    Replacement(countValue)
                }
            }
            replace(gap, "section-gap") { chain ->
                if (!oldRowsActive()) null else {
                    val algorithm = requireNotNull(chain.thisObject)
                    val ambient = access.field(access.field(algorithm, "mHostView"), "mAmbientState")
                    Replacement(capacity.sectionGap(algorithm, chain.getArg(0) as View,
                        chain.getArg(1) as? View, access.number(ambient, "mFractionToShade")))
                }
            }
            rowCalculations.forEach { method ->
                replace(method, "linear-${method.name}") { _ -> if (oldRowsActive()) Replacement(empty) else null }
            }
            replace(predictedTop, "linear-top") { chain ->
                if (oldRowsActive()) Replacement(chain.getArg(0)) else null
            }
            arguments(normalAlpha, "ordinary-visible") { chain ->
                visibility.normalArguments(requireNotNull(chain.thisObject), (chain.getArg(0) as Number).toFloat(), chain.getArg(1) as Boolean)
            }
            arguments(numberAlpha, "no-number-overlay") { chain ->
                visibility.numberArguments(requireNotNull(chain.thisObject), (chain.getArg(0) as Number).toFloat())
            }
            after(production, "bounds-source") { chain, original ->
                scrollRebind?.selection(false)
                scrollRebind = null
                binding = null
                val producer = requireNotNull(chain.thisObject)
                val owner = access.field(producer, "f\$2")
                val miui = access.lazy(access.field(producer, "f\$0"))
                val keyguard = access.lazy(access.field(producer, "f\$1"))
                val viewModel = access.lazy(access.field(miui, "notifContainerViewModel"))
                val source = access.value(access.field(keyguard, "notificationContainerBounds\$delegate"))
                val showing = access.call(miui, "isShowingKeyguardNotification")
                val mode = access.field(access.field(viewModel, "settingsRepository"), "defaultState")
                // This restores H3's existing KeyguardInteractor -> shared-bounds connection.
                // No sampling of interactive/AOD state and no new top/bottom arithmetic.
                lateinit var next: Hyper3BoundsBinding
                val rebind = Hyper3ScrollRebind(
                    post = { task -> check(main.post { task() }) { "Main queue unavailable" } },
                    active = { binding === next && next.activeBounds() != null &&
                        access.value(showing) == true && (access.value(mode) as? Enum<*>)?.name == "LIST" },
                    idle = {
                        val refactor = access.lazy(access.field(viewModel, "notifContainerRefactor"))
                        val stack = access.lazy(access.field(refactor, "nssl"))
                        val controller = access.field(access.call(stack, "getNsslInjector"), "nsslControllerInjector")
                        val animator = access.lazy(access.field(controller, "nsslScreenOnOffAnimation"))
                        access.value(access.field(viewModel, "_isBeingDraggedOrAnimating")) == false &&
                            access.call(stack, "getIsBeingDragged") == false &&
                            access.field(animator, "isTransYAnimating") == false
                    },
                    recalculate = {
                        val event = access.field(viewModel, "switchDefault")
                        // replay=0: do not lose the request before a binder subscribes.
                        val subscribers = access.value(access.call(event, "getSubscriptionCount")) as Number
                        if (subscribers.toInt() <= 0) false else {
                            val accepted = emit.invoke(event, unit) == true
                            Log.i("MiquidAssDiag", "hyper3.rebind: native switchDefault requested; accepted=$accepted")
                            engine.log("hyper3.rebind: native switchDefault requested; accepted=$accepted")
                            accepted
                        }
                    },
                    onFailure = { engine.failure("hyper3.scroll-rebind", it) },
                )
                next = Hyper3BoundsBinding(flows, access, { id, error ->
                    rebind.selection(false)
                    visibility.disable()
                    engine.failure(id, error)
                }, { enabled ->
                    if (!enabled) visibility.disable()
                    rebind.selection(enabled)
                })
                val result = next.bind(requireNotNull(original), source, showing, mode,
                    access.field(owner, "scope"))
                binding = next
                scrollRebind = rebind
                // Retry if initial selection queued before the binding was published.
                rebind.hostEvent()
                engine.log("hyper3: clock bounds and translated capacity connected; LIST only")
                result
            }
            replace(position, "static-padding") { _ ->
                // H3 NotificationPanelViewController.getKeyguardNotificationStaticPadding():
                // the current bounds' top; there is no subtraction of focus/media height here.
                activeBounds()?.let { Replacement(access.number(it, "top")) }
            }
            replace(initial, "list-entry") { chain -> listTarget(chain.getArg(0)) }
            replace(change, "list-change") { chain -> listTarget(chain.getArg(1)) }
            // H4 can internally choose STACK in full AOD even when configured LIST.
            // Keep that internal state, but use the same old origin. Configured STACK
            // never activates this binding, so its normal behavior is preserved.
            replace(stackInitial, "aod-stack-entry") { chain -> listTarget(chain.getArg(0)) }
            replace(stackChange, "aod-stack-change") { chain -> listTarget(chain.getArg(1)) }
            replace(count, "legacy-count") { chain ->
                // H3 sends getMaxNotifications(calculateMaxNotifications) directly to the view.
                // H4 inserts a resolver that replaces it with its own count on keyguard.
                if (activeBounds() == null) null else Replacement(chain.getArg(0))
            }
            // Clock calculation and the screen-on/off binder execute entirely in the host.
            // They initialize theme geometry/cache and perform animation cleanup, alpha,
            // scroll protection and lifecycle notifications. The position/strategy adapters
            // above supply their existing geometry inputs; do not replace their lifecycle.
        }
    }

    private fun activeBounds(): Any? = binding?.activeBounds()

    private fun listTarget(state: Any): Replacement? {
        if (access.field(state, "isNotifEmpty") as Boolean) return null
        val bounds = activeBounds() ?: return null
        // H4-only strategy entry points adapt to H3's shared static top, rather than running
        // the bottom-anchor strategy and replacing its final result after its calculations.
        return Replacement(access.number(bounds, "top"))
    }
}
