package com.forgetwolf.miquidass.hook.diagnostics

/** Structural changes drive row selection and summary counts; Y is an observed sample only. */
internal object P0Fingerprint {
    private val y = Regex("(^| )y=[^ ]+")
    private val measurement = Regex("(guardNanos|lastASsaCallId|finalStackEnd|frameworkCacheHits)=[^ ]+")
    private val inactiveCounters = Regex("(getValueCallsSeen|receiverMatchedCount|ssaCallerCount|ssaCallerServed|mismatchedSsaCallerCount|receiverMismatchChecks)=[^ ]+")
    fun structuralRow(signature: String): String = signature.replace(y, "")
    fun event(event: String, detail: String): String = detail.replace(measurement) { "${it.groupValues[1]}=sample" }
        .let { if (event == "p0.a" && detail.split(' ').contains("eligible=false"))
            it.replace(inactiveCounters) { match -> "${match.groupValues[1]}=sample" } else it }
        .let { if (event == "p0.row") structuralRow(it) else it }
}
