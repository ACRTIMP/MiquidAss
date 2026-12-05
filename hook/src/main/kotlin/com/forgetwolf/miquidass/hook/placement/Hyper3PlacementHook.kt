package com.forgetwolf.miquidass.hook.placement

import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.compat.HostFlows
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.Replacement
import com.forgetwolf.miquidass.hook.placement.port.Hyper3BoundsBinding
import com.forgetwolf.miquidass.hook.placement.port.Hyper3CapacityAdapter
import com.forgetwolf.miquidass.hook.placement.port.Hyper3CountSource
import com.forgetwolf.miquidass.hook.placement.port.Hyper3StateSource
import com.forgetwolf.miquidass.hook.placement.port.Hyper3GeometryAdapter
import com.forgetwolf.miquidass.hook.placement.port.TopEventTargetAdapter
import com.forgetwolf.miquidass.hook.placement.port.FlingTargetAdapter
import com.forgetwolf.miquidass.hook.placement.port.KeyguardPlacementOwner
import com.forgetwolf.miquidass.hook.placement.port.ListRefreshTargetPolicy
import com.forgetwolf.miquidass.hook.placement.port.NormalAodTargetAdapter
import android.util.Log
import android.view.View

/** HyperOS 3 retained implementation + HyperOS 4 call-site adapters. See docs/hyper3-port.md. */
class Hyper3PlacementHook(private val engine: BaseHook) {
    private val access = HostAccess()
    data class P0Scope(val session: Any, val eligible: Boolean)
    private var p0Scope: (Any) -> P0Scope? = { null }
    private var selectedOwner: (Any) -> KeyguardPlacementOwner? = { null }
    private var diagnosticOwner: (Any) -> Map<String, String> = { emptyMap() }
    /** Diagnostics only: no geometry selection, bounds mutation or Session creation. */
    internal fun p0DiagnosticFields(stack: Any): Map<String, String> = diagnosticOwner(stack)
    /** Existing placement session only; used by optional Stage3 event adapters. */
    internal fun keyguardOwner(stack: Any): KeyguardPlacementOwner? = selectedOwner(stack)
    /** Read-only view of the existing owner and geometry; never creates a placement session. */
    fun p0Scope(stack: Any): P0Scope? = p0Scope.invoke(stack)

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
        resolvedCount.getDeclaredMethod("invoke", Any::class.java, Any::class.java,
            Any::class.java, Any::class.java)
        listOf("f\$0", "f\$1", "f\$2").forEach { factory.getDeclaredField(it) }
        info.getDeclaredField("isNotifEmpty")
        info.getDeclaredField("nsslTopYPositionWithoutOverScroll")
        val flows = HostFlows(loader)
        val stateMap = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel\$currentsStackState_delegate\$lambda\$38\$\$inlined\$map\$1")
        val collectorType = loader.loadClass("kotlinx.coroutines.flow.FlowCollector")
        val collectState = stateMap.getDeclaredMethod("collect", collectorType, loader.loadClass("kotlin.coroutines.Continuation"))
        stateMap.getDeclaredField("\$r8\$classId")
        val stateType = loader.loadClass("com.miui.systemui.notification.data.KeyguardNotificationState")
        val stackingDiagnosticBudget = IntArray(3)
        class Session(val owner: Any) {
            var failed = false
            var ready = false
            val refactor = access.lazy(access.field(owner, "notifContainerRefactor"))
            val stack = access.lazy(access.field(refactor, "nssl"))
            val mode = access.field(access.field(owner, "settingsRepository"), "defaultState")
            val showing = access.call(owner, "isShowingKeyguardNotification")
            val capacity = Hyper3CapacityAdapter(loader, access, engine::log).also { it.preflight() }
            val reports = mutableSetOf<String>()
            var reportLimitReached = false
            val stackingReports = IntArray(3)
            fun reportStacking(stage: Int, fields: () -> String) {
                if (stackingReports[stage] >= 8 || stackingDiagnosticBudget[stage] >= 16) return
                stackingReports[stage]++
                stackingDiagnosticBudget[stage]++
                Log.i("MiquidAssPlacement", "p2 stage=$stage owner=${System.identityHashCode(owner)} nssl=${System.identityHashCode(stack)} ${fields()}")
            }
            @Synchronized fun report(value: String) {
                if (reports.size >= 64) {
                    if (!reportLimitReached) {
                        reportLimitReached = true
                        Log.i("MiquidAssPlacement", "owner=${System.identityHashCode(owner)} capture-limit=64")
                    }
                    return
                }
                if (!reports.add(value)) return
                Log.i("MiquidAssPlacement", "owner=${System.identityHashCode(owner)} $value")
            }
            fun fail(error: Throwable) { if (failed) return; failed = true; ready = false; bounds.invalidate(); report("failed=${error.javaClass.simpleName}"); engine.failure("hyper3.owner", error) }
            val repository = access.lazy(access.field(owner, "keyguardRepository"))
            val safeBottom = access.call(repository, "getNotificationBottomOnKeyguard")
            val bounds = Hyper3BoundsBinding(flows, access, { _, error -> fail(error) }, canSelect = ::configured)
            fun configured(): Boolean {
                if (failed || access.value(showing) != true || (access.value(mode) as? Enum<*>)?.name != "LIST") return false
                val ambient = access.field(stack, "mAmbientState")
                val injector = access.lazy(access.field(refactor, "nsslControllerInjector"))
                val fold = access.lazy(access.field(injector, "foldNotifManager"))
                return access.field(stack, "mShouldUseSplitNotificationShade") == false &&
                    access.field(fold, "isShowingFold") == false &&
                    access.call(access.field(ambient, "mBypassController"), "getBypassEnabled") == false
            }
            val stateSource = Hyper3StateSource(collectorType, requireNotNull(stateType.getField("LIST").get(null)),
                requireNotNull(stateType.getField("NUMBER").get(null)), ::configured,
                { report("configured=LIST state=LIST normalized=NUMBER") }, ::fail)
            init {
                val keyguard = access.lazy(access.field(repository, "keyguardInteractor"))
                val source = access.value(access.field(keyguard, "notificationContainerBounds\$delegate"))
                bounds.prepare(source, showing, mode, safeBottom)
            }
        }
        val owners = java.util.IdentityHashMap<Any, Session>()
        val constructing = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
        fun session(owner: Any): Session = synchronized(owners) {
            owners[owner] ?: run {
                check(constructing.add(owner)) { "Owner initialization reentry; preserving host call" }
                try { Session(owner).also { owners[owner] = it; owners[it.refactor] = it; owners[it.stack] = it } }
                finally { constructing.remove(owner) }
            }
        }
        fun refactorSession(refactor: Any): Session {
            synchronized(owners) { owners[refactor] }?.let { return it }
            val calculator = access.lazy(access.field(refactor, "notificationStackSizeCalculator"))
            val injector = access.field(calculator, "notificationStackSizeCalculatorInjector")
            return session(access.lazy(access.field(injector, "notifContainerViewModel")))
        }
        fun lookup(owner: Any): Session? = synchronized(owners) { owners[owner] }
        diagnosticOwner = { stack ->
            val current = lookup(stack)
            if (current == null) mapOf("placementOwner" to "missing") else {
                fun sample(block: () -> Any?): String = try {
                    when (val v = block()) {
                        is Boolean, is Number -> v.toString()
                        is Enum<*> -> v.name
                        else -> "unknown"
                    }
                } catch (_: Exception) { "unknown" } catch (_: LinkageError) { "unknown" }
                mapOf(
                    "placementOwner" to "present", "placementSessionToken" to System.identityHashCode(current).toString(),
                    "placementFailed" to current.failed.toString(),
                    "placementReady" to current.ready.toString(),
                    "configuredMode" to sample { access.value(current.mode) },
                    "showing" to sample { access.value(current.showing) },
                    "fullAod" to sample { access.call(current.owner, "isShowingFullAodNotif") },
                    "split" to sample { access.field(stack, "mShouldUseSplitNotificationShade") },
                    "fold" to sample { access.field(access.lazy(access.field(access.lazy(access.field(current.refactor, "nsslControllerInjector")), "foldNotifManager")), "isShowingFold") }) + current.bounds.diagnosticFields()
            }
        }
        val geometry = Hyper3GeometryAdapter { owner ->
            val selected = if (vm.isInstance(owner)) session(owner) else lookup(owner)
            selected?.let { current ->
                try {
                    if (!current.configured()) null else current.bounds.activeBounds()?.let { bounds ->
                        val ambient = access.field(current.stack, "mAmbientState")
                        val ordinary = access.field(ambient, "mStatusBarState") == 1 &&
                            access.field(ambient, "mDozing") == false &&
                            access.number(ambient, "mFractionToShade") == 0f &&
                            access.call(access.field(ambient, "mBypassController"), "getBypassEnabled") == false
                        val top = access.number(bounds, "top")
                        val bottom = access.number(bounds, "bottom")
                        current.report("refactor=${System.identityHashCode(current.refactor)} nssl=${System.identityHashCode(current.stack)} configured=LIST active=true origin=$top target=$top bottom=$bottom bottomSource=H4 ordinary=$ordinary")
                        Hyper3GeometryAdapter.Geometry(top, bottom, ordinary)
                    }
                } catch (error: Exception) { current.fail(error); null }
                catch (error: LinkageError) { current.fail(error); null }
            }
        }
        p0Scope = { stack -> lookup(stack)?.let { current ->
            P0Scope(current, current.ready && geometry.snapshot(current.owner)?.ordinaryKeyguard == true)
        } }
        val layoutType = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
        val countParent = loader.loadClass("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder\$bind\$2\$2")
        val countParentInvoke = countParent.getDeclaredMethod("invokeSuspend", Any::class.java)
        countParent.getDeclaredField("this\$0")
        val hostFlow = loader.loadClass("kotlinx.coroutines.flow.Flow")
        val function4 = loader.loadClass("kotlin.jvm.functions.Function4")
        val combineCount = loader.loadClass("kotlinx.coroutines.flow.FlowKt")
            .getMethod("combine", hostFlow, hostFlow, hostFlow, function4).apply { isAccessible = true }
        val countOwners = ThreadLocal.withInitial { mutableListOf<Any?>() }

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
        val rowCalculation = stacking.getDeclaredMethod("calculateStackingInfo", viewBase,
            floatType, floatType, boolType, floatType)
        val rowInfo = loader.loadClass("com.miui.systemui.notification.view.NotificationRowStackingInfo")
        val rowInjector = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableViewInjector")
        val applyStacking = rowInjector.getDeclaredMethod("applyViewStackingInfo", viewType, rowInfo,
            floatType, floatType, floatType, floatType)
        val dimStacking = rowInjector.getDeclaredMethod("updateDimmingAndVisible", rowInfo)
        fun rowSession(row: Any): Session? {
            var view = row as? View
            while (view != null) {
                lookup(view)?.let { return it }
                view = view.parent as? View
            }
            return null
        }
        fun stackingResult(result: Any): String =
            "distance=${access.number(result, "stackingDistance")} scale=${access.number(result, "stackingScale")} " +
                "clip=${access.field(result, "clipAmount")} progress=${access.number(result, "progress")}"
        val predictedTop = stacking.getDeclaredMethod("calculateKeyguardNotifTop", floatType, floatType, floatType)
        val installed = engine.transaction("placement.hyper3") {
            observe(countParentInvoke, "count-owner-context") { chain, phase ->
                val stack = requireNotNull(countOwners.get())
                if (phase == "before") {
                    val current = try {
                        val binder = access.field(requireNotNull(chain.thisObject), "this\$0")
                        access.field(binder, "notifContainerViewModel")
                    } catch (_: Exception) { null } catch (_: LinkageError) { null }
                    stack.add(current)
                } else if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
            }
            arguments(combineCount, "owned-count-source") { chain ->
                val current = requireNotNull(countOwners.get()).lastOrNull()
                val transform = chain.getArg(3)
                if (current == null || !resolvedCount.isInstance(transform)) null else {
                    val wrapper = Hyper3CountSource(function4,
                        { lookup(current)?.let { it.ready && geometry.origin(it.owner) != null } == true },
                        { error -> lookup(current)?.fail(error) ?: engine.failure("hyper3.count-owner", error) })
                        .transform(transform)
                    arrayOf(chain.getArg(0), chain.getArg(1), chain.getArg(2), wrapper)
                }
            }
            arguments(collectState, "list-state-source") { chain ->
                // classId=0 is the current-state producer. Other merged R8 branches
                // publish heights/booleans and must remain untouched.
                if ((access.field(requireNotNull(chain.thisObject), "\$r8\$classId") as Number).toInt() != 0) null
                else {
                    val owner = access.field(requireNotNull(chain.thisObject), "this\$0")
                    arrayOf(session(owner).stateSource.collector(chain.getArg(0)), chain.getArg(1))
                }
            }
            replace(calculateCapacity, "capacity") { chain ->
                val binder = access.field(requireNotNull(chain.thisObject), "f\$0")
                val current = session(access.field(binder, "notifContainerViewModel"))
                if (geometry.origin(current.owner) == null) null else try {
                    val result = current.capacity.calculate(binder, chain.getArg(1) as Boolean)
                    current.ready = true
                    Replacement(result)
                } catch (error: Exception) { current.fail(error); null }
                catch (error: LinkageError) { current.fail(error); null }
            }
            replace(gap, "section-gap") { chain ->
                val algorithm = requireNotNull(chain.thisObject)
                val current = lookup(access.field(algorithm, "mHostView"))
                if (current == null || !current.ready || geometry.origin(current.owner) == null) null else try {
                    val ambient = access.field(current.stack, "mAmbientState")
                    Replacement(current.capacity.sectionGap(algorithm, chain.getArg(0) as View,
                        chain.getArg(1) as? View, access.number(ambient, "mFractionToShade")))
                } catch (error: Exception) { current.fail(error); null }
            }
            // P2: the host owns the entire row/group/header stacking application and reset.
            // Only container prediction stays linear below. These observers never replace a result.
            after(rowCalculation, "host-row-stacking") { chain, original ->
                if (stackingDiagnosticBudget[0] >= 16) return@after original
                val calculator = requireNotNull(chain.thisObject)
                val current = lookup(access.lazy(access.field(calculator, "notifContainerRefactor")))
                if (current != null && current.ready && current.stackingReports[0] < 8 &&
                    geometry.snapshot(current.owner)?.ordinaryKeyguard == true && original != null) {
                    current.reportStacking(0) {
                        val ambient = access.field(current.stack, "mAmbientState")
                        val injector = access.lazy(access.field(current.refactor, "nsslControllerInjector"))
                        "row=${System.identityHashCode(chain.getArg(0))} " +
                            "bottom=${access.number(injector, "stackingBottom")} top=${access.call(current.stack, "getTopPadding")} " +
                            "stackY=${access.number(ambient, "mStackY")} boundary=${access.number(calculator, "stackingBoundary")} " +
                            "line1=${access.field(calculator, "stackingHeight1")} line2=${access.field(calculator, "stackingHeight2")} " +
                            "inputY=${chain.getArg(1)} height=${chain.getArg(2)} last=${chain.getArg(3)} pivot=${chain.getArg(4)} " +
                            stackingResult(original)
                    }
                }
                original
            }
            after(applyStacking, "host-row-applied") { chain, original ->
                if (stackingDiagnosticBudget[1] >= 16) return@after original
                val row = chain.getArg(0)
                val current = rowSession(row)
                if (current != null && current.ready && current.stackingReports[1] < 8 &&
                    geometry.snapshot(current.owner)?.ordinaryKeyguard == true) {
                    current.reportStacking(1) {
                        "row=${System.identityHashCode(row)} ${stackingResult(chain.getArg(1))} " +
                            "y=${access.call(row, "getSuperTranslationY")} scale=${access.call(row, "getSuperScaleY")} " +
                            "extClip=${access.call(row, "getExtClipBottomAmount")} actual=${access.call(row, "getActualHeight")}"
                    }
                }
                original
            }
            after(dimStacking, "host-row-visible") { chain, original ->
                if (stackingDiagnosticBudget[2] >= 16) return@after original
                val injector = requireNotNull(chain.thisObject)
                val row = access.field(injector, "view")
                val current = rowSession(row)
                if (current != null && current.ready && current.stackingReports[2] < 8 &&
                    geometry.snapshot(current.owner)?.ordinaryKeyguard == true) {
                    current.reportStacking(2) {
                        "row=${System.identityHashCode(row)} ${stackingResult(chain.getArg(0))} " +
                            "hiddenByStack=${access.field(injector, "shouldHideDueToStacking")} " +
                            "visibility=${(row as View).visibility} alpha=${access.call(row, "getSuperAlpha")}"
                    }
                }
                original
            }
            replace(predictedTop, "linear-top") { chain ->
                val current = refactorSession(access.lazy(access.field(requireNotNull(chain.thisObject), "notifContainerRefactor")))
                if (current.ready && geometry.origin(current.owner) != null) Replacement(chain.getArg(0)) else null
            }
            after(production, "bounds-source") { chain, original ->
                val producer = requireNotNull(chain.thisObject)
                val owner = access.field(producer, "f\$2")
                val miui = access.lazy(access.field(producer, "f\$0"))
                val keyguard = access.lazy(access.field(producer, "f\$1"))
                val viewModel = access.lazy(access.field(miui, "notifContainerViewModel"))
                val current = session(viewModel)
                val source = access.value(access.field(keyguard, "notificationContainerBounds\$delegate"))
                val result = current.bounds.bind(requireNotNull(original), source, current.showing, current.mode, current.safeBottom,
                    access.field(owner, "scope"))
                engine.log("hyper3: dynamic clock top + H4 safe bottom; native row stacking; translated capacity LIST only")
                result
            }
            replace(position, "static-padding") { chain ->
                // H3 NotificationPanelViewController.getKeyguardNotificationStaticPadding():
                // the current bounds' top; there is no subtraction of focus/media height here.
                geometry.origin(requireNotNull(chain.thisObject))?.let { Replacement(it) }
            }
            replace(initial, "list-entry") { chain ->
                val current = refactorSession(access.field(requireNotNull(chain.thisObject), "view"))
                geometry.target(current.owner)?.let { Replacement(it) }
            }
            replace(change, "list-change") { chain ->
                val current = refactorSession(access.field(requireNotNull(chain.thisObject), "view"))
                geometry.origin(current.owner)?.let { top ->
                    // Retain H4's no-add/remove browsing branch, including AOD height refreshes.
                    // A real membership change keeps the existing top-down behavior this round.
                    val removed = access.call(current.stack, "getChildrenToRemoveAnimated") as Collection<*>
                    val added = access.call(current.refactor, "getChildrenToAddAnimated") as Collection<*>
                    val oldTop = access.number(chain.getArg(0), "nsslTopYPositionWithoutOverScroll")
                    val target = ListRefreshTargetPolicy.contentChange(top, oldTop,
                        removed.isEmpty() && added.isEmpty(), access.field(chain.getArg(1), "isNotifEmpty") == true)
                    target?.let {
                        current.report("listRefresh target=$it origin=$top oldTop=$oldTop added=${added.size} removed=${removed.size}")
                        Replacement(it)
                    }
                }
            }
            // H4 can internally choose STACK in full AOD even when configured LIST.
            // Keep that internal state, but use the same old origin. Configured STACK
            // never activates this binding, so its normal behavior is preserved.
            replace(stackInitial, "aod-stack-entry") { chain ->
                val current = refactorSession(access.field(requireNotNull(chain.thisObject), "view"))
                geometry.target(current.owner)?.let { Replacement(it) }
            }
            replace(stackChange, "aod-stack-change") { chain ->
                val current = refactorSession(access.field(requireNotNull(chain.thisObject), "view"))
                geometry.target(current.owner)?.let { Replacement(it) }
            }
            // Clock calculation and the screen-on/off binder execute entirely in the host.
            // They initialize theme geometry/cache and perform animation cleanup, alpha,
            // scroll protection and lifecycle notifications. The position/strategy adapters
            // above supply their existing geometry inputs; do not replace their lifecycle.
        }
        fun eventOwner(refactor: Any, lifecycle: Boolean = false): KeyguardPlacementOwner? = lookup(refactor)?.let { current ->
            // No new session is manufactured by an event callback.
            val selected = current.bounds.activeBounds()
            if (!current.ready || current.failed || selected == null ||
                (!lifecycle && geometry.snapshot(current.owner)?.ordinaryKeyguard != true)) null
            else KeyguardPlacementOwner(current.owner, current.refactor, current.stack, selected,
                { lookup(refactor) === current && current.ready && !current.failed &&
                    current.configured() && current.bounds.activeBounds() === selected }, current::report)
        }
        val topEvents = installed?.let { TopEventTargetAdapter(engine, access).install(loader) { eventOwner(it) } }
        val flings = installed?.let { FlingTargetAdapter(engine, access).install(loader) { eventOwner(it) } }
        val aodTargets = installed?.let { NormalAodTargetAdapter(engine, access).install(loader) { eventOwner(it, lifecycle = true) } }
        if (installed != null) selectedOwner = { eventOwner(it) }
        return installed?.let { handles -> AutoCloseable {
            p0Scope = { null }
            selectedOwner = { null }
            aodTargets?.close()
            flings?.close()
            topEvents?.close()
            handles.close()
            synchronized(owners) { owners.values.toSet().forEach { it.bounds.invalidate() }; owners.clear() }
            countOwners.remove()
        } }
    }

}
