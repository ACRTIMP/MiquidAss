package com.forgetwolf.miquidass.hook.diagnostics

import android.os.SystemClock
import android.util.Log
import android.view.View
import java.util.WeakHashMap

/** Bounded decision trace, separate from functional state and NID's view snapshots. */
internal class AdaptationDiagnostics(private val tag: String, prefix: String, limit: Int, bucket: String? = null) {
    private val recorder = DiagnosticRecorder(limit) {
        Log.i(tag, "[$prefix] ${if (bucket == null) "" else "bucket=$bucket "}$it")
    }
    private val previous = WeakHashMap<View, MutableMap<String, String>>()

    @Synchronized fun isExhausted(): Boolean = recorder.exhausted

    @Synchronized fun record(root: View, event: String, detail: String, deduplicationKey: String? = detail) {
        if (recorder.exhausted) return
        try {
            // Compare stable decisions, not timestamps, so repeated callbacks stay quiet.
            if (deduplicationKey != null) {
                val events = previous.getOrPut(root) { mutableMapOf() }
                if (events[event] == deduplicationKey) return
                events[event] = deduplicationKey
            }
            recorder.record(event, "t=${SystemClock.elapsedRealtime()} thread=${Thread.currentThread().id} " +
                "root=${root.javaClass.simpleName}@${System.identityHashCode(root)} $detail")
        } catch (_: Exception) {
            // Diagnostics must not interrupt adaptation or the host call.
        } catch (_: LinkageError) {
        }
    }
}
