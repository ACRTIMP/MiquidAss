package com.forgetwolf.miquidass.hook.cards

import android.view.View
import android.util.Log
import com.forgetwolf.miquidass.hook.diagnostics.AdaptationDiagnostics
import com.forgetwolf.miquidass.hook.diagnostics.DiagnosticRecorder
import java.util.WeakHashMap

/** Independent finite budgets: startup decisions cannot consume rebind/failure evidence. */
internal class CardDiagnostics {
    private val history = CardDiagnosticHistory()
    private val absentRoots = DiagnosticRecorder(16) { Log.i("MiquidAssCard", "[H3CARD] bucket=lifecycle $it") }
    private val traces = CardDiagnosticBucket.entries.associateWith {
        AdaptationDiagnostics("MiquidAssCard", "H3CARD", it.limit, it.name.lowercase())
    }

    @Synchronized fun record(root: View, event: String, detail: String) {
        val bucket = CardDiagnosticRules.bucket(event, detail)
        if (history.changed(root, event, detail)) traces.getValue(bucket).record(root, event, detail, null)
    }
    /** A collected weak root cannot be used as the normal diagnostic owner. */
    @Synchronized fun recordAbsent(event: String, detail: String) {
        try { absentRoots.record(event, "root=unavailable $detail") }
        catch (_: Exception) { /* Diagnostics must not mask a restoration error. */ }
        catch (_: LinkageError) { }
    }
}

internal enum class CardDiagnosticBucket(val limit: Int) {
    DECISION(240), SKIP(64), LIFECYCLE(384), FAILURE(64), GROUP(192);
}

/** Diagnostic-only classification; never used to decide host adaptation or rollback. */
internal object CardDiagnosticRules {
    fun bucket(event: String, detail: String): CardDiagnosticBucket = when {
        event == "fallback" -> CardDiagnosticBucket.FAILURE
        event == "group-input" || event == "group-boundary" || event == "group-summary" -> CardDiagnosticBucket.GROUP
        event == "bound" || event == "rebind" || event == "rebind-unmatched" -> CardDiagnosticBucket.LIFECYCLE
        event == "decision" && detail.split(' ').contains("outcome=skip") -> CardDiagnosticBucket.SKIP
        else -> CardDiagnosticBucket.DECISION
    }

    fun key(event: String, detail: String): String {
        if (event != "decision" && event != "geometry" && event != "group-input" && event != "group-summary") return detail
        // Keep role, outcome, reason, line inputs and restoration result. A different entry
        // or bind generation alone does not make the same layout decision new evidence.
        return detail.split(' ').filterNot { it.startsWith("source=") || it.startsWith("gen=") }.joinToString(" ")
    }
}

/** Shared across buckets so success -> skip -> success records the recovery as a change. */
internal class CardDiagnosticHistory {
    private val previous = WeakHashMap<Any, MutableMap<String, String>>()

    fun changed(root: Any, event: String, detail: String): Boolean {
        val events = previous.getOrPut(root) { mutableMapOf() }
        val key = CardDiagnosticRules.key(event, detail)
        if (events[event] == key) return false
        events[event] = key
        return true
    }
}
