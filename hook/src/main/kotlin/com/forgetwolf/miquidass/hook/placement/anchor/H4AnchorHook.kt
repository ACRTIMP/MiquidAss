package com.forgetwolf.miquidass.hook.placement.anchor

import android.view.ViewGroup
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.Collections
import java.lang.reflect.Constructor
import com.forgetwolf.miquidass.hook.placement.port.KeyguardPlacementOwner
import com.forgetwolf.miquidass.hook.placement.port.TopEventTargetAdapter
import com.forgetwolf.miquidass.hook.placement.port.FlingTargetAdapter
import com.forgetwolf.miquidass.hook.placement.port.NormalWakeClockHandoffAdapter
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.diagnostics.H4ScreenTrace

/** H4 algorithms with top-down space inputs. No H3 capacity, A gate or F/W return replacement. */
internal class H4AnchorHook(private val engine: BaseHook, private val disableScroll: Boolean,
                            private val diagnosticsEnabled: Boolean = true) {
    private val access = HostAccess()
    private var stateFeedback: H4StateFeedbackAdapter? = null
    private var reports = 0
    private data class SharedPublication(
        val shared: WeakReference<Any>, val refactor: WeakReference<Any>, val stack: WeakReference<Any>,
        val geometry: H4AnchorPolicy.SharedPublication,
    )
    private val sharedPublications = Collections.synchronizedMap(WeakHashMap<Any, SharedPublication>())
    private val clockSpaces = Collections.synchronizedMap(WeakHashMap<Any, H4AnchorPolicy.Space>())
    private fun clockRepository(vm: Any): Any = access.lazy(access.field(
        access.lazy(access.field(vm, "keyguardRepository")), "clockNotifRepository"))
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
    /** Shared root source. All-in-One also preserves its independent minimum. */
    private fun readRootSpace(vm: Any, trace: H4ScreenTrace.Call?, prefix: String): H4AnchorPolicy.Space? {
        trace?.stage = "${prefix}selection.root"
        val repository = access.lazy(access.field(vm, "keyguardRepository"))
        val keyguard = access.lazy(access.field(repository, "keyguardInteractor"))
        val bounds = access.value(access.value(access.field(keyguard, "notificationContainerBounds\$delegate")))
        val top = access.number(bounds, "top")
        val bottom = (access.value(access.call(repository, "getNotificationBottomOnKeyguard")) as Number).toFloat()
        val clock = clockRepository(vm)
        val allInOne = access.value(access.field(clock, "isAllInOneTemplate")) as Boolean
        val minimum = if (allInOne) (access.value(access.field(clock, "allInOneMinClockBottom")) as Number).toFloat() else 0f
        trace?.put("${prefix}K", top); trace?.put("${prefix}B", bottom)
        trace?.put("${prefix}C", minimum); trace?.put("${prefix}allInOne", allInOne)
        val space = H4AnchorPolicy.resolveSpace(top, bottom, allInOne, minimum)
        // SCREEN/CONTENT must also reject C-only changes until the producer has resolved them.
        return space?.takeIf { !allInOne || clockSpaces[vm] == it }.also {
            trace?.put(if (prefix == "probe") "probeSpaceValid" else "${prefix}spaceValid", it != null)
        }
    }

    private fun geometry(vm: Any, diagnose: Boolean = false, trace: H4ScreenTrace.Call? = null,
                         recheck: Boolean = false,
                         qualification: H4AnchorPolicy.Qualification = H4AnchorPolicy.Qualification.ORDINARY): H4AnchorPolicy.Space? {
        val prefix = if (recheck) "recheck." else ""
        trace?.stage = "${prefix}selection.showing"
        trace?.put("${prefix}qualification", qualification.name)
        if (!qualification.requiresShowing) {
            // SCREEN owns a host-dispatched animation. Showing is observation, not permission;
            // even a diagnostic read failure must not turn this into the ordinary gate.
            trace?.probe {
                trace.put("${prefix}showing", access.value(access.call(vm, "isShowingKeyguardNotification")))
            }
        } else {
            val showing = access.value(access.call(vm, "isShowingKeyguardNotification"))
            trace?.put("${prefix}showing", showing)
            if (showing != true) {
                trace?.reject("${prefix}showing")
                // Supplemental observation only; never authorize placement using these samples.
                trace?.probe { readRootSpace(vm, trace, "probe") }
                if (diagnose) skip("geometry-showing value=$showing")
                return null
            }
        }
        trace?.stage = "${prefix}selection.mode"
        val currentMode = mode(vm)
        trace?.put("${prefix}mode", currentMode)
        if (currentMode != "LIST") {
            trace?.reject("${prefix}mode")
            if (diagnose) skip("geometry-mode value=$currentMode")
            return null
        }
        return readRootSpace(vm, trace, prefix).also {
            if (it == null) trace?.reject("${prefix}space")
            if (it == null && diagnose) skip("geometry-invalid-space")
        }
    }
    private data class Selected(val owner: KeyguardPlacementOwner, val top: Int)
    /** Root geometry is a source, not an acknowledgement of downstream Flow publication. */
    private fun selected(vm: Any, interactive: Boolean = false, trace: H4ScreenTrace.Call? = null,
                         qualification: H4AnchorPolicy.Qualification = H4AnchorPolicy.Qualification.ORDINARY): Selected? {
        check(!interactive || qualification == H4AnchorPolicy.Qualification.ORDINARY)
        val configuredMode = mode(vm)
        if (interactive && (disableScroll || configuredMode != "LIST")) return null
        val space = geometry(vm, diagnose = true, trace = trace, qualification = qualification) ?: return null
        trace?.stage = "selection.owner"
        val hostRefactor = refactor(vm)
        val view = stack(vm)
        // updateTop/fling consume NSSL-local padding; VM/position consumers use root coordinates.
        val publication = if (interactive) sharedPublications[vm]
            ?: return skip("shared-transform-unobserved") else null
        if (publication != null && (publication.shared.get() == null ||
            publication.refactor.get() !== hostRefactor || publication.stack.get() !== view))
            return skip("shared-transform-owner-changed")
        if (publication != null && publication.geometry.source != space)
            return skip("shared-transform-source-transition")
        val top = if (publication != null) H4AnchorPolicy.gestureTop(space, publication.geometry,
            (access.call(view, "getTopPadding") as Number).toInt())
            ?: return skip("gesture-padding-transition") else space.top.toInt()
        val bounds = localBounds.newInstance(if (interactive) top.toFloat() else space.top, space.bottom, false)
        val owner = KeyguardPlacementOwner(vm, hostRefactor, view, bounds, {
            refactor(vm) === hostRefactor && stack(vm) === view &&
                geometry(vm, trace = trace, recheck = true, qualification = qualification) == space &&
                (!interactive || (mode(vm) == configuredMode && sharedPublications[vm] === publication &&
                    publication?.shared?.get() != null &&
                    (access.call(view, "getTopPadding") as Number).toInt() == top))
        }, ::report, rootTop = space.top)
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
        val producerType = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerBoundsViewModel\$notificationContainerBounds\$2\$1")
        val floatType = Float::class.javaPrimitiveType!!
        val boundsType = loader.loadClass("com.android.systemui.common.shared.model.NotificationContainerBounds")
        // Fail installation as a unit if this firmware's captured-input contract changed.
        check(producerType.getDeclaredField("Z\$0").type == Boolean::class.javaPrimitiveType)
        check(producerType.getDeclaredField("I\$0").type == Int::class.javaPrimitiveType)
        check(producerType.getDeclaredField("L\$0").type == boundsType)
        check(producerType.getDeclaredField("this\$0").type.name ==
            "com.miui.systemui.notification.view.viewmodel.NotificationContainerBoundsViewModel")
        val constructBounds = boundsType.getDeclaredConstructor(floatType, floatType, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        localBounds = loader.loadClass("com.miui.systemui.notification.model.NotificationContainerBounds")
            .getDeclaredConstructor(floatType, floatType, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        val sharedTransform = loader.loadClass("com.android.systemui.statusbar.notification.stack.ui.viewmodel.SharedNotificationContainerViewModel\$bounds\$2\$2")
        check(sharedTransform.getDeclaredField("Z\$0").type == Boolean::class.javaPrimitiveType)
        check(sharedTransform.getDeclaredField("I\$0").type == Int::class.javaPrimitiveType)
        check(sharedTransform.getDeclaredField("L\$0").type == boundsType)
        check(sharedTransform.getDeclaredField("this\$0").type.name ==
            "com.android.systemui.statusbar.notification.stack.ui.viewmodel.SharedNotificationContainerViewModel")
        val calculatedTop = loader.loadClass("com.miui.systemui.notification.domain.interactor.NotificationStackingInteractor")
            .getDeclaredMethod("calculateKeyguardNotifTop", floatType, floatType, floatType)
        val boundsFactory = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerBoundsViewModel\$\$ExternalSyntheticLambda0")
        val clockFlow = H4ClockBoundsFlow(loader)
        val installed = engine.transaction("placement.h4-anchor") {
            after(sharedTransform.getDeclaredMethod("invokeSuspend", Any::class.java), "shared-publication") { chain, original ->
                val producer = requireNotNull(chain.thisObject)
                val sharedVm = access.field(producer, "this\$0")
                val boundsVm = access.field(sharedVm, "notifContainerBoundsViewModel")
                val vm = access.lazy(access.field(boundsVm, "notifContainerViewModel"))
                val raw = access.field(producer, "L\$0")
                val pair = if (original != null && boundsType.isInstance(original))
                    H4AnchorPolicy.sharedPublication(access.field(producer, "Z\$0") == true,
                        H4AnchorPolicy.Space(access.number(raw, "top"), access.number(raw, "bottom")),
                        (access.field(producer, "I\$0") as Number).toInt(),
                        H4AnchorPolicy.Space(access.number(original, "top"), access.number(original, "bottom"))) else null
                if (pair == null) sharedPublications.remove(vm) else {
                    val hostRefactor = refactor(vm)
                    sharedPublications[vm] = SharedPublication(WeakReference(sharedVm),
                        WeakReference(hostRefactor), WeakReference(stack(vm)), pair)
                }
                stateFeedback?.inputsPublished(vm)
                original
            }
            clockFlow.install(this, boundsFactory, inputs = { factory ->
                val boundsVm = access.field(factory, "f\$2")
                val clock = clockRepository(access.lazy(access.field(boundsVm, "notifContainerViewModel")))
                Triple(access.field(clock, "allInOneMinClockBottom"), access.field(clock, "isAllInOneTemplate"),
                    access.field(boundsVm, "scope"))
            }, trigger = { factory ->
                val vm = access.lazy(access.field(access.field(factory, "f\$2"), "notifContainerViewModel"))
                access.field(access.field(vm, "settingsRepository"), "defaultState")
            }, transform = { factory, original, _, _ ->
                val vm = access.lazy(access.field(access.field(factory, "f\$2"), "notifContainerViewModel"))
                try {
                    val repository = access.lazy(access.field(vm, "keyguardRepository"))
                    val keyguard = access.lazy(access.field(repository, "keyguardInteractor"))
                    val placeholder = access.value(access.value(access.field(keyguard, "notificationContainerBounds\$delegate")))
                    val clock = clockRepository(vm)
                    // Combine events request recomputation; an old tuple must not restore an old clock.
                    val allInOne = access.value(access.field(clock, "isAllInOneTemplate")) as Boolean
                    val minimum = (access.value(access.field(clock, "allInOneMinClockBottom")) as Number).toFloat()
                    val space = if (access.value(access.call(vm, "isShowingKeyguardNotification")) == true &&
                        mode(vm) == "LIST")
                        H4AnchorPolicy.resolveSpace(access.number(placeholder, "top"),
                            access.number(original, "bottom"), allInOne, minimum) else null
                    if (space == null) {
                        clockSpaces.remove(vm)
                        sharedPublications.remove(vm)
                        original
                    } else {
                        clockSpaces[vm] = space
                        constructBounds.newInstance(space.top, space.bottom, access.field(original, "isAnimated"))
                    }
                } catch (error: Exception) {
                    clockSpaces.remove(vm); engine.failure("h4-anchor.clock-bounds", error); original
                } catch (error: LinkageError) {
                    clockSpaces.remove(vm); engine.failure("h4-anchor.clock-bounds-link", error); original
                }
            })
            if (diagnosticsEnabled) {
                val capacity = loader.loadClass("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder\$\$ExternalSyntheticLambda0")
                after(capacity.getDeclaredMethod("invoke", Any::class.java, Any::class.java), "native-capacity-result") { chain, original ->
                    if (reports < 64) {
                        val binder = access.field(requireNotNull(chain.thisObject), "f\$0")
                        val calculator = access.field(binder, "notificationStackSizeCalculator")
                        report("capacity-result count=$original compact=${access.field(calculator, "saveSpaceOnLockscreen")} algorithm=H4")
                    }
                    original
                }
            }
            // Container prediction is distinct from row stacking: keep the chosen linear top.
            after(calculatedTop, "container-prediction") { chain, original ->
                val calculator = requireNotNull(chain.thisObject)
                val vm = vmFromRefactor(access.lazy(access.field(calculator, "notifContainerRefactor")))
                // This prediction override was validated for default LIST only; widening
                // interaction ownership must not silently widen its layout semantics.
                val current = if (mode(vm) == "LIST") selected(vm, interactive = true) else null
                val candidate = (chain.getArg(0) as Number).toFloat()
                val native = (original as? Number)?.toFloat()
                if (current != null && ordinary(vm) && native != null && native.isFinite() && native != Float.MAX_VALUE &&
                    candidate.isFinite() && candidate != Float.MAX_VALUE &&
                    access.number(access.field(current.owner.stack, "mAmbientState"), "mOverScrollBottomAmount") == 0f &&
                    current.owner.stillSelected()) candidate else original
            }
            report("geometry-installed source=host-bounds-producer publicationGate=false capacity=H4 compact=H4 content=H4 stacking=H4 range=H4 padding=H4 capacitySpace=H4 modes=LIST legacyAFW=false")
        }?.let { handle -> AutoCloseable {
            clockFlow.close()
            try { handle.close() } finally { clockSpaces.clear() }
        } } ?: run { clockFlow.close(); clockSpaces.clear(); return null }
        val feedback = H4StateFeedbackAdapter(engine, access) { selected(it)?.owner }
        val feedbackHooks = try { feedback.install(loader) }
            catch (error: Exception) { engine.failure("h4-anchor.feedback", error); null }
            catch (error: LinkageError) { engine.failure("h4-anchor.feedback-link", error); null }
        if (feedbackHooks == null) { installed.close(); sharedPublications.clear(); return null }
        stateFeedback = feedback
        val consumers = try { H4PositionConsumerAdapter(engine, access, feedback, diagnosticsEnabled) { vm, consumer, trace ->
            selected(vm, trace = trace, qualification = H4PositionPolicy.qualification(consumer))?.owner
        }.install(loader) }
            catch (error: Exception) { engine.failure("h4-anchor.consumers", error); null }
            catch (error: LinkageError) { engine.failure("h4-anchor.consumers-link", error); null }
        if (consumers == null) { stateFeedback = null; feedbackHooks.close(); installed.close(); sharedPublications.clear(); return null }
        // Reuse the existing event protocol adapters, without restoring A/F/W or H3 capacity.
        fun eventOwner(refactor: Any): KeyguardPlacementOwner? = selected(vmFromRefactor(refactor), interactive = true)?.owner
        val events = try { TopEventTargetAdapter(engine, access, numberHandsUp = true) { owner, event ->
            if (event == com.forgetwolf.miquidass.hook.placement.port.TopEventTargetPolicy.Event.CLICK_SHOW_LIST)
                feedback.clickCompleted(owner.vm)
        }.install(loader, ::eventOwner) }
            catch (error: Exception) { engine.failure("h4-anchor.events", error); null }
            catch (error: LinkageError) { engine.failure("h4-anchor.events-link", error); null }
        val flings = try { FlingTargetAdapter(engine, access).install(loader, ::eventOwner) }
            catch (error: Exception) { engine.failure("h4-anchor.fling", error); null }
            catch (error: LinkageError) { engine.failure("h4-anchor.fling-link", error); null }
        if (events == null || flings == null) {
            stateFeedback = null
            flings?.close(); events?.close(); consumers.close(); feedbackHooks.close(); installed.close(); sharedPublications.clear()
            return null
        }
        // Optional firmware-specific clock handoff; failure must not uninstall placement/NUMBER.
        val normalWake = try {
            NormalWakeClockHandoffAdapter(engine, access).install(loader) { view ->
                selected(vmFromStack(view))?.owner
            }
        } catch (error: Exception) { engine.failure("h4-anchor.normal-wake", error); null }
          catch (error: LinkageError) { engine.failure("h4-anchor.normal-wake-link", error); null }
        report("installed consumers=paired events=true fling=true legacyAFW=false")
        return AutoCloseable {
            stateFeedback = null
            try { normalWake?.close() } finally { try { flings.close() } finally { try { events.close() } finally { try { consumers.close() } finally { try { feedbackHooks.close() } finally { installed.close(); sharedPublications.clear() } } } } }
        }
    }
}
