package com.forgetwolf.miquidass.hook.placement.port

import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.ArgumentScope

/** H4 callback boundary. The context exists only during its synchronous invoke body. */
internal class TopEventTargetAdapter(
    private val engine: BaseHook,
    private val access: HostAccess,
    private val numberHandsUp: Boolean = false,
    private val afterApplied: (KeyguardPlacementOwner, TopEventTargetPolicy.Event) -> Unit = { _, _ -> },
) {
    private val scope = KeyguardPlacementScope(access)
    private data class NumberIntent(val owner: KeyguardPlacementOwner)
    private val frames = TopEventScope<NumberIntent>()
    private val handoff = NumberHandoffAdapter(engine, access)
    private val numberExit = NumberExitAdapter(engine, access)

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
            if (phase == "before") {
                // Push before inspecting, so a failed read also masks any enclosing event.
                frames.enterCallback()
                val self = requireNotNull(chain.thisObject)
                val event = when (classId.getInt(self)) {
                    2 -> TopEventTargetPolicy.Event.HANDS_UP
                    4 -> TopEventTargetPolicy.Event.CLICK_SHOW_LIST
                    else -> null
                }
                val target = receiver.get(self)
                if (event != null && refactor.isInstance(target) && chain.getArg(0) is Float) {
                    frames.selectCallback(requireNotNull(target), event, chain.getArg(0) as Float)
                }
            } else {
                frames.exit()
            }
        }
        scopedArguments(update, "current-target", enter = { chain ->
            handoff.enterUpdate()
            numberExit.enterUpdate()
            val context = frames.consume(requireNotNull(chain.thisObject))
            var applied: Pair<KeyguardPlacementOwner, TopEventTargetPolicy.Event>? = null
            val arguments = if (context == null) null
            else {
                val current = owner(requireNotNull(chain.thisObject))
                if (current == null) null else adapt(current, requireNotNull(context.event), chain.getArg(0) as Float,
                    context.intent, context.target)?.also {
                    applied = current to requireNotNull(context.event)
                }
            }
            ArgumentScope(arguments, applied)
        }, leave = { _, applied, completed ->
            try { handoff.leaveUpdate(completed) } finally { numberExit.leaveUpdate(completed) }
            // Host update/animation and its feedback must finish before requesting a state refresh.
            if (completed && applied != null && applied.first.stillSelected())
                afterApplied(applied.first, applied.second)
        })

    }?.let { installed ->
        // Optional installation: a firmware mismatch retains legacy browse/CLICK behavior,
        // including the existing NUMBER snap-back, rather than disabling all event hooks.
        val number = if (numberHandsUp) installNumberIntent(loader, owner) else null
        val transfer = if (number != null) handoff.install(loader) else null
        val exit = if (transfer != null) numberExit.install(loader, owner) else null
        val reset = if (numberHandsUp) NumberResetAdapter(engine, access).install(loader, owner) else null
        AutoCloseable { try { reset?.close() } finally { try { exit?.close() } finally { try { transfer?.close() } finally { try { number?.close() } finally { try { installed.close() } finally { frames.clear() } } } } } }
    }

    private fun installNumberIntent(loader: ClassLoader, owner: (Any) -> KeyguardPlacementOwner?): AutoCloseable? =
        engine.transaction("placement.top-event-number") {
            val collector = loader.loadClass("com.miui.systemui.notification.view.viewbinder.NotificationContainerViewBinder\$listenForClickShowList\$\$inlined\$map\$1\$2")
            val vmType = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
            val infoType = loader.loadClass("com.miui.systemui.notification.view.KeyguardNotifStackStatusInfo")
            val classId = collector.getDeclaredField("\$r8\$classId").apply { isAccessible = true }
            val vmField = collector.getDeclaredField("\$viewModel\$inlined").apply { isAccessible = true }
            val downstream = collector.getDeclaredField("\$this_unsafeSynchronousFlow")
            val eventField = infoType.getDeclaredField("stackShowEvent").apply { isAccessible = true }
            val numberField = infoType.getDeclaredField("isNumberState").apply { isAccessible = true }
            check(classId.type == Int::class.javaPrimitiveType && vmField.type == vmType &&
                downstream.type.name == "kotlinx.coroutines.flow.FlowCollector" &&
                eventField.type.isEnum && numberField.type == Boolean::class.javaPrimitiveType)
            val emit = collector.getDeclaredMethod("emit", Any::class.java, loader.loadClass("kotlin.coroutines.Continuation"))
            check(emit.returnType == Any::class.java)
            observe(emit, "intent-scope") { chain, phase ->
                if (phase == "before") {
                    // All twelve R8 branches mask outer intent; only branch 5 reads more fields.
                    frames.enterEmit()
                    val self = requireNotNull(chain.thisObject)
                    if (classId.getInt(self) == 5) {
                        val info = chain.getArg(0)
                        if (infoType.isInstance(info) && numberField.getBoolean(info) &&
                            (eventField.get(info) as Enum<*>).name == "HANDS_UP") {
                            val vm = requireNotNull(vmField.get(self))
                            val refactor = access.lazy(access.field(vm, "notifContainerRefactor"))
                            val selected = owner(refactor)
                            if (selected != null && selected.vm === vm && selected.rootTop != null &&
                                scope.rejection(selected) == null && selected.stillSelected())
                                frames.select(NumberIntent(selected))
                        }
                    }
                } else {
                    // Includes exceptions and COROUTINE_SUSPENDED. A resumed emit has no valid
                    // info input and cannot re-authorize this expired Java invocation's intent.
                    frames.exit()
                }
            }
        }

    private fun adapt(current: KeyguardPlacementOwner, event: TopEventTargetPolicy.Event, original: Float,
                      number: NumberIntent?, callbackTarget: Float?): Array<Any?>? {
        fun skip(reason: String): Array<Any?>? { current.report("topEvent=$event outcome=host reason=$reason"); return null }
        try {
            if (!original.isFinite()) return skip("invalid-host-target")
            val numberTarget = number?.let {
                val captured = it.owner
                if (event != TopEventTargetPolicy.Event.HANDS_UP || captured.vm !== current.vm ||
                    captured.refactor !== current.refactor || captured.stack !== current.stack ||
                    captured.rootTop != current.rootTop || !captured.stillSelected())
                    return skip("number-owner-changed")
                if (callbackTarget == null || callbackTarget.toRawBits() != original.toRawBits())
                    return skip("number-target-changed")
                TopEventTargetPolicy.NumberTarget(requireNotNull(captured.rootTop), original)
            }
            scope.rejection(current)?.let { return skip(it) }
            val stack = current.stack as View
            // HANDS_UP is emitted before endDrag in H4; requiring !dragged would lose it.
            if (event == TopEventTargetPolicy.Event.CLICK_SHOW_LIST && access.field(stack, "mIsBeingDragged") != false) return skip("dragging")
            val top = (access.call(stack, "getTopPadding") as Number).toInt()
            if (top != access.number(current.bounds, "top").toInt()) return skip("bounds-not-published")
            val own = (access.call(stack, "getOwnScrollY") as Number).toInt()
            val range = (access.call(stack, "getScrollRange") as Number).toInt()
            val listTarget = if (numberExit.ready && event == TopEventTargetPolicy.Event.CLICK_SHOW_LIST &&
                current.rootTop != null && callbackTarget?.toRawBits() == original.toRawBits() &&
                (access.value(access.call(current.vm, "getCurrentsStackState")) as Enum<*>).name == "NUMBER")
                TopEventTargetPolicy.NumberTarget(current.rootTop, original) else null
            val result = TopEventTargetPolicy.decide(event, top, own, range, numberTarget = numberTarget, listTarget = listTarget)
            val target = result.target ?: return skip(result.reason)
            if (!current.stillSelected() || (number != null && !number.owner.stillSelected())) return skip("owner-changed")
            // Range/eligibility reads can invoke other host hooks. Reject reentrant layout changes.
            if ((access.call(stack, "getTopPadding") as Number).toInt() != top ||
                (access.call(stack, "getOwnScrollY") as Number).toInt() != own)
                return skip("geometry-changed")
            current.report("topEvent=$event outcome=adapted reason=${result.reason} " +
                "top=$top own=$own range=$range original=$original target=$target number=${numberTarget != null}")
            if (numberTarget != null) handoff.prepare(current, own, top, target)
            if (listTarget != null) numberExit.prepare(current, own, top, target)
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
