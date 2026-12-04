package com.forgetwolf.miquidass.hook.diagnostics

/** Metadata only: never owns a View, entry, snapshot, or notification text. */
internal class P0MismatchTrace {
    data class Sample(
        val t: Long, val pid: Int, val owner: Int, val session: Long?,
        val update: Long?, val stackEnd: Long, val independent: Boolean,
        val miss: String, val source: String, val applied: Boolean,
        val inputMismatch: String, val branch: String, val frozenVerified: Boolean,
    ) {
        fun render() = "t=$t pid=$pid owner=$owner sessionId=${session ?: "unknown"} " +
            "updateCallId=${update ?: "unknown"} stackEndCallId=$stackEnd independent=$independent " +
            "wMiss=$miss wSource=$source wApplied=$applied wInputMismatch=$inputMismatch " +
            "branch=$branch frozenVerified=$frozenVerified"
    }

    private val ring = ArrayDeque<Sample>(32)
    private var lines = 0
    private var lastTrigger: Pair<Long?, String>? = null

    /** Called after the host window method; sink failures never escape into host behavior. */
    @Synchronized fun record(sample: Sample, sink: (String) -> Unit) {
        if (lines >= 128) return
        if (ring.size == 32) ring.removeFirst()
        ring.addLast(sample)
        if (sample.miss != "W_inputs_or_phase_changed") return
        val trigger = sample.session to sample.inputMismatch
        if (trigger == lastTrigger) return
        lastTrigger = trigger
        fun emit(message: () -> String) {
            if (lines >= 128) return
            val limit = lines == 127
            lines++ // Bound attempts even when Log fails.
            try {
                sink(if (limit) "event=diag.limit pid=${sample.pid} bucket=trace capture-limit=128"
                    else message())
            } catch (_: Exception) { } catch (_: LinkageError) { }
        }
        emit { "event=trace_begin bucket=trace reason=${sample.miss} mismatch=${sample.inputMismatch} pid=${sample.pid} owner=${sample.owner} sessionId=${sample.session ?: "unknown"}" }
        ring.forEachIndexed { index, item -> emit { "event=trace bucket=trace index=$index ${item.render()}" } }
        emit { "event=trace_end bucket=trace pid=${sample.pid} owner=${sample.owner} count=${ring.size}" }
    }

    companion object {
        // Shared output quota across hook instances/owners in this process.
        val process by lazy { P0MismatchTrace() }
    }
}
