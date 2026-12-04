package com.forgetwolf.miquidass.hook.diagnostics

/** Metadata only: never owns a View, entry, snapshot, or notification text. */
internal class P0MismatchTrace(
    private val bucket: String = "trace",
    private val triggerReason: String = "W_inputs_or_phase_changed",
    private val followTransitions: Boolean = false,
) {
    data class Sample(
        val t: Long, val pid: Int, val owner: Int, val session: Long?,
        val update: Long?, val stackEnd: Long?, val independent: Boolean,
        val miss: String, val source: String, val applied: Boolean,
        val inputMismatch: String, val branch: String, val frozenVerified: Boolean,
        val reason: String = miss, val detail: String = "", val triggerKey: String = inputMismatch,
    ) {
        fun render() = "t=$t pid=$pid owner=$owner sessionId=${session ?: "unknown"} " +
            "updateCallId=${update ?: "unknown"} stackEndCallId=${stackEnd ?: "unknown"} independent=$independent " +
            "wMiss=$miss wSource=$source wApplied=$applied wInputMismatch=$inputMismatch " +
            "branch=$branch frozenVerified=$frozenVerified reason=$reason $detail"
    }

    private val ring = ArrayDeque<Sample>(32)
    private var lines = 0
    private var lastTrigger: Pair<Long?, String>? = null
    private var lastOutcome: Pair<Long?, String>? = null
    val exhausted: Boolean @Synchronized get() = lines >= 128

    /** Called after the host window method; sink failures never escape into host behavior. */
    @Synchronized fun record(sample: Sample, sink: (String) -> Unit) {
        if (lines >= 128) return
        if (ring.size == 32) ring.removeFirst()
        ring.addLast(sample)
        fun emit(message: () -> String) {
            if (lines >= 128) return
            val limit = lines == 127
            lines++ // Bound attempts even when Log fails.
            try {
                sink(if (limit) "event=diag.limit pid=${sample.pid} bucket=$bucket capture-limit=128"
                    else message())
            } catch (_: Exception) { } catch (_: LinkageError) { }
        }
        val outcome = sample.session to sample.reason
        val trigger = sample.session to sample.triggerKey
        if (sample.reason != triggerReason || trigger == lastTrigger) {
            // Branch diagnostics also need the first restore/unready transition after failure.
            // No continuous output: identical outcomes only enter the ring.
            if (followTransitions && lastTrigger != null && lastOutcome != outcome)
                emit { "event=trace_followup bucket=$bucket ${sample.render()}" }
            lastOutcome = outcome
            return
        }
        lastOutcome = outcome
        lastTrigger = trigger
        emit { "event=trace_begin bucket=$bucket reason=${sample.reason} mismatch=${sample.inputMismatch} triggerKey=${sample.triggerKey} pid=${sample.pid} owner=${sample.owner} sessionId=${sample.session ?: "unknown"}" }
        ring.forEachIndexed { index, item -> emit { "event=trace bucket=$bucket index=$index ${item.render()}" } }
        emit { "event=trace_end bucket=$bucket pid=${sample.pid} owner=${sample.owner} count=${ring.size}" }
    }

    companion object {
        // Shared output quota across hook instances/owners in this process.
        val process by lazy { P0MismatchTrace() }
        val branchProcess by lazy { P0MismatchTrace("branch_trace", "W_branch_not_intrinsic", followTransitions = true) }
    }
}
