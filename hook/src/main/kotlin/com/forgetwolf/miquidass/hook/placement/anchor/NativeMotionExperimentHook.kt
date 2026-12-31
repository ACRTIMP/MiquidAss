package com.forgetwolf.miquidass.hook.placement.anchor

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.placement.port.KeyguardPlacementOwner
import com.forgetwolf.miquidass.hook.placement.port.KeyguardPlacementScope
import java.lang.ref.WeakReference

/** Restart-latched alternative to H4AnchorHook. Never changes bounds, padding, range or fling.
 * Only an actual LIST strategy result may be lifted to H; NUMBER/STACK keep their host targets.
 * No module animator, queued write, reset ticket or camera recovery exists in this route.
 */
internal class NativeMotionExperimentHook(private val engine: BaseHook, private val disableScroll: Boolean) {
    private val access = HostAccess()
    private val phase = KeyguardPlacementScope(access)
    private class Publication(val bounds: WeakReference<Any>, val shared: WeakReference<Any>,
                              val vm: WeakReference<Any>, val refactor: WeakReference<Any>,
                              val stack: WeakReference<Any>, val rootP: Float, val localP: Float,
                              val bottom: Float, val margin: Int, val revision: Long) {
        var applied = false
    }
    private data class Sample(val publication: Publication, val vm: Any, val stack: ViewGroup,
                              val rootH: Float, val rootP: Float, val qualified: NativeMotionPolicy.Qualified,
                              val normalCount: Int, val focusCount: Int, val contentHeight: Float,
                              val own: Int, val topOS: Float)
    private val publications = NativePublicationRegistry<Publication>()
    private var revision = 0L
    private val trace = NativeMotionTrace()
    private var closed = false
    private var lastBaseline: String? = null
    private class Decision(val vm: WeakReference<Any>, val publication: Publication, val nativeTarget: Float,
                           val proposed: Float, val normalCount: Int, val focusCount: Int, val contentHeight: Float)
    private var lastDecision: Decision? = null

    private fun report(message: String) {
        trace.record("detail", message)
    }
    private fun refactor(vm: Any) = access.lazy(access.field(vm, "notifContainerRefactor"))
    private fun stack(refactor: Any) = access.lazy(access.field(refactor, "nssl")) as ViewGroup
    private fun vm(refactor: Any): Any {
        val calculator = access.field(stack(refactor), "mNotificationStackSizeCalculator")
        return access.lazy(access.field(access.field(calculator, "notificationStackSizeCalculatorInjector"), "notifContainerViewModel"))
    }
    private fun currentBounds(shared: Any) = access.value(access.value(access.field(shared, "bounds\$delegate")))
    private fun integer(owner: Any, name: String) = (access.field(owner, name) as Number).toInt()
    private fun state(vm: Any) = (access.value(access.call(vm, "getCurrentsStackState")) as Enum<*>).name
    private fun mode(vm: Any) = (access.value(access.field(access.field(vm, "settingsRepository"), "defaultState")) as Enum<*>).name
    private fun skip(reason: String): Sample? {
        report("event=host reason=$reason")
        return null
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        val sharedType = loader.loadClass("com.android.systemui.statusbar.notification.stack.ui.viewmodel.SharedNotificationContainerViewModel")
        val transform = loader.loadClass("${sharedType.name}\$bounds\$2\$2")
        val boundsType = loader.loadClass("com.android.systemui.common.shared.model.NotificationContainerBounds")
        check(transform.getDeclaredField("this\$0").type == sharedType)
        check(transform.getDeclaredField("L\$0").type == boundsType)
        check(transform.getDeclaredField("I\$0").type == Int::class.javaPrimitiveType)
        check(transform.getDeclaredField("Z\$0").type == Boolean::class.javaPrimitiveType)
        val binderType = loader.loadClass("com.android.systemui.statusbar.notification.stack.ui.viewbinder.SharedNotificationContainerBinder")
        val collector = loader.loadClass("${binderType.name}\$bind\$2\$2\$2\$1")
        check(collector.getDeclaredField("this\$0").type == binderType)
        val strategy = loader.loadClass("com.miui.systemui.notification.view.strategy.KeyguardNotificationListStateStrategy")
        val info = loader.loadClass("com.miui.systemui.notification.view.KeyguardNotifStackStatusInfo")
        val refactorType = loader.loadClass("com.miui.systemui.notification.view.NotificationContainerRefactorImpl")
        check(strategy.getDeclaredField("view").type == refactorType)
        val methods = listOf(strategy.getDeclaredMethod("calculateTargetYPosition", info),
            strategy.getDeclaredMethod("calculateTargetYPosition", info, info))
        check(methods.all { it.returnType == Float::class.javaPrimitiveType })
        val vmType = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
        val switch = vmType.getDeclaredMethod("switchStackStatus", info)
        val nsslType = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
        val sampleType = loader.loadClass("com.miui.systemui.notification.view.NotificationLayoutStackInfo")
        check(vmType.getDeclaredMethod("getNumStateHeightThreshold", sampleType).returnType == Float::class.javaPrimitiveType)
        check(vmType.getDeclaredMethod("stackingStateHeight\$default", vmType).returnType == Float::class.javaPrimitiveType)
        val host = engine.transaction("placement.native-motion-experiment") {
            after(transform.getDeclaredMethod("invokeSuspend", Any::class.java), "native-candidate") { chain, original ->
                if (!closed && Looper.myLooper() == Looper.getMainLooper() && boundsType.isInstance(original)) {
                    val self = requireNotNull(chain.thisObject)
                    if (access.field(self, "Z\$0") == true) {
                        val shared = access.field(self, "this\$0")
                        val owner = access.lazy(access.field(access.field(shared, "notifContainerBoundsViewModel"), "notifContainerViewModel"))
                        val raw = access.field(self, "L\$0")
                        val margin = integer(self, "I\$0")
                        val rootP = access.number(raw, "top")
                        val localP = access.number(requireNotNull(original), "top")
                        val bottom = access.number(original, "bottom")
                        if (rootP.isFinite() && localP == rootP - margin && bottom > localP) {
                            val refactor = refactor(owner)
                            // Equal StateFlow emissions retain their old identity. Never evict
                            // that actual applied object just to store another equal candidate.
                            val publication = Publication(WeakReference(original), WeakReference(shared), WeakReference(owner),
                                WeakReference(refactor), WeakReference(stack(refactor)), rootP, localP, bottom, margin, ++revision)
                            val retained = publications.add(original, publication) { p -> p.applied &&
                                p.shared.get()?.let { s -> currentBounds(s) === p.bounds.get() } == true }
                            observeState(refactor, "candidate", outcome = "retained=$retained candidate=${System.identityHashCode(original)}")
                        }
                    }
                }
                original
            }
            // Whole synchronous collector returned: candidate alone never authorizes a target.
            after(collector.getDeclaredMethod("emit", Any::class.java, loader.loadClass("kotlin.coroutines.Continuation")), "native-applied") { chain, original ->
                if (!closed && Looper.myLooper() == Looper.getMainLooper()) {
                    val bounds = chain.getArg(0)
                    val binder = access.field(requireNotNull(chain.thisObject), "this\$0")
                    val owner = access.field(binder, "notifContainerViewModel")
                    val view = access.field(access.field(binder, "controller"), "mView")
                    val publication = bounds?.let(publications::find)?.takeIf { it.vm.get() === owner && it.stack.get() === view }
                    trace.bind((view as View).context)
                    H4FailureIsolation.attempt { observeState(refactor(owner), "collector", outcome = "matched=${publication != null} bounds=${System.identityHashCode(bounds)}") }
                    if (publication != null && currentBounds(requireNotNull(publication.shared.get())) === bounds &&
                        (access.call(view, "getTopPadding") as Number).toInt() == publication.localP.toInt()) {
                        publication.applied = true
                        report("event=applied owner=${System.identityHashCode(owner)} generation=${publication.revision} P=${publication.localP}")
                        sample(requireNotNull(publication.refactor.get()), handsUp = false)?.let { baseline(it, "applied-sample") }
                    }
                }
                original
            }
            methods.forEachIndexed { index, method ->
                after(method, "list-source-$index") { chain, original ->
                    adapt(access.field(requireNotNull(chain.thisObject), "view"),
                        requireNotNull(chain.getArg(if (index == 0) 0 else 1)), original, "LIST_STRATEGY")
                }
            }
            // These are independent host strategies, not calls into ListStateStrategy.
            after(switch, "hands-click-source") { chain, original ->
                val input = requireNotNull(chain.getArg(0))
                val event = (access.field(input, "stackShowEvent") as Enum<*>).name
                if (event != "HANDS_UP" && event != "CLICK_SHOW_LIST") original
                else if (event == "HANDS_UP" && access.field(input, "isNumberState") == true) {
                    report("event=decision source=HANDS_UP outcome=host reason=number-intent native=$original")
                    original
                }
                else adapt(refactor(requireNotNull(chain.thisObject)), input, original, event)
            }
            listOf(nsslType.getDeclaredMethod("endDrag\$1"), nsslType.getDeclaredMethod("animateScroll")).forEachIndexed { index, method ->
                after(method, "rest-sample-$index") { chain, original ->
                    val view = requireNotNull(chain.thisObject)
                    if (index == 0) H4FailureIsolation.attempt { observeState(refactor(vmFromView(view)), "end-drag") }
                    publications.snapshot().lastOrNull { it.applied && it.stack.get() === view }?.refactor?.get()?.let { refactor ->
                        sample(refactor, handsUp = false)?.let { baseline(it, "idle-observed") }
                    }
                    original
                }
            }
        } ?: return null
        // Optional observation installs independently; failure cannot remove the experiment.
        val observation = engine.transaction("diagnostics.native-motion-switch") {
            observe(switch, "state-before-after") { chain, edge ->
                H4FailureIsolation.attempt {
                    observeState(refactor(requireNotNull(chain.thisObject)), "switch-$edge", chain.getArg(0))
                }
            }
        }
        report("event=observation installed=${observation != null}")
        report("event=installed oldAnchor=false paddingWrites=false rangeWrites=false fling=HOST cameraRecovery=false disabledScroll=$disableScroll")
        return AutoCloseable { closed = true; try { host.close() } finally { H4FailureIsolation.attempt { observation?.close() }; trace.close(); publications.clear(); lastDecision = null } }
    }

    private fun sample(refactor: Any, handsUp: Boolean, listSource: Boolean = false): Sample? {
        if (closed || disableScroll || Looper.myLooper() != Looper.getMainLooper()) return skip("closed-disabled-or-thread")
        val owner = vm(refactor)
        val view = stack(refactor)
        if (mode(owner) != "LIST" || access.value(access.call(owner, "isShowingKeyguardNotification")) != true) return skip("mode-or-showing")
        val publication = publications.snapshot().lastOrNull { it.applied && it.vm.get() === owner && it.stack.get() === view && it.refactor.get() === refactor &&
            it.shared.get()?.let { shared -> currentBounds(shared) === it.bounds.get() } == true } ?: return skip("layout-not-applied")
        val bounds = publication.bounds.get() ?: return skip("bounds-collected")
        // DIRECT uses a root origin, whereas updateTop's animation uses local padding.
        // This first isolated experiment supports their common zero-margin space only.
        if (publication.margin != 0) return skip("nonzero-shared-margin")
        val probeOwner = KeyguardPlacementOwner(owner, refactor, view, bounds, { !closed }, {})
        phase.rejection(probeOwner)?.let { return skip(it) }
        val ambient = access.field(view, "mAmbientState")
        if (access.field(ambient, "mIsFlinging") != false || access.number(ambient, "mOverScrollBottomAmount") != 0f) return skip("fling-or-bottom-overscroll")
        val topOS = access.number(ambient, "mOverScrollTopAmount")
        if (!handsUp && (access.field(view, "mIsBeingDragged") != false || topOS != 0f)) return skip("drag-or-top-overscroll")
        if (!handsUp && access.call(access.call(view, "getOverScroller"), "isFinished") != true) return skip("animation")
        val current = if (listSource) "LIST" else state(owner)
        if (!NativeMotionPolicy.eligible(mode(owner), current, noMedia(view),
                integer(access.value(access.call(owner, "getOnUpdateChildSampleStackInfo")), "normalNotifCount"), true)) return skip("state-media-or-empty")
        val content = access.value(access.call(owner, "getOnUpdateChildSampleStackInfo"))
        val repository = access.lazy(access.field(owner, "keyguardRepository"))
        val keyguard = access.lazy(access.field(repository, "keyguardInteractor"))
        val rootBounds = access.value(access.value(access.field(keyguard, "notificationContainerBounds\$delegate")))
        val clock = access.lazy(access.field(repository, "clockNotifRepository"))
        val allInOne = access.value(access.field(clock, "isAllInOneTemplate")) as Boolean
        val minimum = if (allInOne) (access.value(access.field(clock, "allInOneMinClockBottom")) as Number).toFloat() else 0f
        val bottom = (access.value(access.call(repository, "getNotificationBottomOnKeyguard")) as Number).toFloat()
        val space = H4AnchorPolicy.resolveSpace(access.number(rootBounds, "top"), bottom, allInOne, minimum) ?: return skip("root-space")
        val localH = H4AnchorPolicy.localTop(space, publication.margin) ?: return skip("local-space")
        val nativeP = (owner.javaClass.getMethod("positionWithoutMinScrollRange", Float::class.javaPrimitiveType)
            .invoke(owner, access.number(content, "focusNotifsHeight")) as Number).toFloat()
        if (nativeP != publication.rootP || access.number(bounds, "bottom") != bottom ||
            publication.localP != publication.rootP - publication.margin) return skip("publication-geometry-mismatch")
        val range = (access.call(view, "getScrollRange") as Number).toInt()
        val padding = (access.call(view, "getTopPadding") as Number).toInt()
        val qualified = NativeMotionPolicy.qualify(NativeMotionPolicy.Geometry(publication.localP.toInt(), localH,
            range, padding, publication.revision)) ?: return skip("native-range-or-padding")
        if (publication.localP != publication.localP.toInt().toFloat()) return skip("fractional-origin")
        val own = (access.call(view, "getOwnScrollY") as Number).toInt()
        if (own !in 0..range) return skip("own-outside-native-range")
        return Sample(publication, owner, view, space.top, nativeP, qualified,
            integer(content, "normalNotifCount"), integer(content, "focusNotifCount"), access.number(content, "notifsHeight"), own, topOS)
    }

    private fun vmFromView(view: Any): Any {
        val calculator = access.field(view, "mNotificationStackSizeCalculator")
        return access.lazy(access.field(access.field(calculator, "notificationStackSizeCalculatorInjector"), "notifContainerViewModel"))
    }

    private fun observeState(refactor: Any, source: String, input: Any? = null, target: Any? = null, outcome: String = "") {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        trace.observe(source) {
            val owner = vm(refactor)
            val view = stack(refactor)
            trace.bind(view.context)
            fun read(block: () -> Any?): String = try { block()?.toString() ?: "null" }
                catch (error: Exception) { "?${error.javaClass.simpleName}" }
                catch (error: LinkageError) { "?${error.javaClass.simpleName}" }
            val fields = ArrayList<String>()
            fun put(name: String, block: () -> Any?) { fields += "$name=${read(block)}" }
            val ambient = access.field(view, "mAmbientState")
            val content = access.value(access.call(owner, "getOnUpdateChildSampleStackInfo"))
            val repository = access.lazy(access.field(owner, "keyguardRepository"))
            val keyguard = access.lazy(access.field(repository, "keyguardInteractor"))
            val raw = access.value(access.value(access.field(keyguard, "notificationContainerBounds\$delegate")))
            val clock = access.lazy(access.field(repository, "clockNotifRepository"))
            val allInOne = access.value(access.field(clock, "isAllInOneTemplate")) as Boolean
            val min = if (allInOne) (access.value(access.field(clock, "allInOneMinClockBottom")) as Number).toFloat() else 0f
            val bottom = (access.value(access.call(repository, "getNotificationBottomOnKeyguard")) as Number).toFloat()
            val space = H4AnchorPolicy.resolveSpace(access.number(raw, "top"), bottom, allInOne, min)
            val padding = (access.call(view, "getTopPadding") as Number).toInt()
            val range = (access.call(view, "getScrollRange") as Number).toInt()
            val own = (access.call(view, "getOwnScrollY") as Number).toInt()
            val pub = publications.snapshot().lastOrNull { it.vm.get() === owner && it.stack.get() === view }
            put("configured") { mode(owner) }; put("state") { state(owner) }
            put("num") { access.value(access.call(owner, "isInNumState")) }
            put("showing") { access.value(access.call(owner, "isShowingKeyguardNotification")) }
            put("clockVisibleFlow") { access.value(access.lazy(access.field(owner, "hasVisibleNotifsOnKeyguard\$delegate"))) }
            val localH = pub?.let { publication -> space?.let { H4AnchorPolicy.localTop(it, publication.margin) } }
            put("P") { padding }; put("rootH") { space?.top }; put("H") { localH }
            put("margin") { pub?.margin }; put("range") { range }; put("own") { own }
            put("requiredOwn") { localH?.let { padding.toLong() - it } }
            put("rangeGap") { localH?.let { maxOf(0L, padding.toLong() - it - range) } }
            put("ownToH") { localH?.let { padding.toLong() - it - own } }
            put("clockMinimum") { min }; put("B") { bottom }
            put("topOS") { access.number(ambient, "mOverScrollTopAmount") }
            put("bottomOS") { access.number(ambient, "mOverScrollBottomAmount") }
            put("drag") { access.field(view, "mIsBeingDragged") }
            put("fling") { access.field(ambient, "mIsFlinging") }
            put("finished") { access.call(access.call(view, "getOverScroller"), "isFinished") }
            put("phase") { space?.let { phase.rejection(KeyguardPlacementOwner(owner, refactor, view, raw, { !closed }, {})) } }
            put("noMedia") { noMedia(view) }
            for (name in listOf("normalNotifCount", "focusNotifCount", "notifsHeight", "focusNotifsHeight", "firstNormalNotifHeight"))
                put(name) { access.field(content, name) }
            put("numberThreshold") { owner.javaClass.getMethod("getNumStateHeightThreshold", content.javaClass).invoke(owner, content) }
            put("stackHeight") { owner.javaClass.getMethod("stackingStateHeight\$default", owner.javaClass).invoke(null, owner) }
            put("generation") { pub?.revision }; put("publicationApplied") { pub?.applied }
            put("publicationCurrent") { pub?.shared?.get()?.let { currentBounds(it) === pub.bounds.get() } }
            put("publicationP") { pub?.localP }
            put("inputEvent") { input?.let { access.field(it, "stackShowEvent") } }
            put("inputNumber") { input?.let { access.field(it, "isNumberState") } }
            trace.record("snapshot", "source=$source owner=${System.identityHashCode(owner)} nativeTarget=$target $outcome ${fields.joinToString(" ")}")
        }
    }

    private fun noMedia(view: ViewGroup): Boolean {
        for (index in 0 until view.childCount) {
            val child = view.getChildAt(index)
            var type: Class<*>? = child.javaClass
            while (type != null) {
                if (type.name == "com.android.systemui.statusbar.notification.mediacontrol.MiuiMediaHeaderView" ||
                    type.name == "com.android.systemui.statusbar.notification.stack.MediaContainerView") {
                    if (child.visibility != View.GONE) return false
                }
                type = type.superclass
            }
        }
        return true
    }
    private fun same(a: Sample, b: Sample) = a.publication === b.publication && a.rootH == b.rootH && a.rootP == b.rootP &&
        a.qualified.geometry == b.qualified.geometry && a.normalCount == b.normalCount && a.focusCount == b.focusCount &&
        a.contentHeight == b.contentHeight && a.own == b.own && a.topOS == b.topOS
    private fun exactTarget(sample: Sample, rootTarget: Float): Boolean {
        val own = sample.rootP - rootTarget
        return own.isFinite() && own >= 0f && own <= sample.qualified.geometry.nativeRange &&
            own == own.toInt().toFloat() && sample.rootP == sample.rootP.toInt().toFloat()
    }
    private fun baseline(sample: Sample, event: String, nativeTarget: Float? = null) {
        val finished = access.call(access.call(sample.stack, "getOverScroller"), "isFinished") == true
        val restConfirmed = event == "idle-observed" && finished && sample.topOS == 0f && access.field(sample.stack, "mIsBeingDragged") == false
        val decision = lastDecision
        val nativeRestConfirmed = restConfirmed && decision != null && decision.vm.get() === sample.vm &&
            decision.publication === sample.publication && decision.nativeTarget == decision.proposed &&
            decision.normalCount == sample.normalCount && decision.focusCount == sample.focusCount && decision.contentHeight == sample.contentHeight &&
            exactTarget(sample, decision.nativeTarget) && sample.own == (sample.rootP - decision.nativeTarget).toInt()
        val detail = "trigger=$event owner=${System.identityHashCode(sample.vm)} generation=${sample.publication.revision} " +
            "P=${sample.qualified.geometry.nativeOrigin} H=${sample.qualified.geometry.visualTarget} own=${sample.own} " +
            "D=${sample.qualified.restOwn} residual=${NativeMotionPolicy.baselineResidual(sample.qualified, sample.own)} " +
            "range=${sample.qualified.geometry.nativeRange} normals=${sample.normalCount} focus=${sample.focusCount} " +
            "nativeTarget=$nativeTarget predictedNativeOwn=${nativeTarget?.let { sample.rootP - it }} topOS=${sample.topOS} restConfirmed=$restConfirmed nativeRestConfirmed=$nativeRestConfirmed"
        if (lastBaseline != detail) { lastBaseline = detail; report("event=baseline $detail") }
    }

    private fun adapt(refactor: Any, input: Any, original: Any?, source: String): Any? {
        observeState(refactor, source, input, original)
        fun reject(reason: String): Any? { report("event=decision source=$source outcome=host reason=$reason native=$original"); return original }
        if (closed || disableScroll) return reject("closed-disabled")
        val target = (original as? Number)?.toFloat() ?: return reject("non-numeric-target")
        if (!target.isFinite() || target == Float.MAX_VALUE) return reject("sentinel-target")
        val event = (access.field(input, "stackShowEvent") as Enum<*>).name
        val handsUp = event == "HANDS_UP"
        if (handsUp && access.field(input, "isNumberState") == true) return reject("number-intent")
        val selected = sample(refactor, handsUp, listSource = true) ?: return reject("sample-rejected-see-host-reason")
        if (access.field(input, "isNotifEmpty") == true) return reject("empty")
        if (!matchingInfo(selected, input)) return reject("info-mismatch")
        // The LIST class itself has legal NUMBER fallback branches. Authenticate the
        // returned endpoint against the unchanged host classifier before lifting it.
        if (!listEndpoint(selected, input, target)) return reject("native-endpoint-not-list")
        baseline(selected, source, target)
        val proposed = minOf(target, selected.rootH) // retain native higher browse targets
        val again = sample(refactor, handsUp, listSource = true)
        if (again == null) return reject("recheck-sample")
        if (!same(selected, again)) return reject("recheck-geometry")
        if (!matchingInfo(again, input)) return reject("recheck-info")
        if (!exactTarget(selected, proposed)) return reject("proposed-outside-range-or-fractional")
        if (!listEndpoint(again, input, proposed)) return reject("proposed-endpoint-not-list")
        if (proposed != target) report("event=target source=$source eventType=$event native=$target target=$proposed P=${selected.qualified.geometry.nativeOrigin} H=${selected.qualified.geometry.visualTarget} D=${selected.qualified.restOwn}")
        report("event=decision source=$source outcome=${if (proposed == target) "unchanged" else "adapted"} native=$target proposed=$proposed")
        lastDecision = Decision(WeakReference(selected.vm), selected.publication, target, proposed,
            selected.normalCount, selected.focusCount, selected.contentHeight)
        return proposed
    }

    private fun matchingInfo(sample: Sample, input: Any): Boolean {
        val current = access.value(access.call(sample.vm, "getOnUpdateChildSampleStackInfo"))
        return integer(input, "normalNotifCount") == sample.normalCount && integer(input, "focusNotifCount") == sample.focusCount &&
            listOf("normalNotifsHeight", "focusNotifsHeight", "firstNormalNotifHeight").all { access.number(input, it) == access.number(current, it) } &&
            access.number(input, "notifsHeight") == sample.contentHeight && access.number(input, "notificationBottomOnKeyguard") == sample.publication.bottom &&
            access.number(input, "scrimTopPadding") == (access.call(requireNotNull(sample.publication.refactor.get()), "getScrimTopPadding") as Number).toFloat()
    }

    private fun listEndpoint(sample: Sample, input: Any, rootTarget: Float): Boolean {
        val content = access.value(access.call(sample.vm, "getOnUpdateChildSampleStackInfo"))
        val threshold = (sample.vm.javaClass.getMethod("getNumStateHeightThreshold", content.javaClass).invoke(sample.vm, content) as Number).toFloat()
        val stackHeight = (sample.vm.javaClass.getMethod("stackingStateHeight\$default", sample.vm.javaClass).invoke(null, sample.vm) as Number).toFloat()
        val available = ((access.number(input, "notificationBottomOnKeyguard") - rootTarget) - access.number(input, "scrimTopPadding")) - access.number(input, "focusNotifsHeight")
        return NativeMotionPolicy.isListEndpoint(available, threshold, stackHeight, sample.normalCount,
            access.number(input, "normalNotifsHeight"), access.number(input, "firstNormalNotifHeight"))
    }
}
