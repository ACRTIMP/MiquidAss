package com.forgetwolf.miquidass.hook.placement.port

import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.ArgumentScope

/** H4 callback boundary. The context exists only during its synchronous invoke body. */
internal class TopEventTargetAdapter(
    private val engine: BaseHook,
    private val access: HostAccess,
    private val afterApplied: (KeyguardPlacementOwner, TopEventTargetPolicy.Event) -> Unit = { _, _ -> },
) {
    private val scope = KeyguardPlacementScope(access)
    private data class Frame(val refactor: Any?, val event: TopEventTargetPolicy.Event?, var consumed: Boolean = false)
    private val frames = ThreadLocal.withInitial { mutableListOf<Frame>() }

    fun install(loader: ClassLoader, owner: (Any) -> KeyguardPlacementOwner?): AutoCloseable? = engine.transaction("placement.top-event") {
        // Inspected H4 classes3.dex: only invoke branches 2 and 4 call updateTop directly.
        // No coroutine/Flow context is retained and all other branches mask outer frames.
        val callback = loader.loadClass("com.miui.systemui.notification.view.viewbinder.NotificationContainerViewBinder\$\$ExternalSyntheticLambda14")
        val refactor = loader.loadClass("com.miui.systemui.notification.view.NotificationContainerRefactorImpl")
        val classId = callback.getDeclaredField("\$r8\$classId").apply { isAccessible = true }
        val receiver = callback.getDeclaredField("f\$0").apply { isAccessible = true }
        check(classId.type == Int::class.javaPrimitiveType && receiver.type == Any::class.java)
        val invoke = callback.getDeclaredMethod("invoke", Any::class.java)
        val update = refactor.getDeclaredMethod("updateStackNotifTopWithAnimation", Float::class.javaPrimitiveType)
        check(invoke.returnType == Any::class.java && update.returnType == Void.TYPE)
        observe(invoke, "callback-scope") { chain, phase ->
            val contexts = requireNotNull(frames.get())
            if (phase == "before") {
                // Push before inspecting, so a failed read also masks any enclosing event.
                contexts.add(Frame(null, null))
                val self = requireNotNull(chain.thisObject)
                val event = when (classId.getInt(self)) {
                    2 -> TopEventTargetPolicy.Event.HANDS_UP
                    4 -> TopEventTargetPolicy.Event.CLICK_SHOW_LIST
                    else -> null
                }
                val target = receiver.get(self)
                if (event != null && refactor.isInstance(target) && chain.getArg(0) is Float) {
                    contexts[contexts.lastIndex] = Frame(target, event)
                }
            } else {
                if (contexts.isNotEmpty()) contexts.removeAt(contexts.lastIndex)
                if (contexts.isEmpty()) frames.remove()
            }
        }
        scopedArguments(update, "current-target", enter = { chain ->
            val context = frames.get()?.lastOrNull()
            var applied: Pair<KeyguardPlacementOwner, TopEventTargetPolicy.Event>? = null
            val arguments = if (context == null || context.consumed || context.refactor !== chain.thisObject || context.event == null) null
            else {
                context.consumed = true
                val current = owner(requireNotNull(chain.thisObject))
                if (current == null) null else adapt(current, context.event, chain.getArg(0) as Float)?.also {
                    applied = current to context.event
                }
            }
            ArgumentScope(arguments, applied)
        }, leave = { _, applied, completed ->
            // Host update/animation and its feedback must finish before requesting a state refresh.
            if (completed && applied != null && applied.first.stillSelected())
                afterApplied(applied.first, applied.second)
        })

    }?.let { installed -> AutoCloseable { installed.close(); frames.remove() } }

    private fun adapt(current: KeyguardPlacementOwner, event: TopEventTargetPolicy.Event, original: Float): Array<Any?>? {
        fun skip(reason: String): Array<Any?>? { current.report("topEvent=$event outcome=host reason=$reason"); return null }
        try {
            if (!original.isFinite()) return skip("invalid-host-target")
            scope.rejection(current)?.let { return skip(it) }
            val stack = current.stack as View
            // HANDS_UP is emitted before endDrag in H4; requiring !dragged would lose it.
            if (event == TopEventTargetPolicy.Event.CLICK_SHOW_LIST && access.field(stack, "mIsBeingDragged") != false) return skip("dragging")
            val top = (access.call(stack, "getTopPadding") as Number).toInt()
            if (top != access.number(current.bounds, "top").toInt()) return skip("bounds-not-published")
            val own = (access.call(stack, "getOwnScrollY") as Number).toInt()
            val range = (access.call(stack, "getScrollRange") as Number).toInt()
            val result = TopEventTargetPolicy.decide(event, top, own, range)
            val target = result.target ?: return skip(result.reason)
            if (!current.stillSelected()) return skip("owner-changed")
            // Range/eligibility reads can invoke other host hooks. Reject reentrant layout changes.
            if ((access.call(stack, "getTopPadding") as Number).toInt() != top ||
                (access.call(stack, "getOwnScrollY") as Number).toInt() != own)
                return skip("geometry-changed")
            current.report("topEvent=$event outcome=adapted reason=${result.reason} " +
                "top=$top own=$own range=$range original=$original target=$target")
            return arrayOf(target)
        } catch (error: Exception) {
            engine.failure("placement.top-event.read", error)
            return skip("read-failed")
        } catch (error: LinkageError) {
            engine.failure("placement.top-event.link", error)
            return skip("link-failed")
        }
    }
}
