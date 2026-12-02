package com.forgetwolf.miquidass.hook.diagnostics

import android.os.Process
import android.os.SystemClock
import android.util.Log

/** Stable fingerprints exclude association IDs; logging never determines the functional gate. */
internal class P0Diagnostics(private val stage: Int) {
    private val previous = mutableMapOf<String, String>()
    private var suppressed = 0
    private val recorder = DiagnosticRecorder(750) {
        Log.i("MiquidAssP0", if (it.startsWith("capture-limit=")) "event=diag.limit stage=$stage suppressed=$suppressed $it" else it)
    }
    data class Link(val session: Long, val round: Long?, val ssa: Long?, val depth: Int, val owner: Int)

    @Synchronized fun record(event: String, link: Link, detail: String, force: Boolean = false) {
        try {
            if (recorder.exhausted) return
            val row = if (event == "p0.row") Regex("rowId=([^ ]+)").find(detail)?.groupValues?.get(1).orEmpty() else ""
            val key = "${link.session}:$event:$row"
            // Keep actual measurements in output, but changing timers/Y animation alone do not
            // defeat bounded state deduplication. Structural row changes still include current Y.
            val fingerprint = detail.replace(Regex("guardNanos=[^ ]+"), "guardNanos=sample")
                .let { if (event == "p0.row") it.replace(Regex(" y=[^ ]+"), " y=sample") else it }
            if (!force && previous[key] == fingerprint) { suppressed++; return }
            previous[key] = fingerprint
            recorder.record(event, "t=${SystemClock.elapsedRealtime()} pid=${Process.myPid()} " +
                "sessionId=${link.session} budgetRound=${link.round ?: "unknown"} " +
                "ssaCallId=${link.ssa ?: "unknown"} stackEndCallId=unknown depth=${link.depth} " +
                "owner=${link.owner} nssl=${link.owner} thread=${Process.myTid()} stage=$stage " +
                "enabledComponents=A suppressed=$suppressed $detail")
        } catch (_: Exception) { /* Observation must not change behavior. */ }
        catch (_: LinkageError) { }
    }
}
