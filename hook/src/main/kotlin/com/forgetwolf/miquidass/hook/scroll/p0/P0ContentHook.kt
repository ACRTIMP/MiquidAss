package com.forgetwolf.miquidass.hook.scroll.p0

import android.os.Looper
import android.view.ViewGroup
import android.view.MotionEvent
import com.forgetwolf.miquidass.hook.diagnostics.P0Diagnostics
import com.forgetwolf.miquidass.hook.diagnostics.P0MismatchTrace
import com.forgetwolf.miquidass.hook.diagnostics.P0HeightInputTrace
import com.forgetwolf.miquidass.hook.diagnostics.P0FirstDragTrace
import com.forgetwolf.miquidass.hook.BuildConfig
import com.forgetwolf.miquidass.hook.engine.BaseHook
import io.github.libxposed.api.XposedInterface
import java.util.IdentityHashMap
import java.util.WeakHashMap

/** Shared content experiment: stage2 A+F/probe; stage3 A+F with scoped original-V windows. */
internal class P0ContentHook(private val engine: BaseHook, private val a: P0StageOneHook, private val stage: Int = 2,
    private val ownerDiagnostics: (Any) -> Map<String, String> = { emptyMap() }) {
    private lateinit var host: P0ContentHost
    private lateinit var geometry: P0ContentGeometry
    private val diag = P0Diagnostics(stage)
    private val windowEnabled = stage == 3
    private val updates = ThreadLocal<Update?>()
    private val probes = ThreadLocal<Probe?>()
    private class Touch(val owner: Int, val action: Int, val parent: Touch?)
    private val touches = ThreadLocal<Touch?>()
    private val frameworkCaches = ThreadLocal.withInitial { IdentityHashMap<ClassLoader?, P0FrameworkFrames>() }
    private val states = WeakHashMap<ViewGroup, State>()
    private var nextUpdate = 0L
    private var nextProbe = 0L
    private var resumeReports = 0
    private var contentReports = 0
    private var errorReports = 0
    private val phaseDiagnostics = P0PhaseDiagnostics()
    private class State(val token: Any) {
        val recovery = P0ContentRecovery()
        val refresh = P0ContentRefresh()
        var refreshResult = P0ContentRefresh.Result.BLOCKED
        var lastContentMode: String? = null
        var probeSamples = 0
        var nativeDragged: Boolean? = null
        val heightTrace by lazy { P0HeightInputTrace() }
        // Session-local proof of the actual getter call path, NOT a height budget.
        // A previously verified session need not bootstrap again after scope suspension.
        var capability = false
        var budget: P0WindowBudget? = null
    }
    private class Update(val stack: ViewGroup, val parent: Update?, val id: Long) {
        var readiness: P0StageOneHook.ContentReadiness? = null
        var state: State? = null
        var snapshot: P0ContentPolicy.Snapshot? = null
        var capabilityAtEntry = false
        var windowBranch = "not_evaluated"
        var probeBranch = "not_observed"
        var lastStackEnd: Long? = null
        var recoveryPendingAtDecision: Boolean? = null
        var interactive: Boolean? = null
        var swipingUp: Boolean? = null
        var flinging: Boolean? = null
        var flingRequired: Boolean? = null
        var inputIssue: String? = null
        var before: Map<String, String>? = null
        var skip = "none"
        var computes = 0; var completedComputes = 0; var throwingComputes = 0; var direct = 0; var nested = 0; var rejected = 0
        var invalidated = false
        var computeDepth = 0; var collecting = false; var consumed = false; var applied = false
        var originalV: Float? = null; var originalIntrinsic: Float? = null; var expectedContent: Int? = null
        var scrim: Int? = null; var fHeight: Float? = null
        var wReads = 0; var wApplied = 0; var wMiss = false
        var frozenEnd: Float? = null
        var frozenMode: P0FrozenWindow.Mode? = null
        var frozenVerified = false
        var contentVerified = false
        var noOpVerified = false
        var noOpInputsVerified = false
        var noOpWindowVerified = false
        var nativeWindowVerified = false
        var fullSnapshot: P0ContentPolicy.Snapshot? = null
        var windowBudget: P0WindowBudget? = null
        var windowFraction: Float? = null
        var collectionSame: Boolean? = null; var inputsSame: Boolean? = null
        var sequenceCount: Int? = null; var sequenceComplete: Boolean? = null
        var lastItem: P0ContentPolicy.HeightItem? = null; var saveSpace: Boolean? = null
        var peakItem: P0ContentPolicy.HeightItem? = null; var peakIndex = -1; var hugeCount = 0
        var traversalNanos = 0L
        var callerReason = "unobserved"; var callerTrace: Array<StackTraceElement>? = null
        var clampCalls = 0; var clampedY: Int? = null
        var contentNotifications = 0; var notifiedHeight: Int? = null
    }
    private class Compute(val frame: Update?, val nested: Boolean)
    private class Probe(val stack: ViewGroup, val parent: Probe?, val id: Long, val update: Update?, val fraction: Any?) {
        var actualReads = 0; var directReads = 0
        var real: Any? = null; var trace: Array<StackTraceElement>? = null
        var chainType: Class<*>? = null
        var callerVerified = false; var callerReason = "unobserved"
        var captureCaller = false
        var candidate: Float? = null; var entryBranch = "unknown"
        var before = "unknown"
        var applied = false; var miss = "none"; var source = "none"
        var budgetUpdate: Long? = null
        var windowVerified: Boolean? = null
        var capabilityRetained = false
        var inputMismatch = "none"
    }
    private fun mainThread() = Looper.myLooper() === Looper.getMainLooper()
    private fun reportResume(stack: ViewGroup, detail: String, content: Boolean = false): Boolean {
        val count = if (content) contentReports else resumeReports
        val limit = if (content) 24 else 48
        if (count >= limit) return false
        // Bound attempts even if Android logging itself fails.
        if (content) contentReports++ else resumeReports++
        return try {
            android.util.Log.i("MiquidAssP0Resume", "pid=${android.os.Process.myPid()} diagRevision=${P0Diagnostics.revision(stage)} owner=${System.identityHashCode(stack)} $detail")
            if (count + 1 == limit) android.util.Log.i("MiquidAssP0Resume", "event=diag.limit pid=${android.os.Process.myPid()} bucket=${if (content) "content" else "refresh"} capture-limit=$limit")
            true
        } catch (_: Exception) { false } catch (_: LinkageError) { false }
    }
    private fun reportError(error: Throwable, context: String) {
        if (errorReports >= 8) return
        errorReports++
        try { android.util.Log.i("MiquidAssP0Resume", "event=guarded_error context=$context pid=${android.os.Process.myPid()} type=${error.javaClass.simpleName} count=$errorReports limit=8") }
        catch (_: Exception) { } catch (_: LinkageError) { }
    }
    private fun safe(context: String = "auxiliary", block: () -> Unit) {
        try { block() } catch (error: Exception) { reportError(error, context) } catch (error: LinkageError) { reportError(error, context) }
    }
    private fun ready(stack: ViewGroup) = a.contentReadiness(stack)
    private fun state(stack: ViewGroup, r: P0StageOneHook.ContentReadiness): State {
        val old = states[stack]
        if (old?.token === r.token) return old
        return State(r.token).also { new ->
            old?.let { new.recovery.inherit(it.recovery) }
            states[stack] = new
        }
    }
    private fun link(f: Update, stackEnd: Long? = null): P0Diagnostics.Link? = f.readiness?.let {
        // stage2 updateCallId is separate; never borrow the latest A budgetRound.
        P0Diagnostics.Link(it.sessionId, it.round, null, generateSequence(f) { p -> p.parent }.count(),
            System.identityHashCode(f.stack), stackEnd, f.id)
    }
    private fun record(f: Update, event: String, detail: String, force: Boolean = false) {
        val l = link(f) ?: return
        val prefix = "wProbeOnly=${!windowEnabled} ${if (!windowEnabled) "wApplied=false " else ""}$detail"
        if (event == "p0.content" && BuildConfig.P0_TRACE && stage == 3) {
            diag.recordLazy(event, l, prefix) {
                phaseDiagnostics.sample(true, f.skip) {
                    host.phaseFields(f.stack) + a.diagnosticFields(f.stack) + ownerDiagnostics(f.stack) + mapOf(
                        "windowBranchAtEntry" to f.windowBranch, "windowProbeBranch" to f.probeBranch,
                        "branchEvidence" to "entry_conditions_not_execution",
                        "phaseReadinessAtDecision" to (f.readiness?.readiness ?: "unknown"),
                        "decisionSessionToken" to (f.readiness?.token?.let { System.identityHashCode(it).toString() } ?: "unknown"))
                }
            }
        } else diag.record(event, l, prefix, force)
    }
    private fun caller(chain: XposedInterface.Chain, method: String, hooked: String): Pair<P0ContentCaller.Decision, Array<StackTraceElement>> {
        val type = chain.javaClass
        val loader = type.classLoader
        val frames = requireNotNull(frameworkCaches.get()).getOrPut(loader) { P0FrameworkFrames(loader, host.nssl.classLoader, javaClass.classLoader) }
        val trace = Thread.currentThread().stackTrace
        return P0ContentCaller.check(trace, P0ReadPolicy.chainHierarchy(type), frames, method, hooked) to trace
    }
    private fun branch(stack: ViewGroup): String = when {
        host.number(stack, "getQsExpansionFraction") > 0f -> "qs"
        host.invoke(stack, "shouldSkipHeightUpdate") == true -> "skip"
        host.int(stack, "mMaxDisplayedNotifications") == -1 -> "viewport"
        else -> "intrinsic"
    }
    /** Mode alone never grants F: caller also checks A, session, inputs and commit proof. */
    private fun frozenMode(stack: ViewGroup, frame: Update? = null): P0FrozenWindow.Mode? {
        if (host.int(stack, "mMaxDisplayedNotifications") == -1) return null
        val ambient = host.ambient(stack)
        val injector = host.access.field(host.access.field(stack, "mController"), "mNsslControllerInjector")
        val interactive = host.access.field(injector, "isInteractive") == true
        val swiping = host.access.field(ambient, "mIsSwipingUp") == true
        val flinging = host.access.field(ambient, "mIsFlinging") == true
        val required = host.access.field(ambient, "mIsFlingRequiredAfterLockScreenSwipeUp") == true
        frame?.let {
            it.interactive = interactive; it.swipingUp = swiping
            it.flinging = flinging; it.flingRequired = required
        }
        return P0FrozenWindow.mode(interactive, swiping, flinging, required)
    }
    private fun frozenPhaseMatches(f: Update): Boolean {
        val currentBranch = branch(f.stack)
        return currentBranch == "skip" && P0FrozenWindow.phaseMatches(f.frozenMode, frozenMode(f.stack), currentBranch)
    }
    /** Runs before the independent native window pass, not from getters or from an update frame. */
    private fun refreshContent(stack: ViewGroup, source: String = "host_window_event") {
        if (!windowEnabled || updates.get() != null || probes.get() != null) return
        val s = states[stack] ?: return
        if (!s.refresh.requested) return
        val r = ready(stack) ?: return
        if (r.token !== s.token || r.readiness == "unready") return
        val currentBranch = branch(stack)
        if (currentBranch != "intrinsic") {
            if (source == "host_drag_start") reportResume(stack,
                "event=refresh_skip source=$source reason=window_branch branch=$currentBranch activeGesture=${currentBranch == "skip" && frozenMode(stack) == P0FrozenWindow.Mode.GESTURE} pending=${s.refresh.requested}")
            return
        }
        val count = s.refresh.onHostEvent(true) {
            s.refreshResult = P0ContentRefresh.Result.BLOCKED
            host.invoke(stack, "updateContentHeight")
            s.refreshResult
        }
        if (count > 0) reportResume(stack, "event=refresh source=$source attempts=$count pending=${s.refresh.requested} result=${s.refreshResult} ${host.content(stack)}")
        else if (source == "host_drag_start" && s.refresh.requested)
            reportResume(stack, "event=refresh_skip source=$source reason=guarded_or_await_content pending=true")
    }
    private fun contentCommitted(f: Update, intrinsic: Float?, evidenceUpdate: Long?): Boolean = try {
        if (intrinsic == null) false else {
            // Exact NSSL updateContentHeight arithmetic, using current host padding inputs.
            val content = intrinsic + maxOf(host.number(f.stack, "getIntrinsicPadding"),
                host.number(f.stack, "getTopPadding")) + host.int(f.stack, "mBottomPadding")
            content.isFinite() && content >= 0f && content.toDouble() <= Int.MAX_VALUE.toDouble() &&
                P0ContentCommit.verified(f.id, evidenceUpdate, intrinsic, content.toInt(),
                    host.access.number(f.stack, "mIntrinsicContentHeight"), host.int(f.stack, "mContentHeight"),
                    host.int(host.ambient(f.stack), "mContentHeight"), f.notifiedHeight, f.clampCalls, f.contentNotifications)
        }
    } catch (_: Exception) { false } catch (_: LinkageError) { false }
    /** Caller validation is functional on EVERY actual read, independently of diagnostic quota. */
    private fun serveWindow(chain: XposedInterface.Chain, p: Probe, original: Any?): Any? {
        val s = states[p.stack]
        val f = p.update
        fun miss(reason: String, retainCapability: Boolean = false): Any? {
            p.miss = reason
            p.capabilityRetained = retainCapability && s?.capability == true
            if (!p.capabilityRetained) s?.capability = false
            s?.budget = null
            s?.refresh?.request()
            if (f?.applied == true || (f == null && s?.recovery?.dirty == true)) {
                f?.wMiss = true
                s?.recovery?.invalidate(reason)
            }
            return original
        }
        try {
            val (decision, trace) = caller(chain, "updateStackEndHeightAndStackHeight", "getIntrinsicContentHeight")
            p.callerVerified = decision.direct; p.callerReason = decision.reason
            if (p.captureCaller && p.trace == null) {
                p.trace = trace; p.chainType = chain.javaClass
                s?.let { it.probeSamples++ }
            }
            if (!decision.direct) return miss("W_caller_unverified")
            p.directReads++
            val r = ready(p.stack)
            if (s == null || r == null || r.readiness == "unready" || r.token !== s.token)
                return miss("W_scope_unready", s != null && r != null && r.token === s.token && r.readiness == "unready")
            if (branch(p.stack) != "intrinsic" || p.parent != null) return miss("W_branch_or_reentry")
            // Bootstrap in a V-only pass; never requires F to have been served first.
            s.capability = true
            if (f != null && !f.applied) { p.miss = "F_not_applied"; return original }
            if (f == null && !s.recovery.dirty) { p.miss = "F_not_applied"; return original }
            if (f?.invalidated == true || (f != null && f.readiness?.token !== r.token)) return miss("W_update_invalid")
            val budget = (if (f != null) f.windowBudget else s.budget) ?: return miss("W_budget_missing")
            f?.let { it.wReads++ }
            val real = (original as? Number)?.toFloat() ?: return miss("W_invalid_getter")
            // Also proves the NSSL body has written this round's F before W is served.
            val snapshot = host.snapshot(p.stack)
            snapshot.inputIssue?.let { return miss("W_$it") }
            budget.rejection(snapshot, real, true, s.recovery.pending, allowPresentationChange = f == null)?.let {
                // Save the first differing input; emit outside the getter in finishWindow.
                if (p.inputMismatch == "none") p.inputMismatch = it
                return miss("W_inputs_or_phase_changed")
            }
            p.candidate = budget.intrinsic; p.budgetUpdate = budget.updateId
            p.source = if (f != null) "direct_round_original_v" else "committed_original_v"
            p.applied = true; f?.let { it.wApplied++ }
            return budget.intrinsic
        } catch (_: Exception) { return miss("W_evaluation_failed") }
        catch (_: LinkageError) { return miss("W_evaluation_failed") }
    }
    private fun finishWindow(p: Probe, completed: Boolean) {
        val s = states[p.stack]
        fun invalidate(reason: String, retainCapability: Boolean = false) {
            if (p.miss == "none" || p.miss == "F_not_applied") p.miss = reason
            // Never retain numeric budgets across a scope exit. Only the same-session
            // call-path proof survives an otherwise completed, ordinary suspension.
            s?.budget = null
            s?.refresh?.request()
            p.capabilityRetained = retainCapability && s?.capability == true
            if (!p.capabilityRetained) s?.capability = false
            s?.recovery?.invalidate(reason)
            p.update?.takeIf { it.applied }?.wMiss = true
        }
        try {
            val r = ready(p.stack)
            if (!completed || r == null || r.readiness == "unready" || r.token !== s?.token) {
                invalidate("W_exit_unready", completed && s != null && r != null &&
                    r.token === s.token && r.readiness == "unready")
                return
            }
            val f = p.update
            if (f?.frozenEnd != null) {
                val fraction = (p.fraction as? Number)?.toFloat()
                val ambient = host.ambient(p.stack)
                val end = host.access.number(ambient, "mStackEndHeight")
                f.frozenVerified = completed && !f.invalidated && fraction != null && p.parent == null &&
                    s?.capability == true && !s.recovery.pending &&
                    P0FrozenWindow.verified(requireNotNull(f.frozenEnd), end,
                        host.access.number(ambient, "mStackHeight"), host.interpolated(p.stack, end, fraction),
                        p.actualReads, p.entryBranch == "skip" && frozenPhaseMatches(f))
                p.windowVerified = f.frozenVerified
                p.source = "host_frozen_window"
                if (!f.frozenVerified) invalidate("W_frozen_window_unverified")
            } else if (p.applied) {
                val target = p.candidate
                val fraction = (p.fraction as? Number)?.toFloat()
                val ambient = host.ambient(p.stack)
                p.windowVerified = target != null && fraction != null &&
                    host.access.number(ambient, "mStackEndHeight") == target &&
                    host.access.number(ambient, "mStackHeight") == host.interpolated(p.stack, target, fraction)
                if (p.windowVerified != true) invalidate("W_window_unverified")
            } else if (f?.skip == "no_op" && f.windowBudget != null) {
                val target = f.originalIntrinsic
                val fraction = (p.fraction as? Number)?.toFloat()
                val ambient = host.ambient(p.stack)
                f.nativeWindowVerified = completed && p.parent == null && p.entryBranch == "intrinsic" &&
                    p.callerVerified && p.actualReads == 1 && p.directReads == 1 && (p.real as? Number)?.toFloat() == target &&
                    target != null && fraction != null && branch(p.stack) == "intrinsic" &&
                    host.access.number(ambient, "mStackEndHeight") == target &&
                    host.access.number(ambient, "mStackHeight") == host.interpolated(p.stack, target, fraction)
                p.windowVerified = f.nativeWindowVerified
            } else if (p.update == null && s?.recovery?.dirty == true && p.entryBranch == "intrinsic") {
                invalidate("W_not_observed")
            }
        } catch (_: Exception) { invalidate("W_exit_validation_failed") }
        catch (_: LinkageError) { invalidate("W_exit_validation_failed") }
    }
    private fun enterUpdate(stack: ViewGroup): Update? {
        if (!mainThread()) return null
        val f = Update(stack, updates.get(), ++nextUpdate)
        f.parent?.let { it.invalidated = true; it.skip = "update_reentry"; f.skip = "nested_update" }
        updates.set(f) // Install sentinel before reflection so all setup failures still pop correctly.
        try {
            f.readiness = ready(stack)
            f.readiness?.let { f.state = state(stack, it) }
            f.state?.refreshResult = P0ContentRefresh.Result.BLOCKED
            if (f.parent == null) f.state?.refresh?.onNativeContentUpdate()
            f.capabilityAtEntry = f.state?.capability == true
            if (windowEnabled) f.state?.budget = null
            f.scrim = host.scrim(stack)
            f.before = host.contentValues(stack)
            record(f, "p0.begin", "component=F contextKind=stage${stage}_content_update aReadiness=${f.readiness?.readiness ?: "unready"} parentPresent=${f.parent != null} wCapabilityAtEntry=${f.capabilityAtEntry}")
            if (f.parent == null && f.readiness?.readiness != "unready" && f.readiness != null) {
                f.collecting = true
                try { f.snapshot = host.snapshot(stack) } finally { f.collecting = false }
            }
        } catch (_: Exception) { f.skip = "snapshot_unverified" }
        catch (_: LinkageError) { f.skip = "snapshot_unverified" }
        return f
    }
    private fun transform(chain: XposedInterface.Chain, c: Compute?, original: Any?): Any? {
        val f = c?.frame ?: return original
        if (c.nested || f.parent != null || f.collecting || f.consumed) return original
        if (chain.getArg(0) !== f.stack || chain.thisObject !== host.calc(f.stack)) return original
        val (decision, trace) = caller(chain, "updateContentHeight", "computeHeight")
        f.callerReason = decision.reason
        f.callerTrace = trace
        if (!decision.direct) { f.rejected++; f.skip = "direct_caller_unverified"; return original }
        f.direct++; f.consumed = true
        val v = (original as? Number)?.toFloat() ?: return original
        f.originalV = v
        if (!v.isFinite() || v < 0f) { f.skip = "invalid_v"; return original }
        if (f.invalidated) { f.skip = "update_reentry"; return original }
        val latestReadiness = ready(f.stack)
        if (f.readiness != null && latestReadiness?.token !== f.readiness?.token) {
            f.skip = "owner_changed"; return original
        }
        f.readiness = latestReadiness
        f.readiness?.let { f.state = state(f.stack, it) }
        if (f.scrim == null || f.scrim != host.scrim(f.stack)) { f.skip = "snapshot_changed"; return original }
        f.originalIntrinsic = P0ContentPolicy.visibleIntrinsic(requireNotNull(f.scrim), v)
        if (f.originalIntrinsic == null) { f.skip = "invalid_visible_intrinsic"; return original }
        f.expectedContent = f.originalIntrinsic?.let {
            (it + maxOf(host.number(f.stack, "getIntrinsicPadding"), host.number(f.stack, "getTopPadding")) + host.int(f.stack, "mBottomPadding")).toInt()
        }
        if ((chain.getArg(1) as Number).toInt() != host.int(f.stack, "mMaxDisplayedNotifications")) {
            f.skip = "limit_changed"; return original
        }
        val r = f.readiness
        if (r == null || r.readiness == "unready") { f.skip = "A_unready"; return original }
        f.recoveryPendingAtDecision = f.state?.recovery?.pending
        if (f.recoveryPendingAtDecision == true) { f.skip = "recovery_round"; return original }
        if (windowEnabled && f.state?.capability != true) { f.skip = "W_capability_pending"; return original }
        if (windowEnabled) {
            when (branch(f.stack).also { f.windowBranch = it }) {
                "intrinsic" -> Unit
                "skip" -> {
                    val mode = frozenMode(f.stack, f) ?: run { f.skip = "W_branch_not_intrinsic"; return original }
                    val end = host.access.number(host.ambient(f.stack), "mStackEndHeight")
                    if (!end.isFinite() || end < 0f) { f.skip = "invalid_frozen_window"; return original }
                    f.frozenEnd = end
                    f.frozenMode = mode
                }
                else -> { f.skip = "W_branch_not_intrinsic"; return original }
            }
        }

        val initial = f.snapshot ?: run { f.skip = "snapshot_unverified"; return original }
        initial.inputIssue?.let { f.inputIssue = it; f.skip = it; return original }
        f.collecting = true
        try {
            val beforeFull = host.snapshot(f.stack)
            beforeFull.inputIssue?.let { f.inputIssue = it; f.skip = it; return original }
            f.collectionSame = initial.collectionSame(beforeFull)
            f.inputsSame = initial.inputsSame(beforeFull)
            if (f.collectionSame != true || f.inputsSame != true) { f.skip = "snapshot_changed"; return original }
            if ((chain.getArg(2) as Number).toFloat() != host.shelfHeight(f.stack)) { f.skip = "snapshot_changed"; return original }
            val start = System.nanoTime()
            val full = try { host.full(requireNotNull(chain.thisObject), f.stack, (chain.getArg(2) as Number).toFloat()) }
                finally { f.traversalNanos = System.nanoTime() - start }
            f.sequenceCount = full.count; f.sequenceComplete = full.complete; f.lastItem = full.last
            f.peakItem = full.peak; f.peakIndex = full.peakIndex; f.hugeCount = full.hugeCount
            full.inputIssue?.let { f.inputIssue = it; f.skip = it; return original }
            val afterFull = host.snapshot(f.stack)
            f.fullSnapshot = afterFull
            afterFull.inputIssue?.let { f.inputIssue = it; f.skip = it; return original }
            f.collectionSame = f.collectionSame == true && beforeFull.collectionSame(afterFull)
            f.inputsSame = f.inputsSame == true && beforeFull.inputsSame(afterFull)
            val latest = ready(f.stack)
            val validA = !f.invalidated && f.state?.recovery?.pending != true && latest != null && latest.token === r.token && latest.readiness != "unready"
            f.saveSpace = host.access.field(requireNotNull(chain.thisObject), "saveSpaceOnLockscreen") as Boolean
            f.fHeight = full.height(requireNotNull(f.saveSpace))
            val choice = P0ContentPolicy.choose(v, f.fHeight, f.collectionSame == true && f.inputsSame == true, validA)
            f.skip = if (f.invalidated) "update_reentry" else if (!full.complete) "traversal_incomplete" else choice.reason
            if (full.complete && (choice.applied || choice.reason == "no_op")) {
                // Revalidate after the fresh sequence, before replacing computeHeight's result.
                // Never preserve a numeric height from a previous frame or bridge A-unready.
                if (f.frozenEnd != null && (!frozenPhaseMatches(f) ||
                    f.state?.capability != true || f.state?.recovery?.pending != false ||
                    host.access.number(host.ambient(f.stack), "mStackEndHeight") != f.frozenEnd)) {
                    f.skip = "frozen_phase_changed"; return original
                }
                if (windowEnabled) {
                    val fullIntrinsic = P0ContentPolicy.visibleIntrinsic(requireNotNull(f.scrim), requireNotNull(f.fHeight))
                        ?: run { f.skip = "invalid_full_intrinsic"; return original }
                    f.windowBudget = P0WindowBudget(f.id, requireNotNull(f.originalIntrinsic), fullIntrinsic, afterFull)
                }
                if (choice.applied) {
                    f.applied = true
                    f.state?.recovery?.applied()
                    return f.fHeight
                }
                return original // F==V: retain the original return, but keep this round's proof.
            }
            return original
        } catch (_: Exception) { f.skip = "f_evaluation_failed"; return original }
        catch (_: LinkageError) { f.skip = "f_evaluation_failed"; return original }
        finally { f.collecting = false }
    }
    private fun finishUpdate(f: Update, completed: Boolean) {
        try {
            val current = ready(f.stack)
            if (f.readiness == null) f.readiness = current
            val stale = current == null || current.token !== f.readiness?.token || current.readiness == "unready"
            val s = f.state?.recovery
            if (f.frozenVerified) {
                f.frozenVerified = try { !stale && !f.invalidated && completed &&
                    f.state?.capability == true && s?.pending == false &&
                    frozenPhaseMatches(f) &&
                    f.windowBudget?.matches(host.snapshot(f.stack)) == true &&
                    host.access.number(host.ambient(f.stack), "mStackEndHeight") == f.frozenEnd
                } catch (_: Exception) { false } catch (_: LinkageError) { false }
            }
            if (windowEnabled && f.skip == "no_op") {
                try {
                    val inputsVerified = f.sequenceComplete == true && f.collectionSame == true &&
                        f.inputsSame == true && f.originalV == f.fHeight && f.fullSnapshot?.let {
                            val latest = host.snapshot(f.stack)
                            it.inputIssue == null && latest.inputIssue == null && it.inputsSame(latest)
                        } == true
                    val windowVerified = if (f.frozenEnd != null) f.frozenVerified else {
                        val value = f.originalIntrinsic
                        val fraction = f.windowFraction
                        val ambient = host.ambient(f.stack)
                        f.nativeWindowVerified && value != null && fraction != null && branch(f.stack) == "intrinsic" &&
                            host.access.number(ambient, "mStackEndHeight") == value &&
                            host.access.number(ambient, "mStackHeight") == host.interpolated(f.stack, value, fraction)
                    }
                    f.noOpInputsVerified = inputsVerified
                    f.noOpWindowVerified = windowVerified
                    f.contentVerified = completed && !stale && !f.invalidated &&
                        contentCommitted(f, f.originalIntrinsic, f.id)
                    f.noOpVerified = f.contentVerified && !f.wMiss && f.state?.capability == true &&
                        f.recoveryPendingAtDecision == false && s?.pending == false && inputsVerified && windowVerified
                    if (f.noOpVerified) {
                        s?.acceptEquivalent(true)
                    } else f.frozenVerified = false
                } catch (_: Exception) { f.frozenVerified = false }
                catch (_: LinkageError) { f.frozenVerified = false }
            }
            if (windowEnabled && f.applied && ((!f.frozenVerified && f.wApplied == 0) || f.wMiss)) {
                s?.invalidate(if (f.wMiss) "W_miss" else "W_not_observed")
            }
            if (windowEnabled) {
                f.state?.budget = null
                try { f.state?.budget = if (completed && !stale && !f.invalidated && f.applied &&
                    !f.wMiss && f.wApplied > 0 && s?.pending != true &&
                    f.windowBudget?.matches(host.snapshot(f.stack)) == true) f.windowBudget else null
                } catch (_: Exception) { s?.invalidate("W_commit_unverified") }
                catch (_: LinkageError) { s?.invalidate("W_commit_unverified") }
                if (f.applied && !f.frozenVerified && f.state?.budget == null) s?.invalidate("W_commit_unverified")
                if (f.applied) {
                    f.contentVerified = completed && !stale && !f.invalidated &&
                        contentCommitted(f, f.windowBudget?.fullIntrinsic, f.windowBudget?.updateId)
                    if (!f.contentVerified) {
                        f.frozenVerified = false
                        f.state?.budget = null
                        s?.invalidate("F_content_commit_unverified")
                    }
                }
            }
            if (f.skip == "none" && !f.applied && f.direct == 0) f.skip = if (f.computes == 0) "no_compute" else "no_direct_compute"
            if (s != null && (s.dirty || s.pending) && (!completed || stale || f.invalidated || (!f.applied && !f.noOpVerified))) {
                s.invalidate(if (!completed) "host_throw" else if (stale) "A_or_session_unready" else f.skip)
            }
            safe {
                val after = host.contentValues(f.stack)
                var inputDelta = "inputDelta=disabled"
                if (windowEnabled && BuildConfig.P0_TRACE) {
                    inputDelta = f.state?.heightTrace?.observe(f.id,
                        if (f.fullSnapshot != null) "full_exit" else "entry_only", f.fullSnapshot ?: f.snapshot)
                        ?: "inputDelta=no_owner"
                    if (f.state?.heightTrace?.changed == true) P0HeightInputTrace.output.record(
                        "pid=${android.os.Process.myPid()} t=${android.os.SystemClock.elapsedRealtime()} " +
                            "owner=${System.identityHashCode(f.stack)} sessionId=${f.readiness?.sessionId} updateCallId=${f.id} " +
                            "reason=${f.skip} originalV=${f.originalV} fHeight=${f.fHeight} $inputDelta",
                    ) { android.util.Log.i("MiquidAssP0Resume", it) }
                    P0FirstDragTrace.process.record(System.identityHashCode(f.stack),
                        "event=content t=${android.os.SystemClock.elapsedRealtime()} pid=${android.os.Process.myPid()} " +
                            "owner=${System.identityHashCode(f.stack)} sessionId=${f.readiness?.sessionId} updateCallId=${f.id} " +
                            "reason=${f.skip} aReadiness=${f.readiness?.readiness} stale=$stale pending=${s?.pending} " +
                            "fApplied=${f.applied} noOpVerified=${f.noOpVerified} noOpInputsVerified=${f.noOpInputsVerified} noOpWindowVerified=${f.noOpWindowVerified} contentCommitVerified=${f.contentVerified} " +
                            "frozenMode=${f.frozenMode?.name ?: "none"} frozenWindowVerified=${f.frozenVerified} " +
                            "originalV=${f.originalV} fHeight=${f.fHeight} sequenceComplete=${f.sequenceComplete} seqItemCount=${f.sequenceCount} " +
                            "$inputDelta ${host.render(f.before, "Before")} ${host.render(after, "After")}",
                    ) { android.util.Log.i("MiquidAssP0Resume", it) }
                }
                if (windowEnabled && BuildConfig.P0_TRACE && !P0MismatchTrace.branchProcess.exhausted) {
                    // Only existing frame fields and the before/after maps read for p0.content.
                    // No getter, range read, layout or height traversal is added by trace.
                    P0MismatchTrace.branchProcess.record(P0MismatchTrace.Sample(
                        android.os.SystemClock.elapsedRealtime(), android.os.Process.myPid(),
                        System.identityHashCode(f.stack), f.readiness?.sessionId, f.id, f.lastStackEnd,
                        false, "not_observed", "content_update", f.wApplied > 0,
                        "none", f.windowBranch, f.frozenVerified, reason = f.skip, triggerKey = f.windowBranch,
                        detail = "traceKind=content_branch fFallback=${f.skip} fApplied=${f.applied} completed=$completed stale=$stale " +
                            "probeBranch=${f.probeBranch} aReadiness=${f.readiness?.readiness ?: "unknown"} " +
                            "aReadinessExit=${current?.readiness ?: "unknown"} wMissInUpdate=${f.wMiss} " +
                            "capabilityAtEntry=${f.capabilityAtEntry} capabilityAtExit=${f.state?.capability} " +
                            "pendingAtDecision=${f.recoveryPendingAtDecision ?: "unknown"} pendingAtExit=${s?.pending} " +
                            "interactive=${f.interactive ?: "unknown"} swipingUp=${f.swipingUp ?: "unknown"} " +
                            "flinging=${f.flinging ?: "unknown"} flingRequired=${f.flingRequired ?: "unknown"} " +
                            "originalV=${f.originalV ?: "unknown"} fHeight=${f.fHeight ?: "unknown"} " +
                            "frozenMode=${f.frozenMode?.name ?: "none"} noOpVerified=${f.noOpVerified} contentCommitVerified=${f.contentVerified} $inputDelta ${host.render(f.before, "Before")} ${host.render(after, "After")}",
                    )) { android.util.Log.i("MiquidAssP0Resume", it) }
                }
                record(f, "p0.gate", "component=F result=${if (f.applied) "ok" else "skipped"} action=${if (s?.pending == true) "disable" else "none"} reason=${f.skip} eligible=${f.readiness?.readiness != "unready" && f.readiness != null}")
                record(f, "p0.gate", "component=group result=${if (!windowEnabled) "partial" else if (s?.pending == true) "restore_pending" else if ((f.applied || f.noOpVerified) && f.frozenVerified && !f.wMiss) "host_frozen" else if (f.noOpVerified || (f.applied && f.wApplied > 0 && !f.wMiss)) "ok" else "skipped"} action=${if (s?.pending == true) "disable" else "none"} reason=${if (!windowEnabled) "stage2_w_probe_only" else if (s?.pending == true) s.cause else f.skip} wApplied=${f.wApplied > 0} wReads=${f.wReads} wMiss=${f.wMiss} budgetCommitted=${f.state?.budget != null}")
                record(f, "p0.content", "phase=update_exit completed=$completed fApplied=${f.applied} fFallback=${f.skip} " +
                    "aReadiness=${f.readiness?.readiness ?: "unready"} heightInputIssue=${f.inputIssue ?: "none"} wCapabilityAtEntry=${f.capabilityAtEntry} wCapabilityVerified=${f.state?.capability == true} frozenMode=${f.frozenMode?.name ?: "none"} frozenWindowVerified=${f.frozenVerified} contentCommitVerified=${f.contentVerified} noOpVerified=${f.noOpVerified} noOpInputsVerified=${f.noOpInputsVerified} noOpWindowVerified=${f.noOpWindowVerified} nativeWindowVerified=${f.nativeWindowVerified} beforeSource=update_entry " +
                    "${host.render(f.before, "Before")} ${host.render(after, "After")} clampCalls=${f.clampCalls} clampObservedY=${f.clampedY ?: "unknown"} " +
                    "contentNotifications=${f.contentNotifications} notifiedHeight=${f.notifiedHeight ?: "unknown"}")
                record(f, "p0.compute.v", "component=F limit=${host.int(f.stack, "mMaxDisplayedNotifications")} originalVHeight=${f.originalV ?: "unknown"} " +
                    "scrim=${f.scrim ?: "unknown"} originalVisibleIntrinsic=${f.originalIntrinsic ?: "unknown"} callSite=${if (f.direct > 0) "nssl_direct" else "unverified"} " +
                    "baselineVerified=${f.direct > 0} computeCalls=${f.computes} originalCompleted=${f.completedComputes} originalThrew=${f.throwingComputes} directCalls=${f.direct} nestedCalls=${f.nested} rejectedCallers=${f.rejected} callerReason=${f.callerReason}")
                record(f, "p0.compute.f", "source=host_sequence_last fHeight=${f.fHeight ?: "unknown"} fApplied=${f.applied} fFallback=${f.skip} " +
                    "fEqV=${if (f.originalV != null && f.fHeight != null) f.fHeight == f.originalV else "unknown"} seqItemCount=${f.sequenceCount ?: "unknown"} lastItemIndex=${if (f.sequenceComplete == true && (f.sequenceCount ?: 0) > 0) requireNotNull(f.sequenceCount) - 1 else "unknown"} " +
                    "sequenceComplete=${f.sequenceComplete ?: "unknown"} selectedHeightColumn=${when(f.saveSpace) { true -> "saving"; false -> "normal"; else -> "unknown" }} " +
                    "notifsHeight=${f.lastItem?.normal ?: "unknown"} notifsHeightSavingSpace=${f.lastItem?.compact ?: "unknown"} shelfComponent=${f.lastItem?.shelf ?: "unknown"} " +
                    "peakItemIndex=${f.peakIndex} peakNotifsHeight=${f.peakItem?.normal ?: "none"} peakNotifsHeightSavingSpace=${f.peakItem?.compact ?: "none"} peakShelfComponent=${f.peakItem?.shelf ?: "none"} hugeItemCount=${f.hugeCount} " +
                    "collectionSame=${f.collectionSame ?: "unknown"} heightInputsSame=${f.inputsSame ?: "unknown"} " +
                    "snapshotSameAsV=${if (f.collectionSame == null || f.inputsSame == null) "unknown" else f.collectionSame == true && f.inputsSame == true} " +
                    "contentToken=${f.snapshot?.token() ?: "unknown"} tokenUse=log_only aReadiness=${f.readiness?.readiness ?: "unready"} extraTraversalMs=${f.traversalNanos / 1_000_000.0}")
                f.callerTrace?.let { record(f, "p0.fcaller", "direct=${f.direct > 0} reason=${f.callerReason} ${P0ReadPolicy.callerTrace(it)}") }
                safe { host.expected(f.stack).lastOrNull()?.let { record(f, "p0.row", host.rowBounds(it)) } }
            }
            safe {
                if (s?.pending == true) {
                    val amb = host.ambient(f.stack)
                    val expected = f.expectedContent
                    val vIntrinsic = f.originalIntrinsic
                    val heightOk = !f.applied && completed && vIntrinsic != null && expected != null &&
                        host.access.number(f.stack, "mIntrinsicContentHeight") == vIntrinsic && host.int(f.stack, "mContentHeight") == expected &&
                        host.int(amb, "mContentHeight") == expected && f.clampCalls > 0 && f.contentNotifications > 0 && f.notifiedHeight == expected
                    // Verify host fields directly; optional W probe evidence never controls F recovery.
                    val windowOk = vIntrinsic != null && host.access.number(amb, "mStackEndHeight") == vIntrinsic &&
                        host.access.number(amb, "mStackHeight") == if (windowEnabled)
                            f.windowFraction?.let { host.interpolated(f.stack, vIntrinsic, it) } else vIntrinsic
                    val restored = heightOk && windowOk
                    record(f, "p0.rollback", "component=${if (windowEnabled) "FW" else "F"} fullRestore=false fRestoreObserved=$restored windowRestoreObserved=${windowEnabled && restored} phase=${if (restored) "restored" else "restore_pending"} " +
                        "observed=$restored cause=${s.cause} recoveryRound=${f.readiness?.round ?: "unknown"} recoveryUpdateCallId=${f.id} ${host.content(f.stack)}", true)
                    s.observeHostRestore(restored)
                }
            }
            if (windowEnabled) safe("refresh_classification") {
                val state = f.state ?: return@safe
                val noOpCommitted = f.noOpVerified
                val now = ready(f.stack)
                val active = completed && !stale && !f.invalidated && now != null && now.token === state.token &&
                    now.readiness != "unready" && branch(f.stack) == "intrinsic"
                val freshBudget = f.applied && f.contentVerified && !f.wMiss && f.wApplied > 0 &&
                    state.budget?.updateId == f.id
                state.refreshResult = when {
                    active && !state.recovery.pending &&
                        (freshBudget || (noOpCommitted && state.capability)) -> P0ContentRefresh.Result.READY
                    active && !state.recovery.pending && state.capability &&
                        f.skip in setOf("recovery_round", "W_capability_pending") -> P0ContentRefresh.Result.RETRY
                    else -> P0ContentRefresh.Result.BLOCKED
                }
                if (state.refreshResult != P0ContentRefresh.Result.READY) state.refresh.request()
                else state.refresh.observeReady()
                val mode = when {
                    f.noOpVerified && f.frozenVerified -> "fresh_equivalent_host_frozen"
                    f.noOpVerified -> "fresh_equivalent"
                    f.applied && f.frozenVerified -> "fresh_F_host_frozen"
                    f.applied && state.budget != null && !f.wMiss -> "fresh_FW"
                    f.applied -> "F_restore_pending"
                    else -> "V_${f.skip}"
                }
                val modeKey = "$mode:${f.frozenMode?.name ?: "none"}"
                if (state.lastContentMode != modeKey && contentReports < 24) {
                    if (reportResume(f.stack, "event=content mode=$mode update=${f.id} frozenMode=${f.frozenMode?.name ?: "none"} frozenWindowVerified=${f.frozenVerified} contentCommitVerified=${f.contentVerified || noOpCommitted} wApplied=${f.wApplied > 0} resumePending=${state.refresh.requested} ${host.content(f.stack)}", content = true))
                        state.lastContentMode = modeKey
                }
            }
            safe { if (f.applied) geometry.schedule(f.stack, f.id, "content_update") }
        } finally { updates.set(f.parent) }
    }
    fun install(loader: ClassLoader): AutoCloseable? {
        host = P0ContentHost(loader)
        geometry = P0ContentGeometry(host, a, diag)
        val floatType = Float::class.javaPrimitiveType!!
        val intType = Int::class.javaPrimitiveType!!
        val update = host.nssl.getDeclaredMethod("updateContentHeight")
        val compute = host.calculator.getDeclaredMethod("computeHeight", host.nssl, intType, floatType)
        val stackEnd = host.nssl.getDeclaredMethod("updateStackEndHeightAndStackHeight", floatType)
        val intrinsic = host.nssl.getDeclaredMethod("getIntrinsicContentHeight")
        val drag = if (windowEnabled) host.nssl.getDeclaredMethod("setIsBeingDragged",
            Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType) else null
        val touch = if (windowEnabled && BuildConfig.P0_TRACE)
            host.nssl.getDeclaredMethod("onScrollTouch", MotionEvent::class.java) else null
        val viewHeight = host.contentView.getDeclaredMethod("getViewHeight", intType, Boolean::class.javaPrimitiveType)
        val clamp = host.nssl.getDeclaredMethod("clampScrollPosition")
        val notify = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayoutControllerInjectorImpl")
            .getDeclaredMethod("onContentHeightUpdated", intType)
        val scroll = host.nssl.getDeclaredMethod("setOwnScrollY", Boolean::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, intType)
        return engine.transaction("p0.stage$stage") {
            if (touch != null) scopedAfter(touch, "first-drag-trace", { chain ->
                val stack = chain.thisObject as ViewGroup
                if (!mainThread() || !states.containsKey(stack)) null else {
                    val frame = Touch(System.identityHashCode(stack), (chain.getArg(0) as MotionEvent).actionMasked, touches.get())
                    touches.set(frame)
                    if (frame.parent == null && frame.action == MotionEvent.ACTION_MOVE) safe("drag_trace_begin") {
                        P0FirstDragTrace.process.begin(frame.owner,
                            "pid=${android.os.Process.myPid()} t=${android.os.SystemClock.elapsedRealtime()} nativeDragged=${states[stack]?.nativeDragged ?: "unknown"}",
                        ) { android.util.Log.i("MiquidAssP0Resume", it) }
                    }
                    frame
                }
            }, { _, _, original -> original }, { _, frame, completed ->
                if (frame != null) try {
                    if (frame.parent == null) safe("drag_trace_exit") {
                        val sink: (String) -> Unit = { android.util.Log.i("MiquidAssP0Resume", it) }
                        if (frame.action == MotionEvent.ACTION_MOVE) P0FirstDragTrace.process.moveExit(frame.owner, completed, sink)
                        if (!completed || frame.action == MotionEvent.ACTION_UP || frame.action == MotionEvent.ACTION_CANCEL)
                            P0FirstDragTrace.process.end(frame.owner,
                                if (!completed) "host_throw" else if (frame.action == MotionEvent.ACTION_UP) "up" else "cancel", sink)
                    }
                } finally { touches.set(frame.parent) }
            })
            // The native MOVE path calls this setter before reading getScrollRange().
            // Only refresh a pending content budget; never replace touch handling or scroll fields.
            if (drag != null) after(drag, "content-before-drag") { chain, original ->
                if (mainThread() && BuildConfig.P0_TRACE) safe("drag_setter_trace") {
                    val stack = chain.thisObject as ViewGroup
                    states[stack]?.nativeDragged = chain.getArg(0) == true
                    P0FirstDragTrace.process.record(System.identityHashCode(stack),
                        "event=native_drag_set pid=${android.os.Process.myPid()} t=${android.os.SystemClock.elapsedRealtime()} " +
                            "owner=${System.identityHashCode(stack)} dragging=${chain.getArg(0)} withinMove=${touches.get()?.let { it.owner == System.identityHashCode(stack) && it.action == MotionEvent.ACTION_MOVE } == true}",
                    ) { android.util.Log.i("MiquidAssP0Resume", it) }
                }
                if (mainThread() && chain.getArg(0) == true) {
                    try { refreshContent(chain.thisObject as ViewGroup, "host_drag_start") }
                    catch (error: Exception) { engine.failure("p0.drag-content-refresh", error) }
                    catch (error: LinkageError) { engine.failure("p0.drag-content-refresh.link", error) }
                }
                original
            }
            scopedAfter(viewHeight, "aod-height-input", { chain ->
                try { host.beginHeightInput(requireNotNull(chain.thisObject), (chain.getArg(0) as Number).toInt()) }
                catch (_: Exception) { host.heightInputs.reject(P0HeightInputGuard.UNVERIFIED); null }
                catch (_: LinkageError) { host.heightInputs.reject(P0HeightInputGuard.UNVERIFIED); null }
            }, { _, child, original ->
                try { host.endHeightInput(child, original, true) }
                catch (_: Exception) { host.heightInputs.reject(P0HeightInputGuard.UNVERIFIED) }
                catch (_: LinkageError) { host.heightInputs.reject(P0HeightInputGuard.UNVERIFIED) }
                original // Observe the actual host return; never replace it or call measure.
            }, { _, child, completed ->
                if (!completed && child != null) host.heightInputs.reject(P0HeightInputGuard.UNVERIFIED)
            })
            observe(scroll, "scroll-geometry") { chain, phase ->
                if (phase == "after" && mainThread()) safe {
                    val stack = chain.thisObject as ViewGroup
                    if (states[stack]?.recovery?.dirty == true) geometry.schedule(stack, updates.get()?.takeIf { it.stack === stack }?.id, "scroll_event")
                }
            }
            scopedAfter(update, "content", { chain -> enterUpdate(chain.thisObject as ViewGroup) },
                { _, _, original -> original }, { _, f, completed -> if (f != null) finishUpdate(f, completed) })
            scopedAfter(compute, "full", {
                val f = updates.get()
                if (f == null) Compute(null, false) else {
                    val nested = f.computeDepth > 0 || f.collecting
                    f.computes++; if (nested) f.nested++
                    f.computeDepth++
                    Compute(f, nested)
                }
            }, { chain, c, original ->
                try { transform(chain, c, original) }
                catch (_: Exception) { c?.frame?.skip = "f_evaluation_failed"; original }
                catch (_: LinkageError) { c?.frame?.skip = "f_evaluation_failed"; original }
            }, { _, c, completed -> c?.frame?.let {
                it.computeDepth--
                if (completed) it.completedComputes++ else it.throwingComputes++
            } })
            observe(clamp, "clamp-observe") { chain, phase ->
                val f = updates.get()
                if (phase == "after" && f != null && chain.thisObject === f.stack) {
                    f.clampCalls++; f.clampedY = host.int(f.stack, "mOwnScrollY")
                }
            }
            observe(notify, "notification-observe") { chain, phase ->
                val f = updates.get()
                if (phase == "after" && f != null) {
                    val injector = host.access.field(host.access.field(f.stack, "mController"), "mNsslControllerInjector")
                    if (chain.thisObject === injector) { f.contentNotifications++; f.notifiedHeight = (chain.getArg(0) as Number).toInt() }
                }
            }
            scopedAfter(stackEnd, "window-probe", { chain ->
                if (!mainThread()) null else {
                    try { refreshContent(chain.thisObject as ViewGroup) }
                    catch (error: Exception) { engine.failure("p0.content-refresh", error) }
                    catch (error: LinkageError) { engine.failure("p0.content-refresh.link", error) }
                    val p = Probe(chain.thisObject as ViewGroup, probes.get(), ++nextProbe, updates.get()?.takeIf { it.stack === chain.thisObject }, chain.getArg(0))
                    probes.set(p)
                    safe {
                        p.before = host.content(p.stack)
                        val state = states[p.stack]
                        p.captureCaller = state != null && (state.probeSamples < 2 || (state.recovery.pending && state.probeSamples < 4))
                        // Consume the sample budget only when the getter actually produces a trace.
                        // viewport/skip stackEnd passes must not starve the intrinsic branch.
                        p.entryBranch = branch(p.stack)
                        val f = p.update
                        f?.let { it.probeBranch = p.entryBranch; it.lastStackEnd = p.id }
                        if (!windowEnabled && f != null && !f.invalidated && f.stack === p.stack && ready(p.stack)?.let { it.token === f.readiness?.token && it.readiness != "unready" } == true && f.originalV != null && f.collectionSame == true && f.inputsSame == true)
                            p.candidate = f.originalIntrinsic
                    }
                    p
                }
            }, { _, _, original -> original }, { _, p, completed ->
                if (p != null) try {
                    p.update?.windowFraction = (p.fraction as? Number)?.toFloat()
                    if (windowEnabled) finishWindow(p, completed)
                    safe {
                    if (!windowEnabled && p.trace != null && p.chainType != null) {
                        val type = requireNotNull(p.chainType)
                        val frames = requireNotNull(frameworkCaches.get()).getOrPut(type.classLoader) {
                            P0FrameworkFrames(type.classLoader, host.nssl.classLoader, javaClass.classLoader)
                        }
                        val decision = P0ContentCaller.check(requireNotNull(p.trace), P0ReadPolicy.chainHierarchy(type), frames,
                            "updateStackEndHeightAndStackHeight", "getIntrinsicContentHeight")
                        p.callerVerified = decision.direct; p.callerReason = decision.reason
                        p.directReads = if (decision.direct) 1 else 0
                    }
                    val r = ready(p.stack)
                    if (windowEnabled && BuildConfig.P0_TRACE) {
                        P0MismatchTrace.process.record(P0MismatchTrace.Sample(
                            android.os.SystemClock.elapsedRealtime(), android.os.Process.myPid(),
                            System.identityHashCode(p.stack), r?.sessionId, p.update?.id, p.id,
                            p.update == null, p.miss, p.source, p.applied, p.inputMismatch,
                            if (p.directReads > 0) "intrinsic" else p.entryBranch,
                            p.update?.frozenVerified == true,
                        )) { android.util.Log.i("MiquidAssP0Resume", it) }
                    }
                    if (r != null) diag.record("p0.stackend", P0Diagnostics.Link(r.sessionId,
                        p.update?.takeIf { it.stack === p.stack }?.readiness?.round, null,
                        generateSequence(p) { it.parent }.count(), System.identityHashCode(p.stack), p.id, p.update?.id),
                        "component=W wProbeOnly=${!windowEnabled} wApplied=${p.applied} wSource=${p.source} wMiss=${p.miss} wInputMismatch=${p.inputMismatch} wCapabilityVerified=${states[p.stack]?.capability == true} wCapabilityRetained=${p.capabilityRetained} budgetUpdateCallId=${p.budgetUpdate ?: "unknown"} independent=${p.update == null} wProbeHit=${p.actualReads > 0} wProbeCallerVerified=${p.callerVerified} wProbeCallerReason=${p.callerReason} getterHitCount=${p.actualReads} directGetterHitCount=${p.directReads} " +
                        "wProbeValue=${p.candidate ?: "unknown"} getterRealValue=${p.real ?: "unknown"} windowVerified=${p.windowVerified ?: "unknown"} " +
                        "wBranch=${if (p.directReads > 0) "intrinsic" else p.entryBranch} wProbeBranch=${if (p.directReads > 0) "intrinsic" else p.entryBranch} branchObserved=${p.directReads > 0} " +
                        "branchSource=${if (p.directReads > 0) "actual_direct_getter" else "entry_conditions"} " +
                        "wProbeCaller=${p.trace?.let { P0ReadPolicy.frameSummary(P0ReadPolicy.firstHostFrame(it)) } ?: "unknown"} " +
                        "budgetValid=${p.candidate != null} servedSource=${if (p.applied) p.source else "none"} candidateSource=${if (windowEnabled) p.source else if (p.candidate != null) "direct_round_original_v" else "none"} wIntrinsic=${p.candidate ?: "unknown"} " +
                        "fraction=${p.fraction} completed=$completed ${host.content(p.stack)}")
                } } finally { probes.set(p.parent) }
            })
            after(intrinsic, "intrinsic-window") { chain, original ->
                val p = probes.get()
                if (p != null && chain.thisObject === p.stack) {
                    p.actualReads++
                    if (p.actualReads == 1) p.real = original
                    if (windowEnabled) return@after serveWindow(chain, p, original)
                    if (p.trace == null && p.captureCaller) {
                        val trace = Thread.currentThread().stackTrace
                        p.trace = trace; p.chainType = chain.javaClass // No Log, reflection or string formatting in this public getter.
                        p.real = original
                        states[p.stack]?.let { it.probeSamples++ }
                    }
                }
                original // Stage2 remains read-only; stage3 only transforms a verified stackEnd read.
            }
        }?.let { handles ->
            safe("install_marker") {
                android.util.Log.i("MiquidAssP0Resume", "event=installed pid=${android.os.Process.myPid()} stage=$stage diagRevision=${P0Diagnostics.revision(stage)} traceEnabled=${BuildConfig.P0_TRACE} traceRing=32 traceLimit=128 branchTraceLimit=128 firstDragLimit=128 heightTraceRows=64 tag=MiquidAssP0Resume contentLimit=24 refreshLimit=48 errorLimit=8")
            }
            engine.log("p0 stage=$stage diagRevision=${P0Diagnostics.revision(stage)} enabledComponents=${if (windowEnabled) "AFW" else "AF"} wProbeOnly=${!windowEnabled} wApplied=false installed=true experiment=true")
            AutoCloseable { handles.close(); geometry.close(); updates.remove(); probes.remove(); touches.remove(); frameworkCaches.remove(); states.clear() }
        }
    }
}
