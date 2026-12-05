package com.forgetwolf.miquidass.hook.diagnostics

import android.os.Process
import android.os.SystemClock
import android.util.Log

/** Stable fingerprints exclude association IDs; logging never determines the functional gate. */
internal class P0Diagnostics(private val stage: Int) {
    companion object {
        fun revision(stage: Int): Int = if (stage == 3) 10 else if (stage == 2) 1 else 7
    }
    private val previous = mutableMapOf<String, String>()
    private var suppressed = 0
    private val recorder = DiagnosticRecorder(if (stage >= 2) 900 else 1800) {
        Log.i("MiquidAssP0", if (it.startsWith("capture-limit=")) "event=diag.limit stage=$stage suppressed=$suppressed $it" else it)
    }
    data class Link(val session: Long, val round: Long?, val ssa: Long?, val depth: Int, val owner: Int, val stackEnd: Long? = null, val update: Long? = null)

    /** Evaluate optional reflection only while the existing output quota is available. */
    @Synchronized fun recordLazy(event: String, link: Link, detail: String, extra: () -> String) {
        if (recorder.exhausted) return
        val suffix = try { extra() } catch (_: Exception) { "phaseContext=unknown" }
            catch (_: LinkageError) { "phaseContext=unknown" }
        record(event, link, "$detail $suffix")
    }

    @Synchronized fun record(event: String, link: Link, detail: String, force: Boolean = false) {
        try {
            if (recorder.exhausted) return
            val row = if (event == "p0.row") Regex("rowId=([^ ]+)").find(detail)?.groupValues?.get(1).orEmpty() else ""
            val component = Regex("(?:^| )component=([^ ]+)").find(detail)?.groupValues?.get(1).orEmpty()
            val key = "${link.session}:$event:$row:$component"
            // Keep actual measurements in output, but changing timers/Y animation alone do not
            // defeat bounded state deduplication. Structural row changes still include current Y.
            val fingerprint = P0Fingerprint.event(event, detail)
            if (!force && previous[key] == fingerprint) { suppressed++; return }
            previous[key] = fingerprint
            recorder.record(event, "t=${SystemClock.elapsedRealtime()} pid=${Process.myPid()} " +
                "sessionId=${link.session} budgetRound=${link.round ?: "unknown"} " +
                "ssaCallId=${link.ssa ?: "unknown"} stackEndCallId=${link.stackEnd ?: "unknown"} updateCallId=${link.update ?: "unknown"} depth=${link.depth} " +
                "owner=${link.owner} nssl=${link.owner} thread=${Process.myTid()} stage=$stage diagRevision=${revision(stage)} " +
                "enabledComponents=${if (stage == 3) "AFW" else if (stage == 2) "AF" else "A"} suppressed=$suppressed $detail")
        } catch (_: Exception) { /* Observation must not change behavior. */ }
        catch (_: LinkageError) { }
    }
}
