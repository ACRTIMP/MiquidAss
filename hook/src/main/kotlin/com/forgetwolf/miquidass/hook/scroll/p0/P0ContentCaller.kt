package com.forgetwolf.miquidass.hook.scroll.p0

/** F/probe caller evidence is separate from the unchanged diag7 A policy. */
internal object P0ContentCaller {
    const val NSSL = "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout"
    private val wrappers = listOf("java.", "android.", "dalvik.", "kotlin.", "kotlinx.",
        "io.github.libxposed.", "org.lsposed.", "de.robv.android.xposed.", "com.forgetwolf.miquidass.hook.")
    data class Decision(val direct: Boolean, val reason: String, val host: StackTraceElement?, val blocker: StackTraceElement?)
    fun check(trace: Array<StackTraceElement>, chains: Set<String>, framework: P0FrameworkFrames?,
              hostMethod: String, hookedMethod: String): Decision {
        val host = P0ReadPolicy.firstHostFrame(trace) ?: return Decision(false, "missing_host", null, null)
        if (host.className != NSSL || host.methodName != hostMethod) return Decision(false, "other_host", host, host)
        val end = trace.indexOfFirst { it === host }
        fun wrapper(f: StackTraceElement) = f.className in chains || wrappers.any { f.className.startsWith(it) }
        fun marker(f: StackTraceElement) = f.methodName == hookedMethod && f.lineNumber == -4
        val count = (0 until end).count { !wrapper(trace[it]) && marker(trace[it]) }
        var verified = false
        for (i in 0 until end) {
            val f = trace[i]
            if (f.className in chains) { verified = true; continue }
            if (wrappers.any { f.className.startsWith(it) }) continue
            if (marker(f)) {
                if (!verified || count != 1 || i != end - 1 || f.fileName != "Dobby")
                    return Decision(false, "unverified_trampoline", host, f)
                continue
            }
            val verdict = framework?.classify(f.className)
            if (verdict != P0FrameworkFrames.Verdict.OWNED) return Decision(false, verdict?.reason ?: "unknown_intermediate", host, f)
            verified = true
        }
        return Decision(true, "none", host, null)
    }
}
