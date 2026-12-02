package com.forgetwolf.miquidass.hook.scroll.p0

/** No Android/Flow mutation. A is an index bound, not a notification count. */
internal object P0ReadPolicy {
    const val SSA = "com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm"
    private val bridgePrefixes = listOf("java.", "android.", "dalvik.", "kotlin.", "kotlinx.",
        "io.github.libxposed.", "org.lsposed.", "de.robv.android.xposed.", "com.forgetwolf.miquidass.hook.")
    data class CallerDecision(val host: StackTraceElement?, val blocker: StackTraceElement?, val reason: String) {
        val direct get() = host?.className == SSA && host.methodName == "resetViewStates" && blocker == null
    }

    fun callerDecision(trace: Array<StackTraceElement>, verifiedChainClasses: Set<String>,
                       frameworkFrames: P0FrameworkFrames?): CallerDecision {
        val host = firstHostFrame(trace) ?: return CallerDecision(null, null, "missing_host_frame")
        // A nested host subscriber cannot become a bridge, even if a loader could resolve it.
        if (host.className != SSA || host.methodName != "resetViewStates")
            return CallerDecision(host, host, "nested_host_caller")
        for (frame in trace) {
            if (frame === host) break
            if (frame.className in verifiedChainClasses || bridgePrefixes.any { frame.className.startsWith(it) }) continue
            val verdict = frameworkFrames?.classify(frame.className)
            if (verdict != P0FrameworkFrames.Verdict.OWNED)
                return CallerDecision(host, frame, verdict?.reason ?: "unverified_bridge")
        }
        return CallerDecision(host, null, "none")
    }

    fun directSsaRead(trace: Array<StackTraceElement>, verifiedChainClasses: Set<String> = emptySet()): Boolean =
        directSsaFrame(trace, verifiedChainClasses) != null

    fun directSsaFrame(trace: Array<StackTraceElement>, verifiedChainClasses: Set<String> = emptySet()): StackTraceElement? {
        val decision = callerDecision(trace, verifiedChainClasses, null)
        return decision.host.takeIf { decision.direct }
    }

    fun firstHostFrame(trace: Array<StackTraceElement>): StackTraceElement? = trace.firstOrNull {
        it.className.startsWith("com.android.systemui.") || it.className.startsWith("com.miui.")
    }

    fun firstCallerFrame(trace: Array<StackTraceElement>, verifiedChainClasses: Set<String> = emptySet()): StackTraceElement? =
        trace.firstOrNull { frame -> frame.className !in verifiedChainClasses && bridgePrefixes.none { frame.className.startsWith(it) } }

    /** The caller supplies an actual XposedInterface.Chain instance's class, never a guessed name. */
    fun chainHierarchy(type: Class<*>): Set<String> = generateSequence(type) { it.superclass }
        .takeWhile { it != Any::class.java }.map { it.name }.toSet()

    fun indexBound(actual: List<Any>, expected: List<Any>): Int? =
        actual.size.takeIf { actual.size == expected.size && actual.indices.all { actual[it] === expected[it] } }
}

/** Event-based startup tolerance, not a timer. Only consecutive eligible nonempty misses count. */
internal class P0MissTracker(private val limit: Int = 3) {
    var count = 0
        private set
    fun observe(eligible: Boolean, empty: Boolean, served: Int, collectionReady: Boolean): Boolean {
        if (!eligible || empty || served > 0 || !collectionReady) { count = 0; return false }
        count++
        return count >= limit
    }
}

/** Failure is sticky for this placement session. Recovery is observed on a later host pass. */
internal class P0Gate {
    var reason: String? = null
        private set
    var recoveryPending = false
        private set
    val enabled get() = reason == null
    fun fail(reason: String) {
        if (this.reason == null) this.reason = reason
        recoveryPending = true
    }
    fun recovered() { recoveryPending = false }
}
