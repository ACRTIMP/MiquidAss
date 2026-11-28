package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.compat.HostFlows
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.Replacement
import com.forgetwolf.miquidass.hook.placement.port.Hyper3BoundsBinding

/** HyperOS 3 retained implementation + HyperOS 4 call-site adapters. See docs/hyper3-port.md. */
class Hyper3PlacementHook(private val engine: BaseHook) {
    private val access = HostAccess()
    @Volatile private var binding: Hyper3BoundsBinding? = null

    fun install(loader: ClassLoader): AutoCloseable? {
        val factory = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerBoundsViewModel\$\$ExternalSyntheticLambda0")
        val vm = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
        val strategy = loader.loadClass("com.miui.systemui.notification.view.strategy.KeyguardNotificationListStateStrategy")
        val stackStrategy = loader.loadClass("com.miui.systemui.notification.view.strategy.KeyguardNotificationStackStateStrategy")
        val info = loader.loadClass("com.miui.systemui.notification.view.KeyguardNotifStackStatusInfo")
        val screenBinder = loader.loadClass("com.miui.systemui.notification.view.viewbinder.NotificationContainerViewBinder\$\$ExternalSyntheticLambda9")
        val resolvedCount = loader.loadClass("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder\$bind\$2\$2\$resolvedMaxNotifications\$1")
        val clock = loader.loadClass("com.android.keyguard.interactor.KeyguardClockNotifInteractor")
        val production = factory.getDeclaredMethod("invoke")
        val position = vm.getDeclaredMethod("positionWithoutMinScrollRange", Float::class.javaPrimitiveType)
        val initial = strategy.getDeclaredMethod("calculateTargetYPosition", info)
        val change = strategy.getDeclaredMethod("calculateTargetYPosition", info, info)
        val stackInitial = stackStrategy.getDeclaredMethod("calculateTargetYPosition", info)
        val stackChange = stackStrategy.getDeclaredMethod("calculateTargetYPosition", info, info)
        val screen = screenBinder.getDeclaredMethod("invoke", Any::class.java)
        val count = resolvedCount.getDeclaredMethod("invoke", Any::class.java, Any::class.java,
            Any::class.java, Any::class.java)
        val squeeze = clock.getDeclaredMethod("calculateClockSqueezeInternal")
        listOf("f\$0", "f\$1", "f\$2").forEach { factory.getDeclaredField(it) }
        screenBinder.getDeclaredField("\$r8\$classId")
        info.getDeclaredField("isNotifEmpty")
        val unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null)
        val flows = HostFlows(loader)

        return engine.transaction("placement.hyper3") {
            after(production, "bounds-source") { chain, original ->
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
                val next = Hyper3BoundsBinding(flows, access, engine::failure)
                val result = next.bind(requireNotNull(original), source, showing, mode,
                    access.field(owner, "scope"))
                binding = next
                engine.log("hyper3: retained clock bounds and sizing pipeline connected; LIST only")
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
            replace(screen, "screen-scroll") { chain ->
                // Only classId=2 collects showDefaultStatusWhenScreenOffOn in this build.
                // H3 has no such bottom-origin scroll animation; its panel/AOD animation stays.
                if (access.field(requireNotNull(chain.thisObject), "\$r8\$classId") != 2 ||
                    activeBounds() == null) null else Replacement(unit)
            }
            replace(squeeze, "clock-extrusion") { _ ->
                // This H4-only notification extrusion calculation has nullable results.
                // Retain the existing clock/theme and keyguard/AOD scaling paths instead.
                if (activeBounds() == null) null else Replacement(null)
            }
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
