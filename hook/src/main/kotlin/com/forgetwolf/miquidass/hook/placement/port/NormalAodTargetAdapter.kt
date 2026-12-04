package com.forgetwolf.miquidass.hook.placement.port

import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook

/** Only adapts the normal-AOD wake target; the complete native lifecycle still proceeds once. */
internal class NormalAodTargetAdapter(private val engine: BaseHook, private val access: HostAccess) {
    fun install(loader: ClassLoader, owner: (Any) -> KeyguardPlacementOwner?): AutoCloseable? = engine.transaction("placement.normal-aod") {
        val callback = loader.loadClass("com.miui.systemui.notification.view.viewbinder.NotificationContainerViewBinder\$\$ExternalSyntheticLambda9")
        val refactor = loader.loadClass("com.miui.systemui.notification.view.NotificationContainerRefactorImpl")
        val pair = loader.loadClass("kotlin.Pair")
        val animInfo = loader.loadClass("com.miui.systemui.notification.view.NotificationScreenOnOffAnimInfo")
        val first = pair.getMethod("getFirst")
        val second = pair.getMethod("getSecond")
        val construct = pair.getConstructor(Any::class.java, Any::class.java)
        val classId = callback.getDeclaredField("\$r8\$classId").apply { isAccessible = true }
        val receiver = callback.getDeclaredField("f\$1").apply { isAccessible = true }
        val screenOn = animInfo.getDeclaredField("isScreenOn").apply { isAccessible = true }
        val aodType = animInfo.getDeclaredField("aodType").apply { isAccessible = true }
        check(classId.type == Int::class.javaPrimitiveType && receiver.type == refactor)
        check(screenOn.type == Boolean::class.javaPrimitiveType && aodType.type.isEnum)
        val scope = KeyguardPlacementScope(access)
        arguments(callback.getDeclaredMethod("invoke", Any::class.java), "wake-target") { chain ->
                val self = requireNotNull(chain.thisObject)
                // Exact inspected bind(listener) constructor id, not all merged default cases.
                if (classId.getInt(self) != 2) return@arguments null
                val input = chain.getArg(0)
                if (!pair.isInstance(input)) return@arguments null
                val info = second.invoke(input)
                if (!animInfo.isInstance(info) || !screenOn.getBoolean(info) ||
                    (aodType.get(info) as? Enum<*>)?.name != "NORMAL_AOD") return@arguments null
                val current = owner(requireNotNull(receiver.get(self))) ?: return@arguments null
                fun skip(reason: String): Array<Any?>? {
                    current.report("normalAod=host reason=$reason")
                    return null
                }
                scope.rejection(current, allowDozeTransition = true)?.let { return@arguments skip(it) }
                val original = (first.invoke(input) as? Number)?.toFloat()
                    ?: return@arguments skip("invalid-target")
                if (!original.isFinite()) return@arguments skip("invalid-target")
                val stack = current.stack
                val top = access.number(current.bounds, "top")
                val own = (access.call(stack, "getOwnScrollY") as Number).toInt()
                val range = (access.call(stack, "getScrollRange") as Number).toInt()
                val empty = access.field(access.field(current.vm, "oldInfo"), "isNotifEmpty") == true
                if (access.field(stack, "mIsBeingDragged") != false ||
                    access.field(stack, "mExpandingNotification") != false ||
                    access.number(access.field(stack, "mAmbientState"), "mOverExpansion") != 0f ||
                    (access.value(access.field(current.vm, "overScrollAmount")) as Number).toFloat() != 0f)
                    return@arguments skip("motion")
                if ((access.call(stack, "getTopPadding") as Number).toInt() != top.toInt())
                    return@arguments skip("bounds-not-published")
                val target = ListRefreshTargetPolicy.normalAod(top, own, range, empty)
                    ?: return@arguments skip("empty-or-invalid-position own=$own range=$range")
                if (!current.stillSelected() || (access.call(stack, "getOwnScrollY") as Number).toInt() != own ||
                    (access.call(stack, "getScrollRange") as Number).toInt() != range)
                    return@arguments skip("geometry-changed")
                current.report("normalAod=preserved own=$own range=$range origin=$top original=$original target=$target")
                arrayOf(construct.newInstance(target, info))
        }
    }
}
