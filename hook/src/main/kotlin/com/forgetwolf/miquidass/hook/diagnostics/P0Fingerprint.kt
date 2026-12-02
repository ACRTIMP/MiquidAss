package com.forgetwolf.miquidass.hook.diagnostics

/** Structural changes drive row selection and summary counts; Y is an observed sample only. */
internal object P0Fingerprint {
    private val y = Regex("(^| )y=[^ ]+")
    private val measurement = Regex("(guardNanos|lastASsaCallId)=[^ ]+")
    fun structuralRow(signature: String): String = signature.replace(y, "")
    fun event(event: String, detail: String): String = detail.replace(measurement) { "${it.groupValues[1]}=sample" }
        .let { if (event == "p0.row") structuralRow(it) else it }
}
