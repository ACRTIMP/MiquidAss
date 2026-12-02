package com.forgetwolf.miquidass.hook.scroll.p0

import android.os.Looper
import android.view.ViewGroup
import com.forgetwolf.miquidass.hook.diagnostics.P0Diagnostics
import com.forgetwolf.miquidass.hook.engine.BaseHook
import io.github.libxposed.api.XposedInterface
import java.util.IdentityHashMap
import java.util.WeakHashMap

/** Shared content experiment: stage2 A+F/probe; stage3 A+F with scoped original-V windows. */
internal class P0ContentHook(private val engine: BaseHook, private val a: P0StageOneHook, private val stage: Int = 2) {
    private lateinit var host: P0ContentHost
    private lateinit var geometry: P0ContentGeometry
    private val diag = P0Diagnostics(stage)
    private val windowEnabled = stage == 3
    private val updates = ThreadLocal<Update?>()
    private val probes = ThreadLocal<Probe?>()
    private val frameworkCaches = ThreadLocal.withInitial { IdentityHashMap<ClassLoader?, P0FrameworkFrames>() }
    private val states = WeakHashMap<ViewGroup, State>()
    private var nextUpdate = 0L
    private var nextProbe = 0L
    private var guardWrites = 0
    private var guardAnimEnds = 0
    private val guardBusy = ThreadLocal<Boolean>()
    private class State(val token: Any) {
        val recovery = P0ContentRecovery()
        var probeSamples = 0
        var capability = false
        var budget: P0WindowBudget? = null
    }
    private class Update(val stack: ViewGroup, val parent: Update?, val id: Long) {
        var readiness: P0StageOneHook.ContentReadiness? = null
        var state: State? = null
        var snapshot: P0ContentPolicy.Snapshot? = null
        var before: Map<String, String>? = null
        var skip = "none"
        var computes = 0; var completedComputes = 0; var throwingComputes = 0; var direct = 0; var nested = 0; var rejected = 0
        var invalidated = false
        var computeDepth = 0; var collecting = false; var consumed = false; var applied = false
        var originalV: Float? = null; var originalIntrinsic: Float? = null; var expectedContent: Int? = null
        var scrim: Int? = null; var fHeight: Float? = null
        var wReads = 0; var wApplied = 0; var wMiss = false
        var windowBudget: P0WindowBudget? = null
        var windowFraction: Float? = null
        var collectionSame: Boolean? = null; var inputsSame: Boolean? = null
        var sequenceCount: Int? = null; var sequenceComplete: Boolean? = null
        var lastItem: P0ContentPolicy.HeightItem? = null; var saveSpace: Boolean? = null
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
    }
    private fun mainThread() = Looper.myLooper() === Looper.getMainLooper()
    private fun safe(block: () -> Unit) { try { block() } catch (_: Exception) { } catch (_: LinkageError) { } }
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
        diag.record(event, l, "wProbeOnly=${!windowEnabled} ${if (!windowEnabled) "wApplied=false " else ""}$detail", force)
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
    /**
     * Keyguard idle guard. Host notifTop = f - scrollY + overScrollAmount, so a negative
     * ownScrollY left behind by an over-fling keeps re-positioning the stack lower.
     * Only replace at rest; active drags keep their rubber-band values.
     */
    private fun scrollGuardEligible(stack: ViewGroup, requireFinished: Boolean = true): Boolean = try {
        if (states[stack] == null || stack.height <= 0) false
        else {
            val ambient = host.ambient(stack)
            host.int(ambient, "mStatusBarState") == 1 &&
                host.access.field(stack, "mIsBeingDragged") != true &&
                (!requireFinished || host.access.call(host.access.field(stack, "mScroller"), "isFinished") == true)
        }
    } catch (_: Exception) { false } catch (_: LinkageError) { false }

    private fun logScrollGuard(kind: String, stack: ViewGroup, value: Int) {
        val count = if (kind == "write") ++guardWrites else ++guardAnimEnds
        if (count > 6) return
        safe {
            engine.log("p0 scrollguard kind=$kind value=$value own=${host.int(stack, "mOwnScrollY")} " +
                "range=${host.invoke(stack, "getScrollRange")} dragged=${host.access.field(stack, "mIsBeingDragged")}")
        }
    }
    /** Caller validation is functional on EVERY actual read, independently of diagnostic quota. */
    private fun serveWindow(chain: XposedInterface.Chain, p: Probe, original: Any?): Any? {
        val s = states[p.stack]
        val f = p.update
        fun miss(reason: String): Any? {
            p.miss = reason
            s?.capability = false
            if (f?.applied == true || (f == null && s?.recovery?.dirty == true)) {
                f?.wMiss = true
                s?.budget = null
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
            if (s == null || r == null || r.readiness == "unready" || r.token !== s.token) return miss("W_scope_unready")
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
            if (!budget.canServe(host.snapshot(p.stack), real, true, s.recovery.pending)) return miss("W_inputs_or_phase_changed")
            p.candidate = budget.intrinsic; p.budgetUpdate = budget.updateId
            p.source = if (f != null) "direct_round_original_v" else "committed_original_v"
            p.applied = true; f?.let { it.wApplied++ }
            return budget.intrinsic
        } catch (_: Exception) { return miss("W_evaluation_failed") }
        catch (_: LinkageError) { return miss("W_evaluation_failed") }
    }
    private fun finishWindow(p: Probe, completed: Boolean) {
        val s = states[p.stack]
        fun invalidate(reason: String) {
            if (p.miss == "none" || p.miss == "F_not_applied") p.miss = reason
            s?.budget = null; s?.capability = false
            s?.recovery?.invalidate(reason)
            p.update?.takeIf { it.applied }?.wMiss = true
        }
        try {
            val r = ready(p.stack)
            if (!completed || r == null || r.readiness == "unready" || r.token !== s?.token) {
                invalidate("W_exit_unready"); return
            }
            if (p.applied) {
                val target = p.candidate
                val fraction = (p.fraction as? Number)?.toFloat()
                val ambient = host.ambient(p.stack)
                p.windowVerified = target != null && fraction != null &&
                    host.access.number(ambient, "mStackEndHeight") == target &&
                    host.access.number(ambient, "mStackHeight") == host.interpolated(p.stack, target, fraction)
                if (p.windowVerified != true) invalidate("W_window_unverified")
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
            if (windowEnabled) f.state?.budget = null
            f.scrim = host.scrim(stack)
            f.before = host.contentValues(stack)
            record(f, "p0.begin", "component=F contextKind=stage${stage}_content_update aReadiness=${f.readiness?.readiness ?: "unready"} parentPresent=${f.parent != null}")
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
        if (f.state?.recovery?.pending == true) { f.skip = "recovery_round"; return original }
        if (windowEnabled && f.state?.capability != true) { f.skip = "W_capability_pending"; return original }
        if (windowEnabled && branch(f.stack) != "intrinsic") { f.skip = "W_branch_not_intrinsic"; return original }

        val initial = f.snapshot ?: run { f.skip = "snapshot_unverified"; return original }
        f.collecting = true
        try {
            val beforeFull = host.snapshot(f.stack)
            f.collectionSame = initial.collectionSame(beforeFull)
            f.inputsSame = initial.inputsSame(beforeFull)
            if (f.collectionSame != true || f.inputsSame != true) { f.skip = "snapshot_changed"; return original }
            if ((chain.getArg(2) as Number).toFloat() != host.shelfHeight(f.stack)) { f.skip = "snapshot_changed"; return original }
            val start = System.nanoTime()
            val full = try { host.full(requireNotNull(chain.thisObject), f.stack, (chain.getArg(2) as Number).toFloat()) }
                finally { f.traversalNanos = System.nanoTime() - start }
            f.sequenceCount = full.count; f.sequenceComplete = full.complete; f.lastItem = full.last
            val afterFull = host.snapshot(f.stack)
            f.collectionSame = f.collectionSame == true && beforeFull.collectionSame(afterFull)
            f.inputsSame = f.inputsSame == true && beforeFull.inputsSame(afterFull)
            val latest = ready(f.stack)
            val validA = !f.invalidated && f.state?.recovery?.pending != true && latest != null && latest.token === r.token && latest.readiness != "unready"
            f.saveSpace = host.access.field(requireNotNull(chain.thisObject), "saveSpaceOnLockscreen") as Boolean
            f.fHeight = full.height(requireNotNull(f.saveSpace))
            val choice = P0ContentPolicy.choose(v, f.fHeight, f.collectionSame == true && f.inputsSame == true, validA)
            f.skip = if (f.invalidated) "update_reentry" else if (!full.complete) "traversal_incomplete" else choice.reason
            if (full.complete && choice.applied) {
                if (windowEnabled) {
                    val fullIntrinsic = P0ContentPolicy.visibleIntrinsic(requireNotNull(f.scrim), requireNotNull(f.fHeight))
                        ?: run { f.skip = "invalid_full_intrinsic"; return original }
                    f.windowBudget = P0WindowBudget(f.id, requireNotNull(f.originalIntrinsic), fullIntrinsic, afterFull)
                }
                f.applied = true
                f.state?.recovery?.applied()
                return f.fHeight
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
            if (windowEnabled && f.applied && (f.wApplied == 0 || f.wMiss)) {
                s?.invalidate(if (f.wMiss) "W_miss" else "W_not_observed")
            }
            if (windowEnabled) {
                f.state?.budget = null
                try { f.state?.budget = if (completed && !stale && !f.invalidated && f.applied &&
                    !f.wMiss && f.wApplied > 0 && s?.pending != true &&
                    f.windowBudget?.matches(host.snapshot(f.stack)) == true) f.windowBudget else null
                } catch (_: Exception) { s?.invalidate("W_commit_unverified") }
                catch (_: LinkageError) { s?.invalidate("W_commit_unverified") }
                if (f.applied && f.state?.budget == null) s?.invalidate("W_commit_unverified")
            }
            if (f.skip == "none" && !f.applied && f.direct == 0) f.skip = if (f.computes == 0) "no_compute" else "no_direct_compute"
            if (s != null && (s.dirty || s.pending) && (!completed || stale || f.invalidated || !f.applied)) {
                s.invalidate(if (!completed) "host_throw" else if (stale) "A_or_session_unready" else f.skip)
            }
            safe {
                val after = host.contentValues(f.stack)
                record(f, "p0.gate", "component=F result=${if (f.applied) "ok" else "skipped"} action=${if (s?.pending == true) "disable" else "none"} reason=${f.skip} eligible=${f.readiness?.readiness != "unready" && f.readiness != null}")
                record(f, "p0.gate", "component=group result=${if (!windowEnabled) "partial" else if (s?.pending == true) "restore_pending" else if (f.applied && f.wApplied > 0 && !f.wMiss) "ok" else "skipped"} action=${if (s?.pending == true) "disable" else "none"} reason=${if (!windowEnabled) "stage2_w_probe_only" else if (s?.pending == true) s.cause else f.skip} wApplied=${f.wApplied > 0} wReads=${f.wReads} wMiss=${f.wMiss} budgetCommitted=${f.state?.budget != null}")
                record(f, "p0.content", "phase=update_exit completed=$completed fApplied=${f.applied} fFallback=${f.skip} " +
                    "aReadiness=${f.readiness?.readiness ?: "unready"} beforeSource=update_entry " +
                    "${host.render(f.before, "Before")} ${host.render(after, "After")} clampCalls=${f.clampCalls} clampObservedY=${f.clampedY ?: "unknown"} " +
                    "contentNotifications=${f.contentNotifications} notifiedHeight=${f.notifiedHeight ?: "unknown"}")
                record(f, "p0.compute.v", "component=F limit=${host.int(f.stack, "mMaxDisplayedNotifications")} originalVHeight=${f.originalV ?: "unknown"} " +
                    "scrim=${f.scrim ?: "unknown"} originalVisibleIntrinsic=${f.originalIntrinsic ?: "unknown"} callSite=${if (f.direct > 0) "nssl_direct" else "unverified"} " +
                    "baselineVerified=${f.direct > 0} computeCalls=${f.computes} originalCompleted=${f.completedComputes} originalThrew=${f.throwingComputes} directCalls=${f.direct} nestedCalls=${f.nested} rejectedCallers=${f.rejected} callerReason=${f.callerReason}")
                record(f, "p0.compute.f", "source=host_sequence_last fHeight=${f.fHeight ?: "unknown"} fApplied=${f.applied} fFallback=${f.skip} " +
                    "fEqV=${if (f.originalV != null && f.fHeight != null) f.fHeight == f.originalV else "unknown"} seqItemCount=${f.sequenceCount ?: "unknown"} lastItemIndex=${if (f.sequenceComplete == true && (f.sequenceCount ?: 0) > 0) requireNotNull(f.sequenceCount) - 1 else "unknown"} " +
                    "sequenceComplete=${f.sequenceComplete ?: "unknown"} selectedHeightColumn=${when(f.saveSpace) { true -> "saving"; false -> "normal"; else -> "unknown" }} " +
                    "notifsHeight=${f.lastItem?.normal ?: "unknown"} notifsHeightSavingSpace=${f.lastItem?.compact ?: "unknown"} shelfComponent=${f.lastItem?.shelf ?: "unknown"} " +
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
        val clamp = host.nssl.getDeclaredMethod("clampScrollPosition")
        val notify = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayoutControllerInjectorImpl")
            .getDeclaredMethod("onContentHeightUpdated", intType)
        val scroll = host.nssl.getDeclaredMethod("setOwnScrollY", Boolean::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, intType)
        val animating = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayoutControllerInjectorImpl")
            .getDeclaredMethod("setIsAnimatingScroll", Boolean::class.javaPrimitiveType)
        val setScroll = host.nssl.getDeclaredMethod("setOwnScrollY", intType).apply { isAccessible = true }
        val clearTopOverScroll = host.nssl.getDeclaredMethod("setOverScrollAmount", floatType,
            Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        return engine.transaction("p0.stage$stage") {
            observe(scroll, "scroll-geometry") { chain, phase ->
                if (phase == "after" && mainThread()) safe {
                    val stack = chain.thisObject as ViewGroup
                    if (states[stack]?.recovery?.dirty == true) geometry.schedule(stack, updates.get()?.takeIf { it.stack === stack }?.id, "scroll_event")
                }
            }
            replace(scroll, "negative-scroll-guard") { chain ->
                val stack = chain.thisObject as? ViewGroup ?: return@replace null
                val value = (chain.getArg(3) as Number).toInt()
                if (value >= 0 || !mainThread() || !scrollGuardEligible(stack) || guardBusy.get() == true) null else {
                    logScrollGuard("write", stack, value)
                    guardBusy.set(true)
                    try {
                        val result = chain.proceed(arrayOf(chain.getArg(0), chain.getArg(1), chain.getArg(2), 0))
                        safe {
                            val amount = (host.access.field(host.ambient(stack), "mOverScrollTopAmount") as Number).toFloat()
                            if (amount > 0f) clearTopOverScroll.invoke(stack, 0f, true, false)
                        }
                        BaseHook.Replacement(result)
                    } finally { guardBusy.set(false) }
                }
            }
            observe(animating, "scroll-anim-end") { chain, phase ->
                if (phase == "after" && chain.getArg(0) == false && mainThread() && guardBusy.get() != true) safe {
                    val injector = chain.thisObject
                    val stack = host.access.nullableField(injector, "layout") as? ViewGroup ?: return@safe
                    if (!scrollGuardEligible(stack, requireFinished = false)) return@safe
                    val own = host.int(stack, "mOwnScrollY")
                    guardBusy.set(true)
                    try {
                        if (own < 0) {
                            logScrollGuard("anim_end", stack, own)
                            setScroll.invoke(stack, 0)
                        }
                        val amount = (host.access.field(host.ambient(stack), "mOverScrollTopAmount") as Number).toFloat()
                        if (amount > 0f) clearTopOverScroll.invoke(stack, 0f, true, false)
                    } finally { guardBusy.set(false) }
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
                    if (r != null) diag.record("p0.stackend", P0Diagnostics.Link(r.sessionId,
                        p.update?.takeIf { it.stack === p.stack }?.readiness?.round, null,
                        generateSequence(p) { it.parent }.count(), System.identityHashCode(p.stack), p.id, p.update?.id),
                        "component=W wProbeOnly=${!windowEnabled} wApplied=${p.applied} wSource=${p.source} wMiss=${p.miss} budgetUpdateCallId=${p.budgetUpdate ?: "unknown"} independent=${p.update == null} wProbeHit=${p.actualReads > 0} wProbeCallerVerified=${p.callerVerified} wProbeCallerReason=${p.callerReason} getterHitCount=${p.actualReads} directGetterHitCount=${p.directReads} " +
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
            engine.log("p0 stage=$stage diagRevision=1 enabledComponents=${if (windowEnabled) "AFW" else "AF"} wProbeOnly=${!windowEnabled} wApplied=false installed=true experiment=true")
            AutoCloseable { handles.close(); geometry.close(); updates.remove(); probes.remove(); frameworkCaches.remove(); states.clear() }
        }
    }
}
