package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.core.PlacementEnvironment
import com.forgetwolf.miquidass.core.PlacementPolicy
import com.forgetwolf.miquidass.core.SettingsSnapshot
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.compat.HostFlows
import com.forgetwolf.miquidass.hook.engine.BaseHook

/** LIST adapter. Scene transitions are observable inputs, not sampled PowerManager state. */
class TopDownPlacementHook(private val engine: BaseHook, private val settings: SettingsSnapshot) {
    private val access = HostAccess()
    private data class Scene(val awake: Boolean, val aod: Boolean, val keyguard: Boolean)
    private data class Runtime(val miui: Any, val clockBounds: Any, val wake: Any,
        val aod: Any, val showing: Any, val configuredState: Any)
    @Volatile private var runtime: Runtime? = null
    @Volatile private var reactiveReady = false
    @Volatile private var reactiveFailed = false
    private val reported = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun install(loader: ClassLoader): AutoCloseable? {
        val factory = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerBoundsViewModel\$\$ExternalSyntheticLambda0")
        val vmClass = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
        val strategy = loader.loadClass("com.miui.systemui.notification.view.strategy.KeyguardNotificationListStateStrategy")
        val info = loader.loadClass("com.miui.systemui.notification.view.KeyguardNotifStackStatusInfo")
        val production = factory.getDeclaredMethod("invoke")
        val position = vmClass.getDeclaredMethod("positionWithoutMinScrollRange", Float::class.javaPrimitiveType)
        val initial = strategy.getDeclaredMethod("calculateTargetYPosition", info)
        val change = strategy.getDeclaredMethod("calculateTargetYPosition", info, info)
        listOf("f\$0", "f\$1", "f\$2").forEach { factory.getDeclaredField(it) }
        listOf("isNotifEmpty", "scrimTopPadding").forEach { info.getDeclaredField(it) }
        val bounds = loader.loadClass("com.android.systemui.common.shared.model.NotificationContainerBounds")
        val constructor = bounds.getDeclaredConstructor(Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
        val flows = HostFlows(loader)

        return engine.transaction("placement.list") {
            after(production, "reactive-bounds") { chain, original ->
                reactiveReady = false
                val producer = requireNotNull(chain.thisObject)
                val owner = access.field(producer, "f\$2")
                val miui = access.lazy(access.field(producer, "f\$0"))
                val keyguard = access.lazy(access.field(producer, "f\$1"))
                val vm = access.lazy(access.field(miui, "notifContainerViewModel"))
                val rt = Runtime(miui,
                    access.value(access.field(keyguard, "notificationContainerBounds\$delegate")),
                    access.field(access.field(vm, "wakeLifecycleObserver"), "isWakeUp"),
                    access.call(access.field(vm, "notificationInteractor"), "isInFullAod"),
                    access.call(miui, "isShowingKeyguardNotification"),
                    access.field(access.field(vm, "settingsRepository"), "defaultState"))
                val system = requireNotNull(original)
                val scenes = flows.combine(listOf(rt.wake, rt.aod, rt.showing)) { values ->
                    Scene(values[0] as Boolean, values[1] as Boolean, values[2] as Boolean)
                }
                fun transform(values: List<Any?>): Any {
                    val baseline = requireNotNull(values[0])
                    if (reactiveFailed) return baseline
                    return try {
                        val top = target(rt, values[1] as Scene, requireNotNull(values[2]), requireNotNull(values[3]))
                        if (top == null) baseline else constructor.newInstance(top,
                            access.number(baseline, "bottom"), access.field(baseline, "isAnimated"))
                    } catch (error: Exception) {
                        reactiveFailed = true
                        reactiveReady = false
                        engine.failure("placement.reactive-transform", error)
                        baseline
                    } catch (error: LinkageError) {
                        reactiveFailed = true
                        reactiveReady = false
                        engine.failure("placement.reactive-link", error)
                        baseline
                    }
                }
                val combined = flows.combine(listOf(system, scenes, rt.configuredState, rt.clockBounds), ::transform)
                val firstScene = scene(rt)
                val result = flows.stateIn(combined, access.field(owner, "scope"),
                    transform(listOf(access.value(system), firstScene, access.value(rt.configuredState), access.value(rt.clockBounds))))
                runtime = rt
                reactiveReady = !reactiveFailed
                engine.log("placement: observing wake/AOD/keyguard, mode and clock bounds")
                result
            }
            // The original producer must retain unmodified baseline bounds for AOD/shade fallback.
            after(position, "position") { _, original -> adjusted("position", original) }
            after(initial, "initial") { chain, original ->
                val state = chain.getArg(0)
                if (access.field(state, "isNotifEmpty") as Boolean) original
                else adjusted("initial", original, access.number(state, "scrimTopPadding"))
            }
            after(change, "changed") { chain, original ->
                val state = chain.getArg(1)
                if (access.field(state, "isNotifEmpty") as Boolean) original
                else adjusted("changed", original, access.number(state, "scrimTopPadding"))
            }
        }
    }

    private fun scene(rt: Runtime) = Scene(access.value(rt.wake) as Boolean,
        access.value(rt.aod) as Boolean, access.value(rt.showing) as Boolean)

    private fun adjusted(source: String, original: Any?, padding: Float? = null): Any? {
        if (!reactiveReady) return original
        val rt = runtime ?: return original
        val top = target(rt, scene(rt), access.value(rt.configuredState), access.value(rt.clockBounds), padding) ?: return original
        if (reported.add(source)) engine.log("placement.$source: original=$original dynamicTarget=$top")
        return top
    }

    private fun target(rt: Runtime, scene: Scene, configured: Any, bounds: Any, padding: Float? = null): Float? {
        val scrim = padding ?: (access.call(access.lazy(access.field(rt.miui, "notifContainerRefactor")),
            "getScrimTopPadding") as Number).toFloat()
        return PlacementPolicy.target(settings, PlacementEnvironment(scene.keyguard, scene.awake, scene.aod,
            (configured as? Enum<*>)?.name == "LIST", access.number(bounds, "top"),
            access.number(bounds, "bottom"), scrim))
    }
}
