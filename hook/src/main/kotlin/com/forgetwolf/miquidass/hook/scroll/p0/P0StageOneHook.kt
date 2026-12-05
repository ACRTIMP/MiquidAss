package com.forgetwolf.miquidass.hook.scroll.p0

import android.view.View
import android.view.ViewGroup
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.diagnostics.P0Diagnostics
import com.forgetwolf.miquidass.hook.diagnostics.P0Fingerprint
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.placement.Hyper3PlacementHook
import java.lang.ref.WeakReference
import java.util.IdentityHashMap

/** Diagnostic experiment: serves only A. Never changes Flow storage, content height or W. */
internal class P0StageOneHook(
    private val engine: BaseHook,
    private val resolve: (Any) -> Hyper3PlacementHook.P0Scope?,
    private val disableScroll: Boolean,
    private val topDown: Boolean,
    private val diagnosticStage: Int = 1,
) {
    private val access = HostAccess()
    private val diag = P0Diagnostics(diagnosticStage)
    private var nextSession = 0L
    private var nextRound = 0L
    private var nextSsa = 0L
    private val owners = IdentityHashMap<Any, State>()
    private val reads = ThreadLocal<Frame?>()
    private val ssaParents = ThreadLocal.withInitial { mutableListOf<Frame?>() }
    private val budgets = ThreadLocal<Budget?>()
    private val keyIds = mutableMapOf<String, Int>()
    private val frameworkCaches = ThreadLocal.withInitial { IdentityHashMap<ClassLoader?, P0FrameworkFrames>() }

    private class State(val id: Long, val token: Any, val stack: ViewGroup) {
        val gate = P0Gate()
        val misses = P0MissTracker()
        var budgetRound: Long? = null
        var last = emptyList<WeakReference<View>>()
        var active = false
        var lastSsa: Long? = null
        var capturedAcceptedCaller = false
        var capturedRejectedCaller = false
        val rowSignatures = java.util.WeakHashMap<View, String>()
    }
    private class Budget(val state: State?, val round: Long, val parent: Budget?, val eligible: Boolean)
    private class Frame(
        val state: State, val algorithm: Any, val ambient: Any, val delegate: Any,
        val expected: List<Any>, val before: Map<View, Row>, val id: Long,
        val parent: Frame?, val eligible: Boolean, var skip: String, val v: Int,
    ) {
        var serving = false
        var receiverMatched = false
        var callsSeen = 0
        var receiverMatchedCount = 0
        var ssaCallerCount = 0
        var ssaCallerServed = 0
        var mismatchedSsaCallers = 0
        var mismatchChecks = 0
        var rejectedFrame: StackTraceElement? = null
        var rejectedReason: String? = null
        var firstSsaReceiverId: Int? = null
        var actualChainClass: String? = null
        var verifiedChainClasses = emptySet<String>()
        var rawCallerFrame: StackTraceElement? = null
        var selectedHostFrame: StackTraceElement? = null
        var callerSampleReceiverMatched = false
        var bridgeFilteredCount = 0
        var frameworkFrames: P0FrameworkFrames? = null
        var callerDecisionReason = "unobserved"
        var getterTrampolineFrame: StackTraceElement? = null
        val callerSamples = mutableListOf<String>()
        var guardBusy = false
        var guardReentryCount = 0
        var served = 0
        var rejectedCallers = 0
        var firstA: Int? = null
        var lastA: Int? = null
        var firstServedHostLine: Int? = null
        val servedHostLines = linkedMapOf<Int, Int>()
        var readNanos = 0L
        var cleanupFailed = false
        var finalRows: List<Any> = emptyList()
    }
    private data class Row(val hidden: Any?, val shelf: Any?, val signature: String)

    private fun state(stack: ViewGroup): State? {
        val scope = resolve(stack) ?: return null
        val old = owners[stack]
        if (old?.token === scope.session) return old
        if (old != null) {
            old.gate.fail("owner_changed")
            if (!cleanup(old, emptyList(), true)) return null
            record(old, "p0.gate", "component=A result=skipped action=disable reason=owner_changed eligible=false", force = true)
        }
        return State(++nextSession, scope.session, stack).also { owners[stack] = it }
    }
    /** Stage2 reads only the existing A gate and current NSSL preflight. No A state mutation. */
    data class ContentReadiness(val sessionId: Long, val token: Any, val round: Long?, val ssa: Long?, val readiness: String)
    /** Existing state only; deliberately does not call resolve/eligible or mutate a gate. */
    fun diagnosticFields(stack: ViewGroup): Map<String, String> {
        val s = owners[stack]
        return mapOf("aOwner" to if (s == null) "missing" else "present",
            "aSessionToken" to (s?.token?.let { System.identityHashCode(it).toString() } ?: "unknown"),
            "aGateEnabled" to (s?.gate?.enabled?.toString() ?: "unknown"),
            "aGateReason" to (s?.gate?.reason ?: if (s == null) "unknown" else "none"),
            "aGatePending" to (s?.gate?.recoveryPending?.toString() ?: "unknown"),
            "scrollDisabled" to disableScroll.toString(), "topDown" to topDown.toString(),
            "aPreflightRowsNow" to value { rows(stack, access.nullableField(access.field(stack, "mAmbientState"), "mShelf")).size })
    }
    fun contentReadiness(stack: ViewGroup): ContentReadiness? {
        val s = owners[stack] ?: return null
        val scope = resolve(stack) ?: return null
        if (scope.session !== s.token) return null
        val ready = eligible(s) && rows(stack, access.nullableField(access.field(stack, "mAmbientState"), "mShelf")).isNotEmpty()
        // No retained full View list: conservatively report preflight, never borrow old servedCount.
        return ContentReadiness(s.id, s.token, budgets.get()?.takeIf { it.state === s }?.round, s.lastSsa,
            if (ready) "preflight" else "unready")
    }

    private fun hostS(stack: Any): Boolean {
        val calculator = access.field(stack, "mNotificationStackSizeCalculator")
        val injector = access.field(calculator, "notificationStackSizeCalculatorInjector")
        return access.field(access.lazy(access.field(injector, "keyguardNotifRepository")), "isScrollingEnabledOnKeyguard") == true
    }
    private fun eligible(s: State): Boolean = !disableScroll && s.gate.enabled &&
        resolve(s.stack)?.let { it.session === s.token && it.eligible } == true && hostS(s.stack)

    private fun rows(stack: ViewGroup, shelf: Any?): List<Any> = (0 until stack.childCount)
        .map { stack.getChildAt(it) }.filter { it.visibility != View.GONE && it !== shelf }

    private fun row(view: View): Row {
        val vs = access.call(view, "getViewState")
        val injector = access.call(view, "getInjector")
        val hidden = access.field(vs, "hidden")
        val shelf = access.field(vs, "inShelf")
        return Row(hidden, shelf, "visibility=${view.visibility} hidden=$hidden inShelf=$shelf " +
            "y=${access.field(vs, "mYTranslation")} height=${access.field(vs, "height")} " +
            "isLastNotif=${access.field(injector, "isLastNotif")} " +
            "isLastFocusNotif=${access.field(injector, "isLastFocusNotif")} layoutIndex=${access.field(injector, "layoutIndex")}")
    }
    private fun snapshot(items: List<Any>): Map<View, Row> = buildMap {
        items.filterIsInstance<View>().forEach { view -> runCatching { row(view) }.getOrNull()?.let { put(view, it) } }
    }
    private fun link(s: State, frame: Frame? = null, round: Long? = s.budgetRound): P0Diagnostics.Link =
        P0Diagnostics.Link(s.id, round, frame?.id, generateSequence(frame) { it.parent }.count().coerceAtLeast(1), System.identityHashCode(s.stack))

    private fun record(s: State, event: String, detail: String, frame: Frame? = null, force: Boolean = false) =
        diag.record(event, link(s, frame), detail, force)

    private fun value(block: () -> Any?): String = try { block()?.toString() ?: "unknown" }
        catch (_: Exception) { "unknown" } catch (_: LinkageError) { "unknown" }

    private fun cleanup(s: State, current: List<Any>, exit: Boolean): Boolean {
        var attempted = 0
        var cleared = 0
        var failed = 0
        val causes = mutableSetOf<String>()
        s.last.mapNotNull { it.get() }.forEach { view ->
            if (exit || current.none { it === view }) {
                attempted++
                causes += when {
                    exit -> "exit"
                    view.parent !== s.stack -> "removed"
                    view.visibility == View.GONE -> "gone"
                    else -> "shrink"
                }
                try {
                    val injector = access.call(view, "getInjector")
                    val changed = access.field(injector, "isLastNotif") == true || access.field(injector, "isLastFocusNotif") == true
                    access.setField(injector, "isLastNotif", false)
                    access.setField(injector, "isLastFocusNotif", false)
                    // HostAccess.call is for non-null getters, not void methods.
                    if (changed) injector.javaClass.getMethod("scheduleUpdateProperties").invoke(injector)
                    cleared++
                    record(s, "p0.row", "rowId=${System.identityHashCode(view)} keyId=unknown index=unknown phase=cleanup ${row(view).signature}")
                } catch (_: Exception) { failed++ } catch (_: LinkageError) { failed++ }
            }
        }
        // Retain failed references for the next legitimate host pass; no recursive update.
        if (failed == 0) s.last = emptyList()
        record(s, "p0.cleanup", "cleanupAttempted=$attempted clearedRows=$cleared failedRows=$failed cause=${causes.joinToString("+").ifEmpty { "none" }}")
        return failed == 0
    }

    private fun fail(s: State, reason: String, frame: Frame? = null) {
        val first = s.gate.enabled
        s.gate.fail(reason)
        if (first) {
            record(s, "p0.gate", "component=A result=error action=disable reason=$reason eligible=false retry=restart_systemui", frame, true)
            record(s, "p0.rollback", "component=A fullRestore=false phase=disable_new cause=$reason observed=false recoveryRound=unknown", frame, true)
            record(s, "p0.rollback", "component=A fullRestore=false phase=restore_pending cause=$reason observed=false recoveryRound=unknown " +
                "restoredIntrinsic=unknown restoredContent=unknown restoredAmbientContent=unknown restoredScrollRange=unknown", frame, true)
        }
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        val nssl = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
        val ssa = loader.loadClass(P0ReadPolicy.SSA)
        val ambientType = loader.loadClass("com.android.systemui.statusbar.notification.stack.AmbientState")
        val calculator = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackSizeCalculator")
        val flow = loader.loadClass("kotlinx.coroutines.flow.StateFlowImpl")
        val intType = Int::class.javaPrimitiveType!!
        val floatType = Float::class.javaPrimitiveType!!
        // Exact contracts, validated before any hook is installed.
        val reset = ssa.getDeclaredMethod("resetViewStates", ambientType, intType)
        val update = nssl.getDeclaredMethod("updateContentHeight")
        val compute = calculator.getDeclaredMethod("computeHeight", nssl, intType, floatType)
        val getValue = flow.getDeclaredMethod("getValue")
        listOf("mHostView", "mTempAlgorithmState").forEach { ssa.getDeclaredField(it) }
        ambientType.getDeclaredField("maxAllowedNotifications")
        return engine.transaction("p0.stage1") {
            observe(update, "budget-observe") { chain, phase ->
                if (phase == "before") {
                    val parent = budgets.get()
                    // Install a sentinel before any reflection so failed setup still pairs correctly.
                    budgets.set(Budget(null, ++nextRound, parent, false))
                    val stack = chain.thisObject as ViewGroup
                    val s = state(stack)
                    val allowed = s != null && parent == null && eligible(s)
                    val b = Budget(s, nextRound, parent, allowed)
                    budgets.set(b)
                    if (s != null) {
                        if (!allowed) s.budgetRound = null
                        val ambient = access.field(stack, "mAmbientState")
                        val shelf = access.nullableField(ambient, "mShelf")
                        diag.record("p0.begin", link(s, round = b.round), "vCount=${access.field(stack, "mMaxDisplayedNotifications")} vHeight=unknown " +
                            "eligible=$allowed skipReason=${if (allowed) "none" else "inactive_or_reentry"} contextKind=updateContentHeight " +
                            "childCount=${stack.childCount} goneCount=${(0 until stack.childCount).count { stack.getChildAt(it).visibility == View.GONE }} " +
                            "shelfPresent=${shelf != null} shelfShow=${value { shelf?.let { access.field(it, "mShowNotificationShelf") } }} " +
                            "keyguard=${access.field(ambient, "mStatusBarState") == 1} statusBarState=${access.field(ambient, "mStatusBarState")} " +
                            "topDown=$topDown hostS=${hostS(stack)} style=unknown styleSource=unobserved disableScroll=$disableScroll " +
                            "maxLayoutHeight=${access.field(stack, "mMaxLayoutHeight")} windowHeight=${stack.height}")
                    }
                } else {
                    val b = budgets.get()
                    try {
                        b?.state?.let { s ->
                            if (phase == "after" && b.eligible) s.budgetRound = b.round
                            diag.record("p0.exit", link(s, round = b.round), "gateEnabled=${s.gate.enabled} gateReason=${s.gate.reason ?: "none"} lastASsaCallId=${s.lastSsa ?: "unknown"} " +
                                "completed=${phase == "after"} finalMax=${value { access.field(s.stack, "mMaxDisplayedNotifications") }} " +
                                "finalIntrinsic=${value { access.field(s.stack, "mIntrinsicContentHeight") }} finalContent=${value { access.field(s.stack, "mContentHeight") }} " +
                                "finalScrollRange=${value { access.call(s.stack, "getScrollRange") }} finalStackEnd=${value { access.field(access.field(s.stack, "mAmbientState"), "mStackEndHeight") }}")
                        }
                    } finally { budgets.set(b?.parent) }
                }
            }
            after(compute, "visible-observe") { chain, original ->
                // Observation only, including no additional Sequence traversal or publication.
                val b = budgets.get()
                b?.state?.takeIf { it.stack === chain.getArg(0) }?.let { s ->
                    diag.record("p0.compute.v", link(s, round = b.round), "observer=A_baseline limit=${chain.getArg(1)} originalVHeight=$original " +
                        "callSite=unverified baselineVerified=false scrim=unknown seqItemCount=unknown isShowableCount=unknown saveSpace=${value { access.field(requireNotNull(chain.thisObject), "saveSpaceOnLockscreen") }} shelfHeight=${chain.getArg(2)}")
                }
                original
            }
            observe(reset, "ssa-context") { chain, phase ->
                if (phase == "before") {
                    val parent = reads.get()
                    requireNotNull(ssaParents.get()).add(parent)
                    reads.set(null)
                    val algorithm = requireNotNull(chain.thisObject)
                    val stack = access.field(algorithm, "mHostView") as ViewGroup
                    val s = state(stack)
                    if (s == null) {
                        // Do not inherit a different owner's active read context.
                        reads.set(null)
                        // Unknown owners cannot nest into a currently adapted owner safely.
                        parent?.let { it.serving = false; fail(it.state, "unknown_owner_reentry", it) }
                    } else {
                        val ambient = requireNotNull(chain.getArg(0))
                        val expected = rows(stack, access.nullableField(ambient, "mShelf"))
                        val delegate = access.field(access.field(ambient, "maxAllowedNotifications"), "\$\$delegate_0")
                        val allowed = parent == null && eligible(s)
                        val frame = Frame(s, algorithm, ambient, delegate, expected, snapshot(expected), ++nextSsa,
                            parent, allowed, if (allowed) "none" else "inactive_or_reentry", (access.field(stack, "mMaxDisplayedNotifications") as Number).toInt())
                        reads.set(frame)
                        if (parent != null) { parent.serving = false; fail(parent.state, "ssa_reentry", parent) }
                        try {
                            check(delegate.javaClass == flow) { "Unexpected Flow implementation" }
                            frame.cleanupFailed = !cleanup(s, expected, !allowed)
                            if (frame.cleanupFailed) fail(s, "cleanup_failed", frame)
                            frame.serving = allowed && s.gate.enabled && expected.isNotEmpty()
                        } catch (_: Exception) { fail(s, "preflight_failed", frame) }
                        catch (_: LinkageError) { fail(s, "preflight_linkage", frame) }
                    }
                } else {
                    val frame = reads.get()
                    try { if (frame != null) finish(frame, phase == "after") }
                    finally {
                        val parents = requireNotNull(ssaParents.get())
                        reads.set(if (parents.isNotEmpty()) parents.removeAt(parents.lastIndex) else null)
                    }
                }
            }
            after(getValue, "scoped-read") { chain, original ->
                val frame = reads.get()
                // Global hot path remains TLS first. All counters are per-call, no logs/locks.
                if (frame == null) original else {
                    frame.callsSeen++
                    val matched = chain.thisObject === frame.delegate
                    if (matched) { frame.receiverMatched = true; frame.receiverMatchedCount++ }
                    if (frame.guardBusy) { frame.guardReentryCount++; return@after original }
                    // Sample at most 8 non-target callers per eligible SSA. Target reads still
                    // require their direct-caller guard; non-target reads are never replaced.
                    val sampleMismatch = !matched && frame.serving && frame.eligible && frame.mismatchChecks < 8
                    if (sampleMismatch) frame.mismatchChecks++
                    if (!frame.serving || (!matched && !sampleMismatch)) return@after original
                    val start = System.nanoTime()
                    frame.guardBusy = true
                    try {
                        val chainClass = chain.javaClass
                        if (frame.actualChainClass != chainClass.name || frame.frameworkFrames?.loader !== chainClass.classLoader) {
                            frame.actualChainClass = chainClass.name
                            frame.verifiedChainClasses = P0ReadPolicy.chainHierarchy(chainClass)
                            val frameworkLoader = chainClass.classLoader
                            frame.frameworkFrames = requireNotNull(frameworkCaches.get()).getOrPut(frameworkLoader) {
                                P0FrameworkFrames(frameworkLoader, ssa.classLoader, this@P0StageOneHook.javaClass.classLoader)
                            }
                        }
                        val trace = Thread.currentThread().stackTrace
                        val raw = P0ReadPolicy.firstCallerFrame(trace)
                        val decision = P0ReadPolicy.callerDecision(trace, frame.verifiedChainClasses, frame.frameworkFrames)
                        val candidate = decision.blocker ?: decision.host
                        val selectedHost = decision.host
                        val direct = decision.direct
                        if (matched || frame.rawCallerFrame == null) {
                            frame.rawCallerFrame = raw
                            frame.selectedHostFrame = selectedHost
                            frame.callerSampleReceiverMatched = matched
                            frame.callerDecisionReason = decision.reason
                            frame.getterTrampolineFrame = decision.getterTrampolineFrame
                        }
                        // Capture at most one accepted + one rejected TARGET read per session.
                        // Formatting is buffered; Log is only emitted after SSA, never in getValue.
                        val captureCaller = matched && if (direct) !frame.state.capturedAcceptedCaller else !frame.state.capturedRejectedCaller
                        if (captureCaller) {
                            if (direct) frame.state.capturedAcceptedCaller = true else frame.state.capturedRejectedCaller = true
                            frame.callerSamples += "receiverMatched=true direct=$direct callerDecisionReason=${decision.reason} " +
                                "leadingRuntimeSkipped=0 getterTrampolineSkipped=${decision.getterTrampolineSkipped} " +
                                "getterTrampolineFrame=${P0ReadPolicy.frameSummary(decision.getterTrampolineFrame)} " + P0ReadPolicy.callerTrace(trace)
                        }
                        if (raw != candidate) frame.bridgeFilteredCount++
                        if (direct) {
                            frame.ssaCallerCount++
                            frame.firstSsaReceiverId = frame.firstSsaReceiverId ?: System.identityHashCode(chain.thisObject)
                        }
                        // A custom loader may execute callbacks while resolving (without class
                        // initialization). Respect a gate/context invalidated by such reentry.
                        if (!frame.serving || !frame.state.gate.enabled) {
                            original
                        } else if (!matched) {
                            if (direct) frame.mismatchedSsaCallers++
                            if (frame.rejectedReason == null) { frame.rejectedFrame = candidate; frame.rejectedReason = "receiver" }
                            original
                        } else if (!direct) {
                            frame.rejectedCallers++
                            frame.rejectedFrame = candidate
                            frame.rejectedReason = "caller"
                            original
                        } else {
                            val actual = access.field(access.field(frame.algorithm, "mTempAlgorithmState"), "visibleChildren") as List<*>
                            @Suppress("UNCHECKED_CAST")
                            val bound = P0ReadPolicy.indexBound(actual as List<Any>, frame.expected)
                            if (bound == null) {
                                frame.serving = false
                                frame.skip = "collection_not_ready_or_changed"
                                frame.rejectedFrame = candidate
                                frame.rejectedReason = "collection"
                                // Defer logging/gate transition until outside this hot getter.
                                original
                            } else {
                                frame.firstA = frame.firstA ?: bound
                                frame.lastA = bound
                                val line = candidate?.lineNumber ?: -1
                                if (frame.served == 0) frame.firstServedHostLine = line.takeIf { it > 0 }
                                if (frame.servedHostLines.size < 8 || frame.servedHostLines.containsKey(line)) {
                                    frame.servedHostLines[line] = (frame.servedHostLines[line] ?: 0) + 1
                                }
                                frame.served++
                                frame.ssaCallerServed++
                                bound
                            }
                        }
                    } catch (_: Exception) { frame.serving = false; frame.skip = "read_failed"; original }
                    catch (_: LinkageError) { frame.serving = false; frame.skip = "read_linkage"; original }
                    finally { frame.readNanos += System.nanoTime() - start; frame.guardBusy = false }
                }
            }
        }?.let { handles ->
            engine.log("p0 stage=$diagnosticStage diagRevision=${if (diagnosticStage == 2) 1 else 7} callerRevision=7 enabledComponents=A installed=true component=A F=external_or_reserved W=reserved callerGuard=verified_framework_then_adjacent_getter_trampoline_then_host deviceVerification=pending")
            AutoCloseable { handles.close(); reads.remove(); ssaParents.remove(); budgets.remove(); frameworkCaches.remove(); owners.clear(); keyIds.clear() }
        }
    }

    private fun finish(f: Frame, completed: Boolean) {
        f.serving = false // Diagnostics and property notifications never see an A read scope.
        val s = f.state
        s.lastSsa = f.id
        if (!completed) fail(s, "ssa_throw", f)
        val actual = access.field(access.field(f.algorithm, "mTempAlgorithmState"), "visibleChildren") as List<*>
        f.finalRows = actual.filterNotNull()
        val emptyPass = f.expected.isEmpty() || actual.isEmpty()
        val collectionReady = f.skip != "collection_not_ready_or_changed"
        val stopForMiss = s.gate.enabled && s.misses.observe(f.eligible && completed, emptyPass, f.served, collectionReady)
        if (f.eligible && completed && s.gate.enabled) {
            when {
                f.skip == "read_failed" || f.skip == "read_linkage" -> fail(s, f.skip, f)
                f.served > 0 && (!collectionReady || emptyPass) -> fail(s, "collection_changed_after_serving", f)
                emptyPass -> f.skip = "empty_pass"
                !collectionReady -> f.skip = "collection_not_ready_retry"
                stopForMiss -> fail(s, "no_direct_read_hit", f)
                f.served == 0 -> f.skip = "no_direct_read_hit_retry"
            }
        }
        val after = snapshot(f.finalRows)
        val marked = after.keys.filter { view ->
            val injector = access.call(view, "getInjector")
            access.field(injector, "isLastNotif") == true || access.field(injector, "isLastFocusNotif") == true
        }
        if (f.eligible && f.served > 0) { s.last = marked.map(::WeakReference); s.active = true }
        val changes = after.filter { (view, row) -> s.rowSignatures[view] != P0Fingerprint.structuralRow(row.signature) }
        changes.entries.take(8).forEach { (view, row) ->
            val keyId = value {
                val entry = access.call(view, "getEntry")
                val key = access.field(entry, "key") as String
                if (keyIds.size < 1024 || keyIds.containsKey(key)) keyIds.getOrPut(key) { keyIds.size + 1 } else "unknown"
            }
            record(s, "p0.row", "rowId=${System.identityHashCode(view)} keyId=$keyId index=${actual.indexOf(view)} phase=ssa_after ${row.signature}", f)
            s.rowSignatures[view] = P0Fingerprint.structuralRow(row.signature)
        }
        val interactor = try { access.lazy(access.field(access.field(f.algorithm, "mInjector"), "notifStackingInteractor")) }
            catch (_: Exception) { null } catch (_: LinkageError) { null }
        // Scalar read failures remain unknown; they do not affect the A gate.
        val rejected = f.rejectedFrame?.let { "${it.className}.${it.methodName}:${it.lineNumber}" } ?: "unknown"
        val rawCaller = f.rawCallerFrame?.let { "${it.className}.${it.methodName}:${it.lineNumber}" } ?: "unknown"
        val selectedHost = f.selectedHostFrame?.let { "${it.className}.${it.methodName}:${it.lineNumber}" } ?: "unknown"
        f.callerSamples.forEach { record(s, "p0.caller", it, f, force = true) }
        record(s, "p0.a", "scopeEntered=true eligible=${f.eligible} emptyPass=$emptyPass expectedSize=${f.expected.size} " +
            "getValueCallsSeen=${f.callsSeen} receiverMatched=${f.receiverMatched} receiverMatchedCount=${f.receiverMatchedCount} " +
            "ssaCallerCount=${f.ssaCallerCount} ssaCallerServed=${f.ssaCallerServed} mismatchedSsaCallerCount=${f.mismatchedSsaCallers} " +
            "receiverMismatchChecks=${f.mismatchChecks} receiverMismatchCheckLimit=8 " +
            "expectedReceiverId=${System.identityHashCode(f.delegate)} firstSsaReceiverId=${f.firstSsaReceiverId ?: "unknown"} " +
            "callerPolicy=verified_framework_then_adjacent_getter_trampoline_then_host actualChainClass=${f.actualChainClass ?: "unknown"} " +
            "verifiedChainClasses=${f.verifiedChainClasses.sorted().joinToString(",").ifEmpty { "unknown" }} " +
            "rawCallerFrame=$rawCaller selectedHostFrame=$selectedHost callerSampleReceiverMatched=${f.callerSampleReceiverMatched} bridgeFilteredCount=${f.bridgeFilteredCount} " +
            "callerDecisionReason=${f.callerDecisionReason} leadingRuntimeSkipped=0 getterTrampolineSkipped=${f.getterTrampolineFrame != null} " +
            "getterTrampolineFrame=${P0ReadPolicy.frameSummary(f.getterTrampolineFrame)} frameworkLoaderId=${f.frameworkFrames?.loader?.let(System::identityHashCode) ?: "unknown"} " +
            "hostLoaderId=${f.frameworkFrames?.hostLoader?.let(System::identityHashCode) ?: "unknown"} moduleLoaderId=${f.frameworkFrames?.moduleLoader?.let(System::identityHashCode) ?: "unknown"} " +
            "frameworkLoaderIsolated=${f.frameworkFrames?.isolated ?: "unknown"} frameworkCacheSize=${f.frameworkFrames?.cacheSize ?: "unknown"} " +
            "frameworkResolveAttempts=${f.frameworkFrames?.resolutionAttempts ?: "unknown"} frameworkCacheHits=${f.frameworkFrames?.cacheHits ?: "unknown"} " +
            "verifiedFrameworkFrames=${f.frameworkFrames?.ownedNames()?.sorted()?.joinToString(",")?.ifEmpty { "none" } ?: "unknown"} guardReentryCount=${f.guardReentryCount} " +
            "rejectedHostFrame=$rejected rejectedReason=${f.rejectedReason ?: "none"} servedCount=${f.served} missCount=${s.misses.count} missLimit=3 " +
            "skipReason=${if (!s.gate.enabled) s.gate.reason else f.skip} vCount=${f.v} aValue=${f.lastA ?: "unknown"} " +
            "firstA=${f.firstA ?: "unknown"} finalCollectionSize=${actual.size} takeSize=${if (f.served > 0) actual.size else "unknown"} takeSizeSource=derived " +
            "beforeSource=previous_view_state hiddenBefore=${f.before.values.count { it.hidden == true }} hiddenAfter=${after.values.count { it.hidden == true }} " +
            "inShelfBefore=${f.before.values.count { it.shelf == true }} inShelfAfter=${after.values.count { it.shelf == true }} " +
            "visibleNotifCount=${value { interactor?.let { access.field(it, "visibleNotifCount") } }} " +
            "focusNotifCount=${value { interactor?.let { access.field(it, "focusNotifCount") } }} expansionChanging=${value { access.field(f.ambient, "mExpansionChanging") }} " +
            "lastVisibleRowId=${after.entries.lastOrNull { it.value.hidden == false }?.key?.let(System::identityHashCode) ?: "unknown"} " +
            "firstHiddenRowId=${after.entries.firstOrNull { it.value.hidden == true }?.key?.let(System::identityHashCode) ?: "unknown"} " +
            "changedTotal=${changes.size} truncated=${(changes.size - 8).coerceAtLeast(0)} changeKind=structural rejectedCallerCount=${f.rejectedCallers} " +
            "firstServedHostLine=${f.firstServedHostLine ?: "unknown"} servedHostLines=${f.servedHostLines.entries.joinToString(",") { "${it.key}:${it.value}" }.ifEmpty { "unknown" }} " +
            "readSiteSource=runtime_stack_line firstServedStage=unknown takeReadVerified=unknown " +
            "guardNanos=${f.readNanos} completed=$completed throw=${!completed}", f)
        if (!f.eligible && completed && s.gate.recoveryPending && !f.cleanupFailed) {
            s.gate.recovered()
            record(s, "p0.rollback", "component=A fullRestore=false phase=restored cause=host_ssa_pass observed=true recoveryRound=${s.budgetRound ?: "unknown"} " +
                "scope=A_state_only servedCount=${f.served} restoredIntrinsic=unknown restoredContent=unknown restoredAmbientContent=unknown restoredScrollRange=unknown", f, true)
        }
        if (!f.eligible && s.active) { s.active = false; record(s, "p0.gate", "component=A result=skipped action=disable reason=scope_exit eligible=false", f) }
        if (s.gate.enabled) {
            record(s, "p0.gate", "component=A result=${when { f.served > 0 -> "partial"; f.skip == "no_direct_read_hit_retry" -> "miss"; else -> "skipped" }} " +
                "action=${if (f.served > 0) "enable" else "none"} " +
                "reason=${if (f.served > 0) "read_hit_visibility_requires_device_review" else f.skip} eligible=${f.eligible} missCount=${s.misses.count} missLimit=3", f)
        }
        record(s, "p0.gate", "component=group result=${if (s.gate.enabled) "partial" else "error"} action=none reason=stage1_experiment_F_W_reserved eligible=${f.eligible}", f)
    }
}
