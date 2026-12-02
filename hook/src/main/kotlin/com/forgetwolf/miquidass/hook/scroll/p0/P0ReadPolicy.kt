package com.forgetwolf.miquidass.hook.scroll.p0

/** No Android/Flow mutation. A is an index bound, not a notification count. */
internal object P0ReadPolicy {
    const val SSA = "com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm"

    fun directSsaRead(trace: Array<StackTraceElement>): Boolean = directSsaFrame(trace) != null

    fun directSsaFrame(trace: Array<StackTraceElement>): StackTraceElement? {
        return firstCallerFrame(trace)?.takeIf { it.className == SSA && it.methodName == "resetViewStates" }
    }

    fun firstCallerFrame(trace: Array<StackTraceElement>): StackTraceElement? {
        // Ignore framework/bridge frames, then require the first host frame to be SSA itself.
        // An inlined/missing caller is unknown and must keep the original value.
        val bridgePrefixes = listOf("java.", "android.", "dalvik.", "kotlin.", "kotlinx.",
            "io.github.libxposed.", "org.lsposed.", "de.robv.android.xposed.", "com.forgetwolf.miquidass.hook.")
        return trace.firstOrNull { frame -> bridgePrefixes.none { frame.className.startsWith(it) } }
    }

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
