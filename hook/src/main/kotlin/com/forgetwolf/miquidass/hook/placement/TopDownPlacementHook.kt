package com.forgetwolf.miquidass.hook.placement

import android.content.Context
import android.os.PowerManager
import com.forgetwolf.miquidass.core.PlacementEnvironment
import com.forgetwolf.miquidass.core.PlacementPolicy
import com.forgetwolf.miquidass.core.SettingsSnapshot
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import java.lang.reflect.Modifier

/** Alpha adapter for the inspected Android 17 LIST path. STACK/NUMBER stay untouched. */
class TopDownPlacementHook(
    private val engine: BaseHook,
    private val settings: SettingsSnapshot,
) {
    private val access = HostAccess()
    private data class Runtime(val keyguardLazy: Any, val miuiLazy: Any)
    @Volatile private var runtime: Runtime? = null
    private val reported = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun install(loader: ClassLoader): AutoCloseable? {
        val boundsClass = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerBoundsViewModel")
        val strategyClass = loader.loadClass("com.miui.systemui.notification.view.strategy.KeyguardNotificationListStateStrategy")
        val infoClass = loader.loadClass("com.miui.systemui.notification.view.KeyguardNotifStackStatusInfo")
        val lazyClass = loader.loadClass("dagger.Lazy")
        val constructor = boundsClass.getDeclaredConstructor(
            loader.loadClass("kotlinx.coroutines.CoroutineScope"),
            lazyClass, lazyClass, lazyClass, lazyClass,
            loader.loadClass("com.android.systemui.statusbar.notification.stack.domain.interactor.SharedNotificationContainerInteractor"),
        )
        val compute = boundsClass.getDeclaredMethod("computeNotifTopWithoutMinScrollRange",
            Float::class.javaPrimitiveType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
        require(Modifier.isStatic(compute.modifiers) && compute.returnType == Float::class.javaPrimitiveType)
        val initial = strategyClass.getDeclaredMethod("calculateTargetYPosition", infoClass)
        val change = strategyClass.getDeclaredMethod("calculateTargetYPosition", infoClass, infoClass)
        // Required contracts must all exist before any interceptor is installed.
        listOf("isNotifEmpty", "scrimTopPadding").forEach { infoClass.getDeclaredField(it) }

        return engine.transaction("placement.list") {
            after(constructor, "context") { chain, original ->
                val context = Runtime(chain.getArg(2), chain.getArg(1))
                runtime = context
                original
            }
            after(compute, "bounds") { _, original -> adjusted("bounds", original) }
            after(initial, "initial") { chain, original ->
                val info = chain.getArg(0)
                if (access.field(info, "isNotifEmpty") as Boolean) original
                else adjusted("initial", original, access.number(info, "scrimTopPadding"))
            }
            after(change, "changed") { chain, original ->
                val info = chain.getArg(1)
                if (access.field(info, "isNotifEmpty") as Boolean) original
                else adjusted("changed", original, access.number(info, "scrimTopPadding"))
            }
        }
    }

    private fun adjusted(source: String, original: Any?, scrim: Float? = null): Any? {
        val top = target(scrim) ?: return original
        if (reported.add(source)) engine.log("placement.$source: original=$original dynamicTarget=$top")
        return top
    }

    private fun target(scrimOverride: Float? = null): Float? {
        val runtime = runtime ?: return null
        val miui = access.lazy(runtime.miuiLazy)
        val viewModel = access.lazy(access.field(miui, "notifContainerViewModel"))
        val context = access.field(viewModel, "context") as Context
        val power = context.getSystemService(PowerManager::class.java) ?: return null
        val configuredState = access.value(access.field(access.field(viewModel, "settingsRepository"), "defaultState"))
        // Read configured state, not computed state: computed state depends on bounds and would recurse.
        val isList = (configuredState as? Enum<*>)?.name == "LIST"
        val keyguard = access.lazy(runtime.keyguardLazy)
        val bounds = access.value(access.field(keyguard, "_notificationPlaceholderBounds"))
        val refactor = access.lazy(access.field(miui, "notifContainerRefactor"))
        val padding = scrimOverride ?: (access.call(refactor, "getScrimTopPadding") as Number).toFloat()
        return PlacementPolicy.target(settings, PlacementEnvironment(
            isKeyguard = access.value(access.call(miui, "isShowingKeyguardNotification")) as Boolean,
            isInteractive = power.isInteractive,
            isFullAod = access.call(viewModel, "isShowingFullAodNotif") as Boolean,
            isList = isList,
            contentTop = access.number(bounds, "top"),
            contentBottom = access.number(bounds, "bottom"),
            scrimPadding = padding,
        ))
    }
}
