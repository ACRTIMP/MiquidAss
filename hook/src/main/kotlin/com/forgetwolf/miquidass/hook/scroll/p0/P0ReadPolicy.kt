package com.forgetwolf.miquidass.hook.scroll.p0

/** No Android/Flow mutation. A is an index bound, not a notification count. */
internal object P0ReadPolicy {
    const val SSA = "com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm"
    private val bridgePrefixes = listOf("java.", "android.", "dalvik.", "kotlin.", "kotlinx.",
        "io.github.libxposed.", "org.lsposed.", "de.robv.android.xposed.", "com.forgetwolf.miquidass.hook.")
    data class CallerDecision(val host: StackTraceElement?, val blocker: StackTraceElement?, val reason: String,
                              val getterTrampolineFrame: StackTraceElement? = null) {
        val direct get() = host?.className == SSA && host.methodName == "resetViewStates" && blocker == null
        val getterTrampolineSkipped get() = getterTrampolineFrame != null
    }

    fun callerDecision(trace: Array<StackTraceElement>, verifiedChainClasses: Set<String>,
                       frameworkFrames: P0FrameworkFrames?): CallerDecision {
        val host = firstHostFrame(trace) ?: return CallerDecision(null, null, "missing_host_frame")
        // Check the first host BEFORE treating any intermediate frame as a bridge.
        if (host.className != SSA || host.methodName != "resetViewStates")
            return CallerDecision(host, host, "nested_host_caller")
        val hostIndex = trace.indexOfFirst { it === host }
        fun isWrapper(frame: StackTraceElement) = frame.className in verifiedChainClasses ||
            bridgePrefixes.any { frame.className.startsWith(it) }
        fun isGetterMarker(frame: StackTraceElement) = frame.lineNumber == -4 && frame.methodName == "getValue"
        // Count candidate unknown markers before accepting any; adjacency alone would obscure duplicates.
        val markers = (0 until hostIndex).count { !isWrapper(trace[it]) && isGetterMarker(trace[it]) }
        var seenFramework = false
        var trampoline: StackTraceElement? = null
        fun result(blocker: StackTraceElement?, reason: String) = CallerDecision(host, blocker, reason, trampoline)
        for (index in 0 until hostIndex) {
            val frame = trace[index]
            if (frame.className in verifiedChainClasses) { seenFramework = true; continue }
            // Capture/library wrappers are transparent, but do NOT prove framework ownership.
            if (bridgePrefixes.any { frame.className.startsWith(it) }) continue
            if (isGetterMarker(frame)) {
                if (markers != 1) return result(frame, "multiple_getter_trampolines")
                if (!seenFramework) return result(frame, "runtime_without_verified_framework")
                if (index != hostIndex - 1) return result(frame, "runtime_frame_not_adjacent_to_host")
                // Observed framework trampoline signature. Never infer ownership from -4 alone.
                if (frame.fileName != "Dobby") return result(frame, "runtime_frame_marker_mismatch")
                trampoline = frame
                continue
            }
            val verdict = frameworkFrames?.classify(frame.className)
            if (verdict != P0FrameworkFrames.Verdict.OWNED)
                return result(frame, verdict?.reason ?: "unverified_bridge")
            seenFramework = true
        }
        return result(null, "none")
    }

    private fun traceToken(value: String) = value.take(160).replace(Regex("[^A-Za-z0-9_.$/<>-]"), "_")
    fun frameSummary(frame: StackTraceElement?): String = frame?.let {
        "${traceToken(it.className)}.${traceToken(it.methodName)}:${it.lineNumber}:${traceToken(it.fileName ?: "unknown")}"
    } ?: "none"

    /** Diagnostic only: bounded stack order including file markers, never notification content. */
    fun callerTrace(trace: Array<StackTraceElement>, limit: Int = 24): String {
        require(limit > 0)
        val hostIndex = trace.indexOfFirst { it.className.startsWith("com.android.systemui.") || it.className.startsWith("com.miui.") }
        val end = if (hostIndex < 0) trace.size else hostIndex + 1
        val frames = mutableListOf<String>()
        var chars = 0
        for (index in 0 until end.coerceAtMost(limit)) {
            val frame = trace[index]
            val item = "$index:${frameSummary(frame)}"
            if (chars + item.length + 1 > 2400) break // Leave room for common fields below logcat's line limit.
            frames += item
            chars += item.length + 1
        }
        return "callerTrace=${frames.joinToString("|").ifEmpty { "empty" }} callerTraceFrames=$end " +
            "callerTraceEmitted=${frames.size} callerTraceTruncated=${frames.size < end} callerTraceHostPresent=${hostIndex >= 0}"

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
