package com.forgetwolf.miquidass.hook.placement.anchor

import android.view.ViewGroup
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.Collections
import java.lang.reflect.Constructor
import com.forgetwolf.miquidass.hook.placement.port.KeyguardPlacementOwner
import com.forgetwolf.miquidass.hook.placement.port.TopEventTargetAdapter
import com.forgetwolf.miquidass.hook.placement.port.FlingTargetAdapter
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.compat.HostFlows
import com.forgetwolf.miquidass.hook.engine.BaseHook

/** H4 algorithms with top-down space inputs. No H3 capacity, A gate or F/W return replacement. */
internal class H4AnchorHook(private val engine: BaseHook, private val disableScroll: Boolean) {
    private val access = HostAccess()
    private val numberOwners = H4StrategyOwnerScope()
    private var reports = 0
    private val sharedBounds = Collections.synchronizedMap(WeakHashMap<Any, WeakReference<Any>>())
    private lateinit var localBounds: Constructor<*>
    private val reportedSkips = mutableSetOf<String>()
    @Synchronized private fun skip(reason: String): Selected? {
        if (reportedSkips.size < 8 && reportedSkips.add(reason)) report("target=host reason=$reason")
        return null
    }
    @Synchronized private fun report(message: String) {
        if (reports >= 64) return
        reports++
        engine.log("anchor.h4 $message")
    }
    private fun refactor(vm: Any) = access.lazy(access.field(vm, "notifContainerRefactor"))
    private fun stack(vm: Any) = access.lazy(access.field(refactor(vm), "nssl")) as ViewGroup
    private fun vmFromStack(stack: Any): Any {
        val calculator = access.field(stack, "mNotificationStackSizeCalculator")
        return access.lazy(access.field(access.field(calculator, "notificationStackSizeCalculatorInjector"), "notifContainerViewModel"))
    }
    private fun vmFromRefactor(refactor: Any): Any = vmFromStack(access.lazy(access.field(refactor, "nssl")))
    private fun mode(vm: Any) = (access.value(access.field(access.field(vm, "settingsRepository"), "defaultState")) as? Enum<*>)?.name
    private fun geometry(vm: Any): H4AnchorPolicy.Space? {
        if (access.value(access.call(vm, "isShowingKeyguardNotification")) != true) return null
        if (mode(vm) !in setOf("LIST", "STACK", "NUMBER")) return null
        val repository = access.lazy(access.field(vm, "keyguardRepository"))
        val keyguard = access.lazy(access.field(repository, "keyguardInteractor"))
        val bounds = access.value(access.value(access.field(keyguard, "notificationContainerBounds\$delegate")))
        return H4AnchorPolicy.space(access.number(bounds, "top"),
            (access.value(access.call(repository, "getNotificationBottomOnKeyguard")) as Number).toFloat())
    }
    private data class Selected(val owner: KeyguardPlacementOwner, val top: Int)
    /** Compare the actual raw/sync and Shared publications; do not invent another padding offset. */
    private fun selected(vm: Any, listOnly: Boolean = false): Selected? {
        if (listOnly && (disableScroll || mode(vm) != "LIST")) return null
        val space = geometry(vm) ?: return skip("geometry-unavailable")
        val flow = sharedBounds[vm]?.get() ?: return skip("shared-bounds-unobserved")
        val published = access.value(flow)
        val rawFlow = access.call(vm, "getBounds")
        val raw = access.value(rawFlow)
        val view = stack(vm)
        val top = H4AnchorPolicy.layoutTop(space, access.number(raw, "top"), access.number(raw, "bottom"),
            access.number(published, "top"), access.number(published, "bottom"),
            (access.call(view, "getTopPadding") as Number).toInt()) ?: return skip("bounds-not-published")
        val hostRefactor = refactor(vm)
        val bounds = localBounds.newInstance(top.toFloat(), space.bottom, access.field(raw, "isAnimated"))
        val owner = KeyguardPlacementOwner(vm, hostRefactor, view, bounds, {
            access.value(rawFlow) === raw && access.value(flow) === published &&
                stack(vm) === view && geometry(vm) == space &&
                (access.call(view, "getTopPadding") as Number).toInt() == top
        }, ::report)
        return Selected(owner, top)
    }
    private fun ordinary(vm: Any): Boolean {
        val ambient = access.field(stack(vm), "mAmbientState")
        return access.field(ambient, "mStatusBarState") == 1 && access.field(ambient, "mDozing") == false &&
            access.number(ambient, "mDozeAmount") == 0f && access.number(ambient, "mHideAmount") == 0f &&
            access.number(ambient, "mFractionToShade") == 0f &&
            access.call(access.field(ambient, "mBypassController"), "getBypassEnabled") == false
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        val flows = HostFlows(loader)
        val factory = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerBoundsViewModel\$\$ExternalSyntheticLambda0")
        val vmType = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
        val info = loader.loadClass("com.miui.systemui.notification.view.KeyguardNotifStackStatusInfo")
        val capacity = loader.loadClass("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder\$\$ExternalSyntheticLambda0")
        val floatType = Float::class.javaPrimitiveType!!
        val boundsType = loader.loadClass("com.android.systemui.common.shared.model.NotificationContainerBounds")
        val constructBounds = boundsType.getDeclaredConstructor(floatType, floatType, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        localBounds = loader.loadClass("com.miui.systemui.notification.model.NotificationContainerBounds")
            .getDeclaredConstructor(floatType, floatType, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        val strategies = listOf("List", "Stack", "Number").map { name ->
            loader.loadClass("com.miui.systemui.notification.view.strategy.KeyguardNotification${name}StateStrategy")
        }
        val sharedFactory = loader.loadClass("com.android.systemui.statusbar.notification.stack.ui.viewmodel.SharedNotificationContainerViewModel\$\$ExternalSyntheticLambda0")
        val sharedId = sharedFactory.getDeclaredField("\$r8\$classId").apply { isAccessible = true }
        val calculatedTop = loader.loadClass("com.miui.systemui.notification.domain.interactor.NotificationStackingInteractor")
            .getDeclaredMethod("calculateKeyguardNotifTop", floatType, floatType, floatType)
        // NUMBER has no view field. Both inspected dispatchers carry the actual VM.
        val countCollector = loader.loadClass("com.miui.systemui.notification.view.viewbinder.NotificationContainerViewBinder\$listenForClickShowList\$\$inlined\$map\$1\$2")
        val collectorId = countCollector.getDeclaredField("\$r8\$classId").apply { isAccessible = true }
        val countEmit = countCollector.getDeclaredMethod("emit", Any::class.java, loader.loadClass("kotlin.coroutines.Continuation"))
        fun selectNumberOwner(vm: Any, inputs: List<Any?>) {
            val calculator = access.field(vm, "\$\$delegate_0")
            val strategy = access.lazy(access.field(access.field(calculator, "strategyFactory"), "numberStrategy"))
            numberOwners.select(vm, strategy, inputs)
        }
        val installed = engine.transaction("placement.h4-anchor") {
            observe(vmType.getDeclaredMethod("switchStackStatus", info), "number-mode-owner") { chain, phase ->
                if (phase == "before") {
                    numberOwners.enter() // Failed reads mask an enclosing call too.
                    selectNumberOwner(requireNotNull(chain.thisObject), listOf(chain.getArg(0)))
                } else numberOwners.exit()
            }
            observe(countEmit, "number-count-owner") { chain, phase ->
                if (phase == "before") {
                    numberOwners.enter()
                    val collector = requireNotNull(chain.thisObject)
                    val pair = chain.getArg(0)
                    if (collectorId.getInt(collector) == 2 && pair != null) {
                        selectNumberOwner(access.field(collector, "\$viewModel\$inlined"),
                            listOf(access.call(pair, "getFirst"), access.call(pair, "getSecond")))
                    }
                } else numberOwners.exit()
            }
            after(sharedFactory.getDeclaredMethod("invoke"), "shared-publication") { chain, original ->
                val producer = requireNotNull(chain.thisObject)
                if (sharedId.getInt(producer) == 0 && original != null) {
                    val sharedVm = access.field(producer, "f\$0")
                    val boundsVm = access.field(sharedVm, "notifContainerBoundsViewModel")
                    val vm = access.lazy(access.field(boundsVm, "notifContainerViewModel"))
                    sharedBounds[vm] = WeakReference(original)
                    report("shared-owner vm=${System.identityHashCode(vm)} flow=${System.identityHashCode(original)}")
                }
                original
            }
            after(factory.getDeclaredMethod("invoke"), "bounds") { chain, original ->
                val producer = requireNotNull(chain.thisObject)
                val owner = access.field(producer, "f\$2")
                val vm = access.lazy(access.field(owner, "notifContainerViewModel"))
                val keyguard = access.lazy(access.field(producer, "f\$1"))
                val repository = access.lazy(access.field(vm, "keyguardRepository"))
                val native = requireNotNull(original)
                val inputs = listOf(native, access.value(access.field(keyguard, "notificationContainerBounds\$delegate")),
                    access.call(repository, "getNotificationBottomOnKeyguard"), access.call(vm, "isShowingKeyguardNotification"),
                    access.field(access.field(vm, "settingsRepository"), "defaultState"))
                fun select(values: List<Any?>): Any {
                    val baseline = requireNotNull(values[0])
                    return try {
                        val space = if (values[3] == true && (values[4] as? Enum<*>)?.name in setOf("LIST", "STACK", "NUMBER"))
                            H4AnchorPolicy.space(access.number(requireNotNull(values[1]), "top"), (values[2] as Number).toFloat()) else null
                        if (space == null) baseline else constructBounds.newInstance(space.top, space.bottom, access.field(baseline, "isAnimated"))
                    } catch (_: Exception) { baseline } catch (_: LinkageError) { baseline }
                }
                flows.stateIn(flows.combine(inputs, ::select), access.field(owner, "scope"), select(inputs.map(access::value)))
            }
            after(vmType.getDeclaredMethod("positionWithoutMinScrollRange", floatType), "origin") { chain, original ->
                val vm = requireNotNull(chain.thisObject)
                if (selected(vm) != null) geometry(vm)?.top ?: original else original
            }
            strategies.forEach { strategy ->
                for (count in 1..2) {
                    after(strategy.getDeclaredMethod("calculateTargetYPosition", *Array(count) { info }), "${strategy.simpleName}-$count") { chain, original ->
                        val receiver = requireNotNull(chain.thisObject)
                        val vm = if (strategy.simpleName == "KeyguardNotificationNumberStateStrategy") {
                            numberOwners.owner(receiver, List(count) { chain.getArg(it) })
                                ?: return@after original
                        } else vmFromRefactor(access.field(receiver, "view"))
                        val current = selected(vm)
                        val native = (original as? Number)?.toFloat()
                        if (current == null || native == null || !native.isFinite() || native == Float.MAX_VALUE) original else {
                            val view = current.owner.stack
                            val ambient = access.field(view, "mAmbientState")
                            val busy = access.field(view, "mIsBeingDragged") == true || access.field(ambient, "mIsFlinging") == true ||
                                access.number(ambient, "mOverScrollBottomAmount") > 0f
                            val unchangedMembers = if (count == 2 && mode(vm) == "LIST") {
                                (access.call(view, "getChildrenToRemoveAnimated") as Collection<*>).isEmpty() &&
                                    (access.call(current.owner.refactor, "getChildrenToAddAnimated") as Collection<*>).isEmpty()
                            } else false
                            val result = H4AnchorPolicy.target(current.top,
                                (access.call(view, "getOwnScrollY") as Number).toInt(),
                                (access.call(view, "getScrollRange") as Number).toInt(),
                                preserveBrowse = unchangedMembers, busy = busy)
                            if (result != null && current.owner.stillSelected()) result else original
                        }
                    }
                }
            }
            after(capacity.getDeclaredMethod("invoke", Any::class.java, Any::class.java), "native-capacity-result") { chain, original ->
                if (reports < 64) {
                    val binder = access.field(requireNotNull(chain.thisObject), "f\$0")
                    val calculator = access.field(binder, "notificationStackSizeCalculator")
                    report("capacity-result count=$original compact=${access.field(calculator, "saveSpaceOnLockscreen")} algorithm=H4")
                }
                original
            }
            // Container prediction is distinct from row stacking: keep the chosen linear top.
            after(calculatedTop, "container-prediction") { chain, original ->
                val calculator = requireNotNull(chain.thisObject)
                val vm = vmFromRefactor(access.lazy(access.field(calculator, "notifContainerRefactor")))
                val current = selected(vm, listOnly = true)
                val candidate = (chain.getArg(0) as Number).toFloat()
                val native = (original as? Number)?.toFloat()
                if (current != null && ordinary(vm) && native != null && native.isFinite() && native != Float.MAX_VALUE &&
                    candidate.isFinite() && candidate != Float.MAX_VALUE &&
                    access.number(access.field(current.owner.stack, "mAmbientState"), "mOverScrollBottomAmount") == 0f &&
                    current.owner.stillSelected()) candidate else original
            }
            report("geometry-installed capacity=H4 compact=H4 content=H4 stacking=H4 range=H4 padding=H4 capacitySpace=H4 modes=LIST,STACK,NUMBER legacyAFW=false")
        } ?: return null
        // Reuse the existing event protocol adapters, without restoring A/F/W or H3 capacity.
        fun eventOwner(refactor: Any): KeyguardPlacementOwner? = selected(vmFromRefactor(refactor), listOnly = true)?.owner
        val events = try { TopEventTargetAdapter(engine, access).install(loader, ::eventOwner) }
            catch (error: Exception) { engine.failure("h4-anchor.events", error); null }
            catch (error: LinkageError) { engine.failure("h4-anchor.events-link", error); null }
        val flings = try { FlingTargetAdapter(engine, access).install(loader, ::eventOwner) }
            catch (error: Exception) { engine.failure("h4-anchor.fling", error); null }
            catch (error: LinkageError) { engine.failure("h4-anchor.fling-link", error); null }
        if (events == null || flings == null) {
            flings?.close(); events?.close(); installed.close(); sharedBounds.clear()
            return null
        }
        report("installed events=true fling=true legacyAFW=false")
        return AutoCloseable {
            try { flings.close() } finally { try { events.close() } finally { installed.close(); sharedBounds.clear(); numberOwners.clear() } }
        }
    }
}
